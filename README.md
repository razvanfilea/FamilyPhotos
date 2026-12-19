# FamilyPhotos

A self-hosted photo and video library for your family, with a web UI and a native Android app.

- Personal photos for each user, plus a public library shared by the whole family
- Folders that can be shared with other users or through a link
- Automatic backup from the Android app
- Favorites, memories, trash, and tools for finding duplicates and large files
- Photos are stored as plain files in ordinary folders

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
commit SHA, in case you want to pin a version. To update to the latest one:

```shell
docker compose pull
docker compose up -d
```

#### Building from source

Instead of using the published image, you can build it yourself:

```shell
git clone https://github.com/razvanfilea/FamilyPhotos.git
cd FamilyPhotos
docker build -t familyphotos server/
```

Then set `image: familyphotos` in `compose.yaml`.

### 2. Create user accounts

Run this once for each member of your family. All three options are required.

```shell
docker exec familyphotos ./familyphotos users create -u <user_name> -n <display_name> -p <password>
```

### 3. Set up HTTPS

The session cookie is `Secure`: browsers only keep it over HTTPS or on `localhost`, so a plain-HTTP deployment on another host can't stay logged in. Put the server behind an HTTPS proxy.

```
http {
    upstream familyphotos {
        zone upstreams 1M;
        server 127.0.0.1:8080;
        keepalive 2;
    }

    server {
        # HTTPS Config
        listen 443 ssl http2;
        listen [::]:443 ssl http2;
        ssl_certificate /path/to/certificate.pem;
        ssl_certificate_key /path/to/privkey.pem;
        ssl_protocols TLSv1.2 TLSv1.3;

        server_name example.com;

        # Recommended for Performance (optional)
        sendfile on;
        tcp_nopush on;
        tcp_nodelay on;
        proxy_http_version 1.1;
        proxy_set_header "Connection" "";
        proxy_buffers 4 2M;
        proxy_buffer_size 1M;
        proxy_busy_buffers_size 2M;

        
        location ~ ^/(.*)$ {
            client_max_body_size 1G;
            proxy_set_header X-Real-IP $remote_addr;
            proxy_pass http://familyphotos/$1$is_args$args;
            proxy_redirect off;
        }
    }
}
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
