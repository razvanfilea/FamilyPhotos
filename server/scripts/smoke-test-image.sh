#!/usr/bin/env bash
# Starts a Docker image of the server with empty storage and checks what the README install needs:
# creating a user, logging in, and uploading, previewing and downloading a JPEG, a HEIC and a video.
# Usage: scripts/smoke-test-image.sh <image>
set -euo pipefail
image="${1:?Usage: scripts/smoke-test-image.sh <image>}"
scripts="$(cd "$(dirname "$0")" && pwd)"
photos="$scripts/../playwright/fixtures/photos"

work="$(mktemp -d)"
container="$(docker run -d -p 127.0.0.1::3000 -v /mnt/photos \
    -e SERVER_PORT=3000 -e STORAGE_PATH=/mnt/photos/ "$image")"
cleanup() {
    local status=$?
    if [[ $status -ne 0 ]]; then
        echo "FAILED, container logs:" >&2
        docker logs "$container" >&2 || true
    fi
    docker rm -fv "$container" >/dev/null
    rm -rf "$work"
    exit "$status"
}
trap cleanup EXIT

url="http://localhost:$(docker port "$container" 3000/tcp | head -n 1 | sed 's/.*://')"
request() { curl -sS --fail-with-body --max-time 30 -b "$work/cookies" -c "$work/cookies" "$@"; }

curl -sS --fail --retry 30 --retry-delay 1 --retry-all-errors -o /dev/null "$url/login" 2>"$work/startup" ||
    { cat "$work/startup" >&2; exit 1; }
request -o /dev/null "$url/assets/css/main.css"
echo "==> started"

docker exec -i "$container" ./familyphotos users create -u smoke -n Smoke <<<smoke-password >/dev/null
request -o /dev/null -d 'user_id=smoke&password=smoke-password' "$url/api/login"
request "$url/api/profile" | jq -e '.user_id == "smoke"' >/dev/null
echo "==> logged in"

check_file() {
    local file="$1" id type
    id="$(request -F "file=@$file" "$url/api/upload?time_created=1700000000" | jq -e .id)"
    type="$(request -o "$work/preview" -w '%{content_type}' "$url/api/preview/$id")"
    if [[ "$type" != image/webp || "$(head -c 12 "$work/preview" | tail -c 4)" != WEBP ]]; then
        echo "$(basename "$file"): the preview is $type, not WebP" >&2
        return 1
    fi
    request -o "$work/download" "$url/api/download/$id"
    cmp "$file" "$work/download"
    echo "==> $(basename "$file")"
}

check_file "$photos/public/kite.jpg"
check_file "$scripts/smoke-test.heic"
check_file "$photos/bob/VID_20240610_120000.mp4"
echo "OK"
