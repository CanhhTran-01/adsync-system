FROM golang:1.25-alpine AS build

WORKDIR /src
ENV CGO_ENABLED=0

RUN apk add --no-cache git \
    && git clone --depth 1 --branch RELEASE.2025-10-15T17-29-55Z https://github.com/minio/minio.git . \
    && minio_ldflags="$(MINIO_RELEASE=RELEASE go run buildscripts/gen-ldflags.go)" \
    && go build -trimpath -ldflags "$minio_ldflags" -o /out/minio .

FROM alpine:3.23

RUN addgroup -S minio \
    && adduser -S -G minio minio \
    && mkdir -p /data \
    && chown minio:minio /data

COPY --from=build /out/minio /usr/local/bin/minio
USER minio
ENTRYPOINT ["minio"]
