# FamilyPhotos

A self-hosted photo and video library for your family, with a web UI and a native Android app.

- Personal photos for each user, plus a public library shared by the whole family
- Folders that can be shared with other users or through a link
- Automatic backup from the Android app
- Favorites, memories, trash, and tools for finding duplicates and large files
- Photos are stored as plain files in ordinary folders

![The timeline, with memories from past years above this month's photos](docs/screenshots/timeline.webp)

<p>
  <img src="docs/screenshots/viewer.webp" height="360" alt="A photo opened in the viewer">
  <img src="docs/screenshots/phone.webp" height="360" alt="The timeline in a phone's browser">
</p>

## Installation

### 1. Start the server

Create a `compose.yaml`, replacing `/path/to/photos/folder/` with the folder where your photos should be stored:

```yaml
services:
  familyphotos:
    container_name: familyphotos
    image: ghcr.io/razvanfilea/familyphotos:latest
    volumes:
      - /path/to/photos/folder/:/mnt/photos/
    restart: always
    ports:
      - "8080:3000"
    environment:
      SERVER_PORT: 3000
      STORAGE_PATH: /mnt/photos/
```

Then start it:

```shell
docker compose up -d
```

See [Configuration](#configuration) for the other settings.

The image is for x86_64 and is rebuilt when the server changes on `main`. Each build is also tagged with its full
commit SHA, in case you want to pin a version.

#### Building from source

Instead of using the published image, you can build it yourself:

```shell
git clone https://github.com/razvanfilea/FamilyPhotos.git
cd FamilyPhotos
docker build -t familyphotos server/
```

Then set `image: familyphotos` in `compose.yaml`.

### 2. Set up HTTPS

The session cookie is `Secure`: browsers only keep it over HTTPS or on `localhost`, so a plain-HTTP deployment on another host can't stay logged in. Put the server behind an HTTPS proxy.

With [Caddy](https://caddyserver.com), which gets the certificate by itself, this is the whole `Caddyfile`:

```
photos.example.com {
    reverse_proxy localhost:8080
}
```

The domain has to point to your server, with ports 80 and 443 reachable from the internet.

With another proxy, forward the original `Host` header and allow request bodies of up to 1 GB, for uploads.

### 3. Create user accounts

Open the server in a browser and create the first account. Do this as soon as the server is running: until an account
exists, anyone who can reach the server can create it.

Then run this once for each other member of your family. It asks for their password.

```shell
docker exec -it familyphotos ./familyphotos users create -u <user_name> -n <display_name>
```

Everyone can change their password in the web settings. If someone forgets theirs, set a new one, which also signs them
out everywhere:

```shell
docker exec -it familyphotos ./familyphotos users reset-password -u <user_name>
```

## Backup

Back up the whole `STORAGE_PATH` folder, except `.previews`, which the server can generate again. Besides the photos, it
contains the database with the accounts, shared folders, favorites and trash. If you set `DATABASE_URL`, back up that
file too.

Stop the server while copying, so that the database and the photos match:

```shell
docker compose stop
sudo rsync -a --delete --exclude /.previews /path/to/photos/folder/ /path/to/backup/
docker compose start
```

`--delete` also removes photos from the backup if they no longer exist on the server.

To restore, stop the server and copy everything back before starting it again. Don't start it with only the database:
it removes the photos whose files are missing from the database, along with their favorites.

## Updating

Make a [backup](#backup) first. An update can change the database, and older versions may not start with it afterwards.

```shell
docker compose pull
docker compose up -d
```

## Android app

The app requires Android 11 or newer. Download
[familyphotos.apk](https://github.com/razvanfilea/FamilyPhotos/releases/latest/download/familyphotos.apk), install it,
and enter the address of your server on the login screen. The app checks GitHub for new versions and offers to install
them.

To build it yourself you need the Android SDK, including the NDK and CMake. This creates a debug APK in
`android/app/build/outputs/apk/debug/`:

```shell
cd android
./gradlew assembleDebug
```

## Configuration

The server is configured through environment variables. Variables in bold **must** be specified.

- **SERVER_PORT**: The port the server should listen on
- **STORAGE_PATH**: The path to the folder where the photos will be stored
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

## License

Copyright 2021 Răzvan Filea

Licensed under the [Apache License 2.0](LICENSE). Bundled third-party code keeps its own license, found next to it.
