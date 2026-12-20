# FamilyPhotos

A photo server for the whole family, with a web UI and an Android app that backs up your phone.

Everyone gets their own library, and there's a public one that everybody shares. Folders can also be shared with specific
users or through a link. Photos are kept as normal files in normal folders, so you can always get to them without the app.

It also has favorites, memories, trash, and a way to find duplicates and large files.

<table>
  <tr>
    <td align="center" colspan="2"><img src="docs/screenshots/timeline.webp" alt="The timeline, with memories from past years above this month's photos"><br>Timeline</td>
  </tr>
  <tr>
    <td align="center" width="75%"><img src="docs/screenshots/viewer.webp" alt="A photo opened in the viewer"><br>Photo viewer</td>
    <td align="center" width="25%"><img src="docs/screenshots/phone.webp" alt="The timeline in a phone's browser"><br>On a phone</td>
  </tr>
</table>

## Installation

Create a `compose.yaml` and change `/path/to/photos/folder/` to where you want your photos stored:

```yaml
services:
  familyphotos:
    image: ghcr.io/razvanfilea/familyphotos:latest
    container_name: familyphotos
    restart: always
    ports:
      - "8080:80"
    volumes:
      - /path/to/photos/folder/:/mnt/photos/
```

```shell
docker compose up -d
```

The other settings are listed under [Configuration](#configuration).

The image works on x86_64 and 64-bit ARM, such as a Raspberry Pi with a 64-bit system. If you want to pin a version, every build is also tagged with its full commit SHA.

### HTTPS

You need HTTPS for anything other than `localhost`, otherwise the browser drops the session cookie and you can't stay
logged in. If you don't have a reverse proxy yet, add [Caddy](https://caddyserver.com) to the same `compose.yaml`, with
your own domain. It gets the certificate for you:

```yaml
services:
  familyphotos:
    # ...

  caddy:
    image: caddy:2
    restart: always
    command: caddy reverse-proxy --from photos.example.com --to familyphotos:80
    ports:
      - "80:80"
      - "443:443"
    volumes:
      - caddy_data:/data

volumes:
  caddy_data:
```

Your domain has to point to the server, and ports 80 and 443 have to be open. Run `docker compose up -d` again to start it.

If you use another proxy, make sure it forwards the original `Host` header and allows 1 GB request bodies for uploads.

### Accounts

Open the server in a browser and create the first account. Do it right away, because until then anyone who can reach the
server can create it.

Add the rest of the family from the command line (it will ask for a password):

```shell
docker exec -it familyphotos ./familyphotos users create -u <user_name> -n <display_name>
```

Everyone can change their own password in the web settings, as long as they know the current one. A forgotten password can
only be reset from the command line, which also signs the user out everywhere:

```shell
docker exec -it familyphotos ./familyphotos users reset-password -u <user_name>
```

## Backup

Stop the server and copy the whole `STORAGE_PATH` folder. The database is in there too, unless you moved it with
`DATABASE_URL`, in which case copy that as well. `.previews` can be skipped, it gets regenerated.

```shell
docker compose stop
sudo rsync -a --delete --exclude /.previews /path/to/photos/folder/ /path/to/backup/
docker compose start
```

Careful, `--delete` also removes photos from the backup if they're gone from the server.

To restore, copy everything back **before** starting the server. If only some of the photos are there when it starts, it
can remove the missing ones from the database, along with their favorites.

## Deleting photos outside the app

You can delete files directly from the storage folder, and the server removes them from the library at the next scan. If
more than half of someone's photos disappear at once (and at least 20), or their folder is empty, the server keeps them
in the library, in case a drive isn't mounted. If you really deleted them, run:

```shell
docker exec familyphotos ./familyphotos photos scan-photos --remove-missing
```

## Updating

Make a [backup](#backup) first, since you may not be able to go back to an older version after the database is updated.

```shell
docker compose pull
docker compose up -d
```

## Android app

<table>
  <tr>
    <td align="center" width="25%"><img src="docs/screenshots/android-timeline.webp" alt="Timeline in the Android app"><br>Timeline</td>
    <td align="center" width="25%"><img src="docs/screenshots/android-viewer.webp" alt="Photo viewer in the Android app"><br>Photo viewer</td>
    <td align="center" width="25%"><img src="docs/screenshots/android-memory.webp" alt="Memories in the Android app"><br>Memories</td>
    <td align="center" width="25%"><img src="docs/screenshots/android-search.webp" alt="Search in the Android app"><br>Search</td>
  </tr>
  <tr>
    <td align="center" width="25%"><img src="docs/screenshots/android-folders.webp" alt="Folders in the Android app"><br>Folders</td>
    <td align="center" width="25%"><img src="docs/screenshots/android-folder.webp" alt="Shared folder in the Android app"><br>Shared folder</td>
    <td align="center" width="25%"><img src="docs/screenshots/android-backup.webp" alt="Automatic backup in the Android app"><br>Automatic backup</td>
    <td align="center" width="25%"><img src="docs/screenshots/android-account.webp" alt="Storage and tools in the Android app"><br>Storage and tools</td>
  </tr>
</table>

Download [familyphotos.apk](https://github.com/razvanfilea/FamilyPhotos/releases/latest/download/familyphotos.apk)
(Android 11+), install it and enter your server's address on the login screen. Updates are offered in the app, from
GitHub releases.

To build it yourself you need the Android SDK with the NDK and CMake.

```shell
cd android
./gradlew assembleDebug
```

## Configuration

The server is configured through environment variables. Variables in bold **must** be specified,
but the Docker image already sets them.

- **SERVER_PORT**: The port the server should listen on [Docker image: 80]
- **STORAGE_PATH**: The path to the folder where the photos will be stored [Docker image: /mnt/photos]
- DATABASE_URL: Alternative path for the database file, e.g. `/path/to/database.db` [default: in ${STORAGE_PATH}/.familyphotos.db]
- PREVIEWS_PATH: Alternative storage path for photo previews (this, for example is useful when you want to store the
  photos on an HDD but the previews on an SSD) [default: in ${STORAGE_PATH}/.previews]
- SCAN_NEW_FILES: Scan the storage for external changes at startup and periodically [default: true]
- BACKGROUND_THREADS_COUNT: Number of threads to use for background tasks [default: number of logical CPUs]
- ALLOWED_ORIGINS: Comma-separated list of origins allowed by CORS [default: any origin]
- TZ: Time zone of capture times saved without one (EXIF dates without an offset, dates in file names),
  e.g. `Europe/Bucharest`, also the one the web shows dates in [default: the system's time zone, else UTC]
- APP_LATEST_VERSION: The `versionCode` of the latest Android app, e.g. `303`. Set it together with `APP_APK_PATH`
  to offer the update to apps older than 3.2.1 (in the `X-App-Latest-Version` header of the photo sync). Newer apps
  update from GitHub
- APP_APK_PATH: Path to the APK of `APP_LATEST_VERSION`. Anyone can download it from `/api/app/download`, without
  logging in. The version is only announced while this file exists, so the APK can be replaced without a restart

## Storage layout

The server will generate the following folder structure in the STORAGE_PATH folder:

```
├───.familyphotos.db # Database (if not specified elsewhere)
│
├───.previews/ # Folder for previews (if not specified elsewhere)
│
├───public/ # The folder of the "public" user, alas photos who belong to everyone
│   ├───<album_name>/ # Folder for albums aka "folders"
│   │   └───<photo_name> # Photo files
│   └───<photo_name> # Photo files
│
└───<user_name>/ # Folder for each individual user
    ├───<album_name>/ # Folder for albums aka "folders"
    │   └───<photo_name> # Photo files
    └───<photo_name> # Photo files
```

## Building the server from source

```shell
git clone https://github.com/razvanfilea/FamilyPhotos.git
cd FamilyPhotos
docker build -t familyphotos server/
```

Then set `image: familyphotos` in `compose.yaml`.

## License

Copyright 2021-2027 Răzvan Filea

Licensed under the [Apache License 2.0](LICENSE). Bundled third-party code keeps its own license, found next to it.
