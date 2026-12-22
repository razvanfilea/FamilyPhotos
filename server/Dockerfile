FROM rust:1.100-alpine AS base
USER root

RUN apk add --no-cache musl-dev npm sccache && \
    cargo install cargo-chef --locked --version 0.1.78

ENV RUSTC_WRAPPER=sccache SCCACHE_DIR=/sccache SQLX_OFFLINE=true


FROM base AS planner
WORKDIR /app
COPY . .
RUN cargo chef prepare --recipe-path recipe.json

FROM base AS builder
WORKDIR /app
COPY --from=planner /app/recipe.json recipe.json
RUN --mount=type=cache,target=/usr/local/cargo/registry \
    --mount=type=cache,target=/usr/local/cargo/git \
    --mount=type=cache,target=$SCCACHE_DIR,sharing=locked \
    cargo chef cook --release --recipe-path recipe.json
COPY package.json package-lock.json* ./
RUN npm install --ignore-scripts
COPY . .
RUN npm run prod
RUN --mount=type=cache,target=/usr/local/cargo/registry \
    --mount=type=cache,target=/usr/local/cargo/git \
    --mount=type=cache,target=$SCCACHE_DIR,sharing=locked \
    cargo build --release

FROM alpine:3.25

RUN apk add --no-cache \
    imagemagick imagemagick-jpeg imagemagick-webp imagemagick-jxl imagemagick-heic imagemagick-raw \
    ffmpeg

COPY --from=builder /app/target/release/familyphotos ./
COPY --from=builder /app/assets/ ./assets/

RUN printf '#!/bin/sh\nexec /familyphotos "${0##*/}" "$@"\n' > /usr/local/bin/photos && \
    chmod +x /usr/local/bin/photos && \
    ln -s photos /usr/local/bin/users && \
    ln -s /familyphotos /usr/local/bin/familyphotos

ENV SERVER_PORT=80 STORAGE_PATH=/mnt/photos
EXPOSE 80

ENTRYPOINT ["./familyphotos"]
