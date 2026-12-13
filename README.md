# AdSync

AdSync is a local-first Spring Boot backend for smart advertising. The local setup runs Spring Boot on the host and uses Docker Compose for PostgreSQL 18 with pgvector, MinIO, and Mosquitto.

## Run locally

Install JDK 21 and Docker with Compose. Run the commands below from the repository root with the Docker Engine running.

If `.env` is missing or empty, copy the example before starting Compose. Keep entries in `KEY=value` form so Spring Boot can read the same file. The example credentials are for local development.

```powershell
Copy-Item .env.example .env
```

```powershell
docker compose up -d --wait
.\mvnw.cmd spring-boot:run
```

The first Compose run builds MinIO from its pinned Community Edition source release. Flyway enables the PostgreSQL `vector` extension during the first backend startup. Hibernate validates the schema at startup.

| Service | Default local address |
| --- | --- |
| Backend | `http://localhost:8083` |
| PostgreSQL | `127.0.0.1:5434` |
| MinIO S3 API | `http://127.0.0.1:9000` |
| MinIO Console | `http://127.0.0.1:9001` |
| Mosquitto (MQTT 3.1.1) | `tcp://127.0.0.1:1883` |

Use the `MINIO_ROOT_USER` and `MINIO_ROOT_PASSWORD` values from `.env` to sign into the console. Mosquitto accepts anonymous connections for the local Simulator. Compose binds all published ports to `127.0.0.1`. Change the corresponding port in `.env` if a service port is already in use.

## Run the frontend

With Node.js 24, open a separate terminal at the repository root and run:

```powershell
cd frontend
npm.cmd ci
npm.cmd run dev
```

Open the URL printed by Vite, typically `http://localhost:5173`. During development, Vite forwards `/api` requests to Spring Boot on port `8083`. In `frontend/`, run `npm.cmd run build` to type-check the source and build the frontend to `dist/`. On macOS or Linux, use `npm` in place of `npm.cmd`.

## Format Java

Spotless formats Java sources with Google Java Format. Run `spotless:apply` to fix formatting and `spotless:check` to check formatting.

```powershell
.\mvnw.cmd spotless:apply
.\mvnw.cmd spotless:check
```

`./mvnw verify` (or `.\mvnw.cmd verify` on Windows) also runs the formatting check as part of the build.

## Verify and stop

Run Maven to compile the project and run its unit test suite.

```powershell
.\mvnw.cmd test
```

On macOS or Linux, use `./mvnw` in place of `.\mvnw.cmd`.

After the backend starts, check the service status and confirm the Flyway migration with the example database credentials.

```powershell
docker compose ps
docker compose exec postgres psql -U adsync -d adsync -c 'SELECT version, description, success FROM flyway_schema_history;'
docker compose exec postgres psql -U adsync -d adsync -c 'SELECT CAST(ARRAY[1, 2, 3] AS vector);'
```

Stop the backend with Ctrl+C and run `docker compose down` to stop the services. Named volumes preserve their data across restarts.
