# Home Inventory Management System

> **池老师出品 (Produced by 池老师)** — A whole-home item ledger and proactive reminder system that solves four household pain points: "can't find it", "expires unnoticed", "runs out before you know it", and "no records for valuables".

[简体中文](README.md) | English

> **Document convention**: This file and [README.md](README.md) are bilingual counterparts. Section structure, table rows, links, and data correspond one-to-one; whenever either file is changed, the other must be updated in sync.

## Project Overview

| Attribute | Content |
|---|---|
| Deployment | Multi-device browser (desktop / tablet / mobile) + backend service + H2 database, running locally or on a home LAN |
| Tech stack | **Vue 3 + Vant 4 + TypeScript + Vite** (frontend); **Spring Cloud 2026.0.1 + Spring Boot 4.2.1 + H2 + jOOQ + Flyway** (backend) |
| Core scenarios | Find things / avoid expiry waste / never run out / keep asset records |
| Current stage | Complete frontend and backend delivered, including a bitemporal data model, frontend/backend tests, and one-click Docker deployment (PRD v1.0, Database v1.1, API v1.1) |
| Online service | [Live demo](https://home-inventory-16089.app.workbuddy.host/?sharecode=LEMZQD3HSX) (demo account `admin / 123456`) |
| Author | 池老师 |

## Design Principles

The system is built around a single **item ledger**. **Five-level location codes** solve "can't find it"; **expiry and stock calculations** solve "use it up and never run out"; **depreciation and loan records** establish an asset ledger. All calculation rules are defined centrally instead of being scattered across the codebase.

For details see `docs/PRD.md`. The core judgement: household inventory systems succeed or fail not on feature count but on **data-entry friction** — therefore barcode scanning, OCR, and voice input take priority over reporting and analytics.

## Documentation Navigation

| Document | Path | Purpose |
|---|---|---|
| Product Requirements | [docs/PRD.md](docs/PRD.md) | Requirement baseline: goals, scenarios, feature IDs, acceptance criteria, quantitative rules, roadmap |
| Database Design | [docs/DATABASE.md](docs/DATABASE.md) | ER diagram, table structure, field descriptions, indexes, migration strategy (H2) |
| Schema Scripts | [sql/schema.sql](sql/schema.sql) | H2 baseline DDL; actual runtime migrations live in `backend/inventory-service/src/main/resources/db/migration` |
| API Design | [docs/API.md](docs/API.md) | REST API, DTOs, error codes, event conventions |
| Frontend | [frontend/](frontend/) | Vue 3 + Vant 4 + TypeScript + Vite |
| Backend | [backend/](backend/) | Spring Cloud + H2 + jOOQ + Flyway multi-module project |
| Artifact Release (runbook) | [release/HELP.md](release/HELP.md) | Unified version management; actual runbook for publishing to GitHub / Maven Central / npm |
| Release Directory Intro | [release/README.md](release/README.md) | Position of the release directory, file list, and release pipeline overview |
| Docker Deployment (runbook) | [deploy/HELP.md](deploy/HELP.md) | Actual runbook for one-click build and deployment to the Docker stack |
| Deploy Directory Intro | [deploy/README.md](deploy/README.md) | Position of the deploy directory, deployment architecture, and file list |
| This file | README.md ([English](README.en.md)) | Project overview and review guide |

## Key Rules Quick Reference

| Rule | Definition | Default |
|---|---|---|
| Expiry threshold | Days to expiry ≤ threshold enters "expiring soon" | 30 days |
| Urgent threshold | Days to expiry ≤ threshold enters "urgent" | 7 days |
| Suggested restock qty | `max(0, target_stock - qty)` | target = low × 2 |
| Current valuation | `price × (1 - r × years_used / Y)`, floor `price × r` | r = 5% |
| Warranty reminder | Warranty expiry ≤ today + lead days | 30 days |
| Location code | `H01.R03.Z02.C01.S02`, five levels, never reused after deletion | — |
| Consumption rate R | Total outbound quantity in window ÷ window days | Window W = 90 days |
| Predicted empty date | Today + floor(qty ÷ R) | — |
| Predicted purchase notice | Samples ≥ 3 and R > 0 and days left ≤ L | Lead time L = 7 days |
| Scan cycle T_scan | Daily full recalc + event-driven real-time recalc + startup backfill, must be ≤ L / 2 | 1 day / 08:00 |

> Full rules and formulas are in `docs/PRD.md` Section 7 and `docs/DATABASE.md` Section 8; H2 view implementations are in `v_item_snapshot` and `v_consumption_forecast` in `backend/inventory-service/src/main/resources/db/migration/V1__schema.sql`.
> Bitemporal capabilities (system-time versions `*_history` + business time `biz_date` + daily forecast snapshots `consumption_snapshot`) are in `docs/DATABASE.md` Section 9; query endpoints `/api/temporal/*` are in `docs/API.md`.

## Review Guide

Read in the following order to align on the entire design in one review:

1. **PRD Sections 2 and 4** — confirm the four scenarios and feature boundaries (including Section 4.6.1 consumption forecasting module FR-J).
2. **PRD Section 7** — confirm all quantitative rules (the single source of truth for implementation, including consumption rate and notification trigger conditions).
3. **DATABASE Sections 2 and 4** — confirm entity relationships and fields cover requirements (including the consumption_profile table).
4. **API Sections 3 and 4** — confirm REST resource boundaries fit frontend integration (including ConsumptionService / NotificationService).
5. **V1__schema.sql** — review whether the two calculation views match PRD rules.

## Technical Approach

| Layer | Technology | Notes |
|---|---|---|
| Frontend framework | Vue 3 + TypeScript + Vite | Composition API, type-safe, fast builds |
| Mobile UI | Vant 4 | Mobile-first component library, adapts to mobile / tablet / desktop |
| State management | Pinia | Lightweight state management replacing verbose Vuex boilerplate |
| Routing | Vue Router 4 | Page navigation and auth guards |
| HTTP | Axios | Unified request wrapper and error code mapping |
| Service governance | Spring Cloud 2026.0.1 + Spring Boot 4.2.1 (JDK 21) | Gateway + Eureka service discovery |
| Notification | Backend scan writes the `reminder` table + frontend polls `/api/reminders` + browser Notification API | Quiet hours keep items on the board without popups; no OpenFeign remote calls |
| Database | H2 2.5 (file mode, local persistence) | Zero install, single file, fits home scenarios |
| DB migration | Flyway 12 | `V1__schema.sql` (baseline) / `V2__seed.sql` (seed) / `V3__temporal.sql` (bitemporal) / `V4__add_medicine_category.sql` (medicine category) |
| Type-safe SQL | jOOQ 3.21 | Generated from the Flyway-migrated H2 schema with compile-time type checks |
| Build | Maven multi-module (parent pom manages versions) | `inventory-common` / `inventory-eureka-server` / `inventory-gateway` / `inventory-service` |
| Coordinates | `groupId = io.github.ricewines`, root project `inventory-backend` | Java packages use `io.github.ricewines.inventory.*`, service names use `inventory-*` |

> Upgrade notes: Since Spring Boot 4.2, `spring-boot-starter-flyway` and `spring-boot-h2console` independently provide migration and H2 console auto-configuration; the Spring Cloud 2026.0.1 gateway starter is `spring-cloud-starter-gateway-server-webflux` with config prefix `spring.cloud.gateway.server.webflux.*` (`routes` / `discovery.locator` / `globalcors`). jOOQ 3.21 maps `DATE` to `LocalDate` and `TIMESTAMP` to `LocalDateTime`; `JooqConfig` wraps the DataSource with `TransactionAwareDataSourceProxy` so business writes and history versions commit/rollback in the same `@Transactional` transaction.

## Project Structure

```
ricewines/home-inventory/
├── README.md                      # Project overview (Chinese)
├── README.en.md                   # Project overview (English, mirrors README.md)
├── version.txt                    # Single source of truth for version
├── docs/                          # Design documents
├── sql/schema.sql                 # H2 baseline DDL
├── deploy/                        # One-click Docker deployment (compose + nginx + scripts + docs)
│   ├── docker-compose.yaml        # Nginx / Gateway / Service / 3-node Eureka cluster
│   ├── nginx.conf                 # Frontend static assets + /api reverse proxy
│   ├── publish.ps1 / publish.sh   # One-click release: clone GitHub → build → compose up → health check
│   ├── http/Inventory.http        # Smoke request samples
│   ├── HELP.md                    # Deployment runbook (actual execution doc)
│   └── README.md                  # Deploy directory intro (entry http://localhost:5080/)
├── release/                       # Artifact release directory
│   ├── HELP.md                    # Release runbook (actual execution doc)
│   ├── README.md                  # Release directory intro
│   ├── settings-central.xml.example
│   └── http/
├── backend/                       # Root project inventory-backend (groupId: io.github.ricewines)
│   ├── pom.xml                    # Parent pom (dependency and version management)
│   ├── inventory-common/          # Unified response, exceptions, error codes
│   ├── inventory-eureka-server/   # Registry (standalone 5102 locally; 3-node cluster under Docker profile)
│   ├── inventory-gateway/         # API gateway (Spring Cloud Gateway)
│   └── inventory-service/         # Business service (H2 + Flyway + jOOQ)
│       ├── src/main/java/io/github/ricewines/inventory/
│       └── src/main/resources/db/migration/
└── frontend/                      # Project name inventory-frontend
    ├── package.json
    ├── vite.config.ts
    └── src/
        ├── api/                   # Axios wrapper and API modules
        ├── composables/           # Composables (reminder polling and notifications, etc.)
        ├── types/                 # TypeScript domain types
        ├── router/                # Routes and navigation
        ├── stores/                # Pinia stores
        ├── utils/                 # Utilities (calculator, device detection, location paths, reminder notifications)
        ├── views/                 # Pages: overview / items / locations / expiry / forecast / restock / form / login
        └── components/
```

### Backend Naming Mapping

| Original module / name | Current module / name |
|---|---|
| Parent project `home-inventory` (`com.example`) | `inventory-backend` (`io.github.ricewines`) |
| `common` | `inventory-common` |
| `eureka-server` (service name `eureka-server`) | `inventory-eureka-server` (same service name) |
| `gateway` (service name `api-gateway`) | `inventory-gateway` (same service name) |
| `inventory-service` | `inventory-service` (unchanged; already has the `inventory` prefix) |
| Package `com.example.inventory.*` | `io.github.ricewines.inventory.*` (including jOOQ package `io.github.ricewines.inventory.jooq`) |
| Frontend `home-inventory-frontend` | `inventory-frontend` |

> Service discovery: gateway route `lb://inventory-service` is unchanged; in local standalone mode the Eureka console (5102) shows `INVENTORY-SERVICE` and `INVENTORY-GATEWAY`; in Docker cluster mode any node (8761/8762/8763) shows the business service, gateway, and all 3 peer nodes `INVENTORY-EUREKA-SERVER`.

## Quick Start

```bash
# Backend (requires JDK 21 + Maven 3.9+)
cd backend
mvn clean install          # Runs Flyway migrations → generates jOOQ code → packages 4 modules
mvn test                   # 63 backend tests (pure unit + MockMvc integration, in-memory H2 with rollback)

# Eureka registry: standalone mode by default for local development (5102, no profile needed)
mvn -pl inventory-eureka-server spring-boot:run   # http://localhost:5102

# Open two more terminals for the business service and gateway (defaultZone points to localhost:5102)
mvn -pl inventory-service spring-boot:run         # http://localhost:5101 (H2 console /h2-console)
mvn -pl inventory-gateway spring-boot:run         # http://localhost:5100 (unified frontend entry)

# Frontend (requires Node 18+)
cd frontend
npm install
npm run dev                # http://localhost:5173, /api proxied to Docker gateway 6081 by default (override via VITE_PROXY_TARGET)
npm test                   # 53 frontend tests (Vitest + jsdom + @vue/test-utils)
npm run build              # vue-tsc type check + vite build
```

> Ports: local runtime uses 5100–5199 (standalone Eureka 5102, business service 5101, gateway 5100, frontend 5173); the local 3-node cluster scripts use 5110 / 5111 / 5112; Docker containers keep 8761 / 9091 / 8080 internally, while host mapping and entry use 5080 and direct gateway 6081. If occupied, edit each module's `application.yml` (the gateway routes via Eureka service discovery, so business port changes require no gateway change).
> Frontend proxy: in dev mode `/api` points to `http://localhost:6081` (Docker gateway) by default; if using the local gateway on 5100 started via `mvn spring-boot:run`, create `frontend/.env.local` with `VITE_PROXY_TARGET=http://localhost:5100`. A 503 Service Unavailable means the proxy target is not running.
> Data: local H2 file database `D:\Users\CXH\chixuehui-data\database\home-inventory\service.mv.db` (Docker mounts the same directory to `/database`); Flyway V1–V4 runs automatically on first start; plaintext seed passwords are upgraded to BCrypt on startup.
> Dependencies: `frontend/package-lock.json` is not tracked; always install frontend dependencies with `npm install`.

## Docker Deployment (One-Click)

> See [deploy/HELP.md](deploy/HELP.md) for actual deployment steps and [deploy/README.md](deploy/README.md) for the directory intro. Source code is obtained via **git clone from GitHub** (no more `npm pack`); after build, Nginx + Gateway + Service + 3-node Eureka cluster runs the stack.

```powershell
# Windows PowerShell (run from repo root; use -ExecutionPolicy Bypass if script execution is restricted)
powershell -ExecutionPolicy Bypass -File deploy\publish.ps1
```

```bash
# Git Bash / Linux / macOS
bash deploy/publish.sh
```

Local endpoints after publishing: `http://localhost:5080/`; direct gateway `http://localhost:6081/api/`; Eureka console `http://localhost:8761/ | :8762/ | :8763/`.

Deployed online service (ready to use): [https://home-inventory-16089.app.workbuddy.host/?sharecode=LEMZQD3HSX](https://home-inventory-16089.app.workbuddy.host/?sharecode=LEMZQD3HSX) (demo account `admin / 123456`).

### Eureka: Local Standalone / Docker Cluster

- **Local development (default)**: `application.yml` is standalone mode (port 5102, `register-with-eureka: false`, `fetch-registry: false`); `inventory-service` and `inventory-gateway` default `defaultZone` to `http://localhost:5102/eureka/`, so a single node is enough for development; the local 3-node rehearsal scripts use 5110 / 5111 / 5112.
- **Docker deployment (cluster)**: cluster config lives in the `chixuehuidocker` profile section of `application.yml` (single-file multi-document separated by `---`; the former `application-chixuehuidocker.yml` has been merged), activated only with `--spring.profiles.active=chixuehuidocker` (optionally plus `peer2` / `peer3`); all 3 containers listen on 8761 internally, reach each other by compose service names, and replicate the registry across nodes. Details in [backend/inventory-eureka-server/README.md](backend/inventory-eureka-server/README.md).

| Node | Active profile | Container port / host port | `defaultZone` (other nodes) | `my-url` |
|---|---|---|---|---|
| peer1 | `chixuehuidocker` | 8761 / 8761 | `http://inventory-eureka-peer2:8761/eureka/,http://inventory-eureka-peer3:8761/eureka/` | `http://inventory-eureka-peer1:8761/eureka/` |
| peer2 | `chixuehuidocker,peer2` | 8761 / 8762 | `http://inventory-eureka-peer1:8761/eureka/,http://inventory-eureka-peer3:8761/eureka/` | `http://inventory-eureka-peer2:8761/eureka/` |
| peer3 | `chixuehuidocker,peer3` | 8761 / 8763 | `http://inventory-eureka-peer1:8761/eureka/,http://inventory-eureka-peer2:8761/eureka/` | `http://inventory-eureka-peer3:8761/eureka/` |

### Test Layout

| Layer | Location | Coverage |
|---|---|---|
| Backend pure unit tests | `backend/inventory-service/src/test/java/io/github/ricewines/inventory/domain/` | `ForecastMath` (12), `ValuationCalculator` (6), `ExpiryPolicy` (3), `LocationCodes` (5) |
| Backend API integration tests | `backend/inventory-service/src/test/java/io/github/ricewines/inventory/` | `AuthApiTest`, `InventoryApiTest`, `LocationApiTest`, `ConsumptionApiTest`, `SystemApiTest`, `TemporalApiTest`, `H2ConsoleAccessTest` (real Spring context + in-memory H2 + full filter chain, `@Transactional` rollback) |
| Frontend unit tests | `frontend/src/**/__tests__/*.spec.ts` | `calc`, `http`, `app`, `auth`, `AppShell`, `device`, `location`, `notify` |

> Integration tests use `src/test/resources/application-test.yml` (in-memory H2, Eureka client and scheduled scan disabled via `inventory.scan.enabled=false`) and do not touch the local file database.

Demo accounts: `admin / 123456`, `池老师 / 8888`.

## Artifact Release (GitHub / Maven Central / npm)

The project uses root-level `version.txt` as the single version source; one release covers three targets at once: backend jars to Maven Central, frontend package to npm, and source tags/releases plus site docs to GitHub. See [release/HELP.md](release/HELP.md) for full commands and credential setup (directory intro in [release/README.md](release/README.md)).

| Target | Artifacts | Trigger | Notes |
|---|---|---|---|
| GitHub | Source tag / Release, Maven site docs | `git push origin v<Version>` | CI creates the Release automatically and publishes site docs to `gh-pages` |
| Maven Central | 4 backend jars + sources + javadoc (GPG signed) | `mvn clean deploy -Dspring-boot.repackage.skip=true` | Coordinates `io.github.ricewines:inventory-*` |
| npm | Frontend `inventory-frontend` package | `npm publish --access public` | Includes `dist/` and `src/` |

- Version sync: before releasing, write root-level `version.txt` into `backend/pom.xml` (`mvn versions:set`) and `frontend/package.json` (`npm pkg set`).
- CI automation: `.github/workflows/release.yml` runs the three pipelines above when a `v*` tag is pushed; required secrets (`MAVEN_CENTRAL_USERNAME/PASSWORD`, `GPG_PRIVATE_KEY`, `GPG_PASSPHRASE`, `NPM_TOKEN`) are listed in HELP.md Section 8.
- Verification request samples: `release/http/PublishVerify.http`.

---

池老师出品
