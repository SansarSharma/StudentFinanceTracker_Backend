# StudentFinanceTracker Backend

StudentFinanceTracker is a personal finance tracker for students. A student records expenses, gains
and transfers in named worksheets, and the backend turns them into totals, a period-by-category
breakdown and ready-to-plot charts. Admins moderate accounts and watch system health, without ever
seeing a student's financial data. This repository is the backend: a Spring Boot modular monolith
that does all of the calculation, secures every endpoint, and serves a separate Angular frontend
over a REST/JSON API.

- Live demo: <LIVE_DEMO_URL>
- Frontend repository: <FRONTEND_REPO_URL>

## Contents

- [Features](#features)
- [Architecture](#architecture)
- [Security highlights](#security-highlights)
- [Tech stack](#tech-stack)
- [API overview](#api-overview)
- [Running locally](#running-locally)
- [Running with Docker](#running-with-docker)
- [Tests](#tests)
- [Design decisions and tradeoffs](#design-decisions-and-tradeoffs)
- [Project structure](#project-structure)
- [Deployment](#deployment)

## Features

**Students**

- Register and log in. A student is signed in right after registering. Usernames are 3 to 30
  characters of `a-z`, `0-9` and `_`, and are case-insensitive.
- Create, rename and delete worksheets, either empty or by uploading a CSV file.
- Record transactions in a worksheet: an expense, a gain or a net-zero movement (such as a transfer),
  in one of four categories (Food, School, Rent, Miscellaneous), with an amount and the date the money
  moved. Transactions can be edited and deleted.
- View analytics: total gain, total expense, net balance, and a period-by-category breakdown grouped
  by day, week, month, year, five years or decade.
- View charts (pie, bar, line, grouped bar and stacked bar), shaped by the backend and ready to plot.
- Export a worksheet as CSV, save a point-in-time CSV snapshot, or import a CSV as a new worksheet.
- Delete their own account after re-entering their password. The deletion is immediate and
  permanent.
- A student can only ever see and change their own data.

**Admins**

- Log in through a separate admin login. Admins are separate accounts, never students.
- Suspend, ban or restore a student account. A blocked student is locked out within about 30
  seconds, including sessions already open. Moderation never deletes data.
- View the list of users (account information only, never financial data).
- Create other admins, change their own password and delete other admins. The system never allows
  zero admins.
- Monitor the platform through live activity counters (requests per endpoint, recent errors) and a
  persisted audit feed (moderation, failed and blocked logins, admin changes, account deletions).

## Architecture

The backend is a **modular monolith**: one deployable application and one PostgreSQL database,
split into nine services that talk to each other over REST/JSON as if they were separate
microservices. Each service has its own controllers, data types and tables, and services share no
Java classes. Moving a service into its own deployable later would change a base URL, not the code.

| Service | Owns | What it does |
|---|---|---|
| `authenticationService` | no table | Registration and login, JWT issuing, login rate limits, ban enforcement, account deletion, and the security rules for the whole application. |
| `userService` | `users` | Student accounts and their password hashes. The hash never leaves this service. |
| `worksheetService` | `worksheets` | Worksheets, and the authority on who owns which worksheet. |
| `transactionService` | `transactions` | The money entries inside a worksheet. |
| `analyticsService` | no table | The only place money is calculated: totals and the period-by-category breakdown. |
| `chartService` | no table | Turns analytics into chart-ready data. It never recalculates. |
| `csvService` | `stored_csvs` | CSV export, import and saved snapshots. |
| `systemService` | `system_events` | Infrastructure: the internal connector, request-size limits, the activity counters and the audit log. |
| `adminService` | `admins` | Admin accounts, moderation, the user list and the monitoring feeds. |

**Two ports.** Clients use the public port (8080). Service-to-service calls go to `/internal/**`
endpoints on a second connector (8081) that listens only on `127.0.0.1`, so it can't be reached from
outside the host.

**One-way call graph.** Consumers call providers and never the reverse, so there are no cycles.
`GET /internal/worksheets/{id}` is how every consumer checks worksheet ownership. The frontend calls
each service's public API directly; the diagram shows the internal calls and table ownership.

```mermaid
flowchart LR
    auth[authenticationService]
    user[userService]
    admin[adminService]
    system[systemService]
    worksheet[worksheetService]
    transaction[transactionService]
    analytics[analyticsService]
    chart[chartService]
    csv[csvService]
    db[(PostgreSQL)]

    auth --> user
    auth --> admin
    auth --> system
    auth --> worksheet
    auth --> csv
    admin --> user
    admin --> system
    transaction --> worksheet
    analytics --> transaction
    analytics --> worksheet
    chart --> analytics
    chart --> worksheet
    csv --> worksheet
    csv --> transaction

    user --- db
    admin --- db
    system --- db
    worksheet --- db
    transaction --- db
    csv --- db
```

The database schema is created and versioned by Flyway migrations in
`src/main/resources/db/migration`. Hibernate only validates it against the entities at startup.

## Security highlights

- **JWT with role segregation.** Login issues an HS256 token carrying the account id and a role:
  `USER`, `ADMIN` or `SERVICE`. Every route requires a specific role, never just "authenticated".
  Users and admins have separate id sequences, so the role is what keeps user 1 and admin 1 apart.
- **Ownership answered as 404.** Every endpoint that touches a student's data checks that the caller
  owns it. A resource that belongs to someone else gets the same 404, with the same message, as one
  that doesn't exist, so nobody can probe for other users' data.
- **Three barriers on `/internal`.** Internal endpoints are served only on the loopback connector,
  and denied on the public port, matched on the decoded path. A `SERVICE` role is granted only for a
  constant-time match of the shared service token on that connector. The `SERVICE` role rule then
  applies on top.
- **Login rate limits and a per-account cooldown.** In-memory token buckets limit each address, and
  each username and address pair. A per-account cooldown also triggers after repeated failures from
  several addresses, so rotating IP addresses doesn't get around it. One address can contribute at
  most five failures, so no single source can lock a user out. Over the limit, the answer is 429 with
  `Retry-After`.
- **Bans within about 30 seconds.** Each request with a user token checks a 30-second account-state
  cache, so a suspended or banned student loses access quickly, without a token denylist.
- **Timing-safe login.** An unknown username still runs one BCrypt comparison against a real dummy
  hash, so response time doesn't reveal which usernames exist. Passwords are 8 to 72 bytes (BCrypt's
  limit).
- **Audit log.** Moderation, failed and blocked logins, admin changes and account deletions are
  stored as events. The table is trimmed to stay bounded, and display names are sanitized.
- **CSV formula escaping.** Exported cells that start with a formula character are escaped, so a
  downloaded file can't run formulas in a spreadsheet. Imports are parsed with an RFC 4180 parser
  and fully validated before anything is written, with limits on row count and value length.
- **Request-size limits.** Request bodies are capped at 64 KB and CSV uploads at 2 MB. Multipart
  bodies are accepted only on the CSV import path; anywhere else they are refused before parsing.
- **Account deletion as a tombstone.** A student deletes their own account by re-entering their
  password. Their worksheets, transactions and saved CSVs are deleted, every open session is cut
  off, and the account row is kept with an unregistrable name and a password nobody knows, so the
  audit history still points at something. The original username becomes free again.
- **Reserved usernames.** Registration refuses names that impersonate the app or its staff, such as
  `admin`, `adm1n` or `a_d_m_i_n`. This is a deterrent against impersonation, not an access control.
- **Fails loudly on misconfiguration.** The application refuses to start with a short or blank
  secret, an empty admins table and no bootstrap admin, colliding usernames, or invalid rate-limit
  settings.

## Tech stack

| Area | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 4.1.1 (Spring Framework 7.0, Spring Security 7.1) |
| Persistence | Spring Data JPA, Hibernate ORM 7.4, PostgreSQL JDBC driver 42.7 |
| Database | PostgreSQL 14 or newer (developed on 17) |
| Migrations | Flyway 12.4 |
| Authentication | JWT with jjwt 0.12.6 (HS256), BCrypt password hashing |
| API documentation | springdoc-openapi 3.1.0 (off by default) |
| Monitoring | Spring Boot Actuator (health endpoint only) |
| Build | Maven 3.9 through the Maven Wrapper |
| Tests | JUnit 6, Mockito 5, AssertJ 3 |
| Container | Docker, Eclipse Temurin 21 (JDK to build, JRE to run) |

## API overview

All endpoints take and return JSON, except the CSV export (CSV text) and import (multipart upload).
Send the token from a login as `Authorization: Bearer <token>`. "None" means no token is needed.

| Method | Path | Role | Purpose |
|---|---|---|---|
| POST | `/auth/register` | None | Create a student account; returns a token (201). |
| POST | `/auth/login` | None | Student login; returns a token. |
| POST | `/auth/admin/login` | None | Admin login; returns a token. |
| POST | `/account/delete` | USER | Delete your own account after re-entering your password (204). |
| GET | `/users/me` | USER | Your own profile. |
| POST | `/worksheets` | USER | Create a worksheet. |
| GET | `/worksheets` | USER | List your worksheets. |
| GET | `/worksheets/{id}` | USER | Get one of your worksheets. |
| PUT | `/worksheets/{id}` | USER | Rename a worksheet. |
| DELETE | `/worksheets/{id}` | USER | Delete a worksheet and its transactions. |
| POST | `/transactions` | USER | Add a transaction to one of your worksheets. |
| GET | `/transactions?worksheetId=` | USER | List a worksheet's transactions. |
| GET | `/transactions/{id}` | USER | Get one transaction. |
| PUT | `/transactions/{id}` | USER | Edit a transaction. |
| DELETE | `/transactions/{id}` | USER | Delete a transaction. |
| GET | `/analytics?worksheetId=&groupBy=` | USER | Totals and the period-by-category breakdown. `groupBy` is `DAY`, `WEEK`, `MONTH` (default), `YEAR`, `FIVE_YEARS` or `DECADE`. |
| GET | `/charts?worksheetId=&groupBy=` | USER | Chart-ready data for the same groupings. |
| GET | `/csv/export?worksheetId=` | USER | Download a worksheet as CSV. |
| POST | `/csv/import` | USER | Upload a CSV file (part `file`, optional `name`) as a new worksheet. |
| POST | `/csv/save?worksheetId=` | USER | Store a point-in-time CSV snapshot of a worksheet. |
| GET | `/admin/ping` | ADMIN | Check that an admin token works. |
| GET | `/admin/users` | ADMIN | List users (account information only). |
| GET | `/admin/users/{id}` | ADMIN | Get one user's account information. |
| POST | `/admin/users/{id}/suspend` | ADMIN | Suspend a user. |
| POST | `/admin/users/{id}/ban` | ADMIN | Ban a user. |
| POST | `/admin/users/{id}/restore` | ADMIN | Restore a suspended or banned user. |
| POST | `/admin/admins` | ADMIN | Create another admin (201). |
| POST | `/admin/password` | ADMIN | Change your own admin password. |
| DELETE | `/admin/admins/{id}` | ADMIN | Delete another admin (never the last one). |
| GET | `/admin/activity` | ADMIN | Live request counters per endpoint and recent errors. |
| GET | `/admin/events` | ADMIN | The newest audit events. |
| GET | `/actuator/health` | None | Health check, including the database. |

Errors from the services share one JSON shape: `timestamp`, `status`, `error`, `message` and, for
validation errors, `details` (a 429 also carries `retryAfterSeconds`). Errors raised before a request
reaches a service (a missing or wrong-role token, an oversized body, an unknown path) use smaller JSON
bodies of their own, so clients should rely on the status code. Setting `SWAGGER_ENABLED=true` serves the OpenAPI description at `/v3/api-docs` and
Swagger UI at `/swagger-ui.html`.

## Running locally

**Prerequisites**

- JDK 21
- PostgreSQL 14 or newer (developed on 17)
- No Maven installation is needed; the repository includes the Maven Wrapper.

**1. Create the database.** The application creates its tables on first start, but the database
itself must exist, owned by the user the application connects as (on PostgreSQL 15 and newer, only
the owner can create tables in the `public` schema):

```sql
CREATE DATABASE studentfinancetracker;
```

**2. Set the environment variables.** Copy `.env.example` to `.env.local` and fill in the blank
values. `.env.local` is ignored by git. The application reads these variables:

| Variable | Purpose | Required / default |
|---|---|---|
| `DB_HOST` | PostgreSQL host | Required |
| `DB_PORT` | PostgreSQL port | Required |
| `DB_NAME` | Database name | Required |
| `DB_USERNAME` | Database user | Required |
| `DB_PASSWORD` | Database password | Required |
| `DB_SSL_MODE` | PostgreSQL `sslmode` (`disable` locally, `require` for a hosted database) | Required |
| `JWT_SECRET` | Key that signs the tokens; at least 32 bytes | Required |
| `SERVICE_TOKEN` | Shared token for service-to-service calls; at least 32 bytes | Required |
| `ADMIN_BOOTSTRAP_USERNAME` | First admin's username (3 to 30 of `a-z`, `0-9`, `_`) | Required while the admins table is empty |
| `ADMIN_BOOTSTRAP_PASSWORD` | First admin's password (8 to 72 bytes) | Required while the admins table is empty |
| `CORS_ALLOWED_ORIGIN` | The frontend's origin | `http://localhost:4200` |
| `SERVER_PORT` | Public port | `8080` |
| `SERVER_INTERNAL_PORT` | Internal port for service-to-service calls | `8081` |
| `SERVER_INTERNAL_ADDRESS` | Address the internal port listens on; keep it on loopback | `127.0.0.1` |
| `SERVER_TOMCAT_THREADS_MAX` | Public request threads (the internal connector gets twice as many) | `200` |
| `JWT_EXPIRY_MILLIS` | Token lifetime in milliseconds | `3600000` (one hour) |
| `SWAGGER_ENABLED` | Serve the OpenAPI description and Swagger UI | `false` |
| `JPA_SHOW_SQL` | Log SQL statements | `false` |
| `CSV_MAX_UPLOAD_SIZE` | Largest CSV upload | `2MB` |
| `MAX_REQUEST_BODY_SIZE` | Largest non-multipart request body | `64KB` |
| `MULTIPART_PATHS` | Comma-separated paths that accept multipart bodies | `/csv/import` |
| `SERVICES_HTTP_CONNECT_TIMEOUT` | Connect timeout for service-to-service calls | `3s` |
| `SERVICES_HTTP_READ_TIMEOUT` | Read timeout for service-to-service calls | `5s` |
| `INTERNAL_BASE_URL` | Base URL of the internal API | `http://127.0.0.1:<SERVER_INTERNAL_PORT>` |
| `SYSTEM_BASE_URL`, `ADMIN_BASE_URL`, `TRANSACTION_BASE_URL`, `ANALYTICS_BASE_URL`, `WORKSHEET_BASE_URL`, `USER_BASE_URL`, `CSV_BASE_URL` | Per-service base URL; the seam for moving a service into its own deployable | `INTERNAL_BASE_URL` |
| `RATE_LIMIT_GLOBAL_CAPACITY` / `_REFILL_TOKENS` / `_REFILL_PERIOD` | All `/auth` requests, per address | `20` / `1` / `2s` |
| `RATE_LIMIT_USER_LOGIN_CAPACITY` / `_REFILL_TOKENS` / `_REFILL_PERIOD` | Student login, per username and address | `6` / `1` / `1s` |
| `RATE_LIMIT_ADMIN_LOGIN_CAPACITY` / `_REFILL_TOKENS` / `_REFILL_PERIOD` | Admin login, per username and address | `3` / `1` / `5s` |
| `RATE_LIMIT_REGISTER_CAPACITY` / `_REFILL_TOKENS` / `_REFILL_PERIOD` | Registration, per address | `3` / `1` / `1m` |
| `RATE_LIMIT_ACCOUNT_DELETE_CAPACITY` / `_REFILL_TOKENS` / `_REFILL_PERIOD` | Account deletion, per user | `5` / `1` / `1m` |
| `LOCKOUT_USER_LOGIN_FAILURE_THRESHOLD` / `_PER_SOURCE_CAP` / `_WINDOW` / `_COOLDOWN` | Student account cooldown across addresses | `50` / `5` / `15m` / `15m` |
| `LOCKOUT_ADMIN_LOGIN_FAILURE_THRESHOLD` / `_PER_SOURCE_CAP` / `_WINDOW` / `_COOLDOWN` | Admin account cooldown across addresses | `20` / `5` / `15m` / `15m` |

To generate a random secret for `JWT_SECRET` or `SERVICE_TOKEN`:

```powershell
$bytes = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes); ($bytes | ForEach-Object { $_.ToString('x2') }) -join ''
```

```bash
openssl rand -hex 32
```

**3. Run the application** with the Maven Wrapper, from the repository root.

PowerShell:

```powershell
Get-Content .env.local | Where-Object { $_ -match '^\s*[^#\s][^=]*=' } | ForEach-Object {
    $name, $value = $_ -split '=', 2
    Set-Item -Path "env:$($name.Trim())" -Value $value
}
.\mvnw.cmd spring-boot:run
```

bash:

```bash
set -a; . ./.env.local; set +a
sh ./mvnw spring-boot:run
```

In bash, a secret containing `$`, `!` or spaces must be quoted in `.env.local`; hex secrets avoid
the problem. An IDE run configuration with the same variables works too.

On first start, Flyway creates the tables and the application creates the first admin from the
`ADMIN_BOOTSTRAP_*` variables. Change that admin's password afterwards with `POST /admin/password`
and remove the two variables. Check that the application is up (in Windows PowerShell, type `curl.exe`):

```bash
curl http://localhost:8080/actuator/health
```

The answer contains `"status":"UP"`.

## Running with Docker

The `Dockerfile` builds the application in a JDK image and runs it in a JRE image as a non-root
user, in UTC, with JVM memory settings sized for a 512 MB container. The image contains no
configuration; everything comes from environment variables at run time.

```bash
docker build -t studentfinancetracker-backend .
docker run --rm --env-file .env.local -p 8080:8080 studentfinancetracker-backend
```

When PostgreSQL runs on your own machine, set `DB_HOST=host.docker.internal` in the env file, so the
container can reach it. That works as is with Docker Desktop; on Linux, also add
`--add-host=host.docker.internal:host-gateway` to `docker run`. Docker reads env-file values
literally, so they need no quotes.

To try the same memory limit as the hosted instance, add `--memory=512m`. The JVM settings live in
`JAVA_TOOL_OPTIONS` (a heap of 50% of the container's memory, the Serial garbage collector, exit on
out-of-memory, UTC). Overriding that variable replaces the whole value.

## Tests

```powershell
.\mvnw.cmd test
```

```bash
sh ./mvnw test
```

The suite currently has 1133 tests. They are unit tests and need no database or network
access. To run only the authorization tests, add `-Dgroups=authz`. From an IDE, two JUnit suites run
the same sets: `AllTestsSuite` (every test) and `AuthzTestsSuite` (the authorization tests).

The approach:

- **Authorization first.** In every service, the ownership, role and credential rules were the
  first behaviour put under test. Those tests carry the `authz` tag, so the whole system's access
  rules can be run as one suite.
- **Behaviour, not wiring.** Services are tested against mocked ports (repositories and client
  interfaces). The tests prove that a rejected request does no work and that checks run before any
  action (`verifyNoInteractions`, `InOrder`), and that "not yours" and "doesn't exist" fail with the
  same type and message.
- **Real HTTP for clients.** Every service-to-service client is tested against `FakeUpstream`, a real
  local HTTP server. Each client proves its path, method and body, that it sends the service token,
  how it maps a 404 and a 500, and that it fails fast at its read timeout.
- **Deterministic time.** Time-based logic (rate limits, cooldowns, caches) uses an injected clock;
  the tests drive a `MutableClock` instead of sleeping.
- **Known limitations pinned.** Accepted residual behaviours have their own tests, so a change to
  them is noticed.

## Design decisions and tradeoffs

The system is built for its real scale (around 20 users) and names its tradeoffs instead of
engineering ahead of need.

- **Single instance by design.** Rate limits, the login cooldown, the ban cache and the activity
  counters live in memory. They reset on restart and are not shared, so the application runs as
  exactly one instance.
- **HS256 and one shared service token.** One process signs and verifies the tokens, so a symmetric
  key is enough, and all services share one service token for internal calls.
- **Not atomic across services.** A request that spans services, such as a CSV import that creates a
  worksheet and then its rows, is not one transaction. A failure partway leaves the work done so far.
  Each service runs its own short database transaction, and none is held open across a REST call.
- **Unbounded per-user growth.** Worksheets, transactions and saved snapshots per user are not
  capped, and analytics, charts and export load all of a worksheet's rows.
- **No logout endpoint.** Tokens are stateless, so logging out means discarding the token; bans cover
  the case where access must stop now.
- **The backend owns all calculation.** The frontend sends input and displays results; analytics is
  the only place money is calculated (BigDecimal, rounded half-up to two decimals).
- **Moderation never deletes data, and admins never see financial data.** The admin service has no
  client for worksheets or transactions, so the boundary is enforced by structure.

**If it grew**

- **Read scaling:** a read replica or per-service caching, added only on measured need.
- **Multiple instances:** the rate limiter, cooldown, ban cache and activity counters move to a
  shared store such as Redis.
- **Stronger internal trust:** per-service tokens or mutual TLS for internal calls, and RS256 tokens
  if verification ever becomes distributed.
- **Microservice extraction:** a service becomes its own deployable with its own database by
  changing its base URL, because the services already talk over REST.

## Project structure

Each feature is a top-level package ending in `Service` under `com.studentfinancetracker`, and every
service follows the same layers:

```
src/main/java/com/studentfinancetracker/
├── authenticationService/
├── userService/
│   ├── Controller/      thin HTTP entry: Public/ (frontend) and Private/ (/internal, other services)
│   ├── DataToObject/    request and response records, and the mapping between them and the service
│   ├── Service/         business rules and calculations
│   ├── Client/          consumers only: interfaces and REST clients for the services it calls
│   ├── Model/           JPA entities (services that own a table)
│   ├── Repository/      persistence (services that own a table)
│   ├── Enums/  Exception/  Config/  Utility/   (as needed)
│   ...
src/main/resources/
├── application.yaml     every setting, overridable by environment variables
└── db/migration/        Flyway migrations V1 to V6, one per table-owning service
```

The flows are `Controller → DataToObject → Service → Repository` for a service that owns data, and
`Controller → DataToObject → Service → Client → another service's /internal API` for one that
consumes others. Services refer to each other's data by plain ids, never by JPA relations, and each
keeps its own copy of any shared enum.

## Deployment

The backend runs as a Docker container on Render, built from this repository's `Dockerfile`, with
PostgreSQL hosted on Neon (`DB_SSL_MODE=require`). Render terminates HTTPS and forwards to port 8080;
the internal port never leaves the container. Render's health check uses `/actuator/health`, which
also reports the database. The service runs as a single instance on 512 MB, and all configuration is
set as environment variables in Render's dashboard.
