# Deploying the public demo

PRD 22.4. The demo runs the two images that `images.yml` pushes to GitHub Container Registry:

- `ghcr.io/<owner>/aerodemo-api`
- `ghcr.io/<owner>/aerodemo-solver`

They run with a PostgreSQL 16 that has `btree_gist`, under the Spring profile `demo`. The data is fictional and is put back to the seed every night.

## 1. Choose a host

You need a place that:

- runs Docker containers;
- provides PostgreSQL 16 with `btree_gist`;
- puts HTTPS in front of port 8080.

Free tiers change often, so check the current terms when you choose.

Minimum resources:

- **API and worker together:** at least 1 GB RAM. The worker heap is capped at `-Xmx512m` in `docker/compose.demo.yaml`.
- **CPU:** 2 vCPU. The 21.4 measurements in the README used 2 CPUs and 1 GB for the API.

To check `btree_gist` on a managed PostgreSQL before choosing it:

```sql
select name, default_version from pg_available_extensions where name = 'btree_gist';
```

The query must return a row. Migration V1 runs `CREATE EXTENSION IF NOT EXISTS btree_gist`. If the platform does not let the application role create extensions, create it once as the owner.

## 2. Make the images available

After the M6 pull request is merged, `images.yml` runs on `main`, and on the `v1.0.0` tag once it exists.

GHCR packages start out private. Then either:

- make both packages public (GitHub, Packages, package settings, Change visibility); or
- log the host in with `docker login ghcr.io` using a token that has the `read:packages` scope.

## 3. Configure

Copy `.env.demo.example` to `.env.demo` on the host and fill in every value (PRD 21.3):

| Variable | Value |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | `demo` (set by the compose file) |
| `ROSTER_DB_URL`, `ROSTER_DB_USER`, `ROSTER_DB_PASSWORD` | The database. Use the bundled `postgres` service, or a managed one. |
| `ROSTER_JWT_SECRET` | At least 32 random bytes, e.g. `openssl rand -base64 48`. The demo profile refuses shorter secrets. |
| `ROSTER_DEMO_PASSWORD` | The public demo password from the README. |
| `ROSTER_CORS_ALLOWED_ORIGINS` | Empty until a phase 2 frontend exists. |
| `ROSTER_SOLVER_WORKERS` | `2` on a 2-vCPU host. |
| `ROSTER_CALENDAR_ZONE` | `Asia/Jakarta` |

`.env.demo` is ignored by git; never commit it.

Also set, for the compose file itself:

| Variable | Value |
| --- | --- |
| `ROSTER_IMAGE_TAG` | `main` until the `v1.0.0` tag exists, then `latest` or `1.0.0`. |
| `ROSTER_API_HOST_PORT` | `127.0.0.1:8080` behind a proxy on the same host. |
| `ROSTER_PUBLIC_HOST` | The DNS name for the `caddy` service, e.g. `203-0-113-5.sslip.io` (sslip.io resolves it to that IP). |
| `ROSTER_SECURITY_TRUSTFORWARDEDHEADERS` | `true` behind the `caddy` service (or another proxy that sets `X-Forwarded-For`) with port 8080 not public; otherwise `false`. |

## 4. Start

```sh
docker compose -f docker/compose.demo.yaml --env-file .env.demo pull
docker compose -f docker/compose.demo.yaml --env-file .env.demo up -d
```

On a plain VM without a platform proxy, add the bundled Caddy for HTTPS. It needs ports 80 and 443 open to the internet:

```sh
docker compose -f docker/compose.demo.yaml --env-file .env.demo --profile https up -d
```

Caddy gets a Let's Encrypt certificate for `ROSTER_PUBLIC_HOST` and redirects HTTP to HTTPS. The images are built for `linux/amd64` and `linux/arm64`, so ARM hosts such as Oracle Cloud's Always Free Ampere instances work.

For an on-demand demo from a laptop, without a server, domain or open ports, use the Cloudflare quick tunnel instead:

```sh
docker compose -f docker/compose.demo.yaml --env-file .env.demo --profile tunnel up -d
docker compose -f docker/compose.demo.yaml --env-file .env.demo logs tunnel   # shows https://<words>.trycloudflare.com
docker compose -f docker/compose.demo.yaml --env-file .env.demo --profile tunnel stop    # when done
```

The address changes on every start, and quick tunnels come with no uptime guarantee. That makes this a demo for a session or an interview, not a permanent link for the README. The nightly reset workflow cannot reach it. Reset by hand instead with `POST /api/v1/admin/demo-data/reset` as `admin`, or with the `ops` request in Swagger UI.

To use a managed database, remove the `postgres` service and its `depends_on` entries, then point `ROSTER_DB_URL` at it.

On first start the API runs the Flyway migrations, then seeds the demo data (`roster.demo.seed-on-startup`, only when the database holds no crew).

To pin a release instead of `latest`, set `ROSTER_IMAGE_TAG=1.0.0`. To pull from another owner's registry, set `ROSTER_IMAGE_PREFIX=ghcr.io/<owner>/aerodemo`.

## 5. Nightly reset

`.github/workflows/demo-reset.yml` runs every night at 02:30 WIB, and can also be run by hand from the Actions tab. It logs in as `admin` and calls `POST /api/v1/admin/demo-data/reset`. That endpoint:

- is active only in the `demo` profile (`roster.demo.reset-enabled`);
- empties all data and seeds it again in one transaction;
- ends every session.

Add two repository secrets (Settings, Secrets and variables, Actions):

| Secret | Value |
| --- | --- |
| `DEMO_BASE_URL` | The public HTTPS address, without a trailing slash. |
| `DEMO_ADMIN_PASSWORD` | The demo password. |

Until both exist, the workflow does nothing and still succeeds.

## 6. Checklist (PRD 22.4)

- [ ] Every PRD 21.3 variable is set; the profile is `demo`.
- [ ] The application ran the migrations and the seed on its own (see the API log).
- [ ] HTTPS is served by the platform; plain HTTP redirects or is closed.
- [ ] `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] Swagger UI opens at `/swagger-ui.html`, and login as `scheduler1` with the demo password works.
- [ ] The nightly reset is scheduled: both secrets are set, and one manual run of `demo-reset` shows `reset: HTTP 204`.
- [ ] `GET /actuator/prometheus` answers 401 without a token and 200 for `admin`.
- [ ] The README links to the demo URL.

## Updating

```sh
docker compose -f docker/compose.demo.yaml --env-file .env.demo --profile https pull
docker compose -f docker/compose.demo.yaml --env-file .env.demo --profile https up -d
```

Leave out `--profile https` when the platform provides HTTPS. New migrations run at start. The demo data is reset at night anyway, so an upgrade needs no data steps.
