# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Layout

Polyglot monorepo: four independent Spring Boot 3.2 / Java 21 services under `services/` (user 8081, product 8082, order 8083, notification 8084), a React 18 + Vite frontend in `frontend/`, Terraform in `infrastructure/terraform/`, and per-service GitHub Actions workflows in `.github/workflows/`. The root `pom.xml` is only an aggregator; each service has its own `pom.xml` (parent `spring-boot-starter-parent`, no shared parent/BOM) and its own Dockerfile and CI workflow. A new service must be added to the root `pom.xml` modules and `docker-compose.yml`. There is no root `package.json`; run npm from `frontend/`.

## Commands

Backend (run from the repo root, or `cd` into a service):
```
mvn test --no-transfer-progress                                  # all services, via the reactor
mvn -f services/order-service/pom.xml test                       # one service
mvn -f services/order-service/pom.xml test -Dtest=OrderStatusTransitionTest            # one class
mvn -f services/order-service/pom.xml test -Dtest=OrderServiceTest#methodName          # one method
mvn -f services/user-service/pom.xml verify -Dtest="**/*IT"      # integration tests (Testcontainers, needs Docker)
```
CI runs unit tests as `-Dtest="**/*Test"`. Integration and BDD jobs are commented out in the CI workflows. Only user-service has IT and Cucumber suites. JaCoCo enforces an 80% line-coverage minimum only in user-service's `pom.xml`.

Frontend (from `frontend/`): `npm ci`, `npm run dev`, `npm test` (Vitest, single run), `npx vitest run src/__tests__/hooks/useCart.test.js` (single file), `npm run lint`, `npm run test:e2e` (Cypress).

Full stack: `docker compose up --build` (Postgres x3, Kafka, Kafka UI :8090, MailHog UI :8025, all services, frontend :3000). Databases only: `docker compose up postgres-user postgres-product postgres-order -d --wait`. Host ports for the DBs are 5432 (user), 5433 (product), 5434 (order).

## Architecture

- **Database per service**, Flyway migrations in each service's `src/main/resources/db/migration`, `ddl-auto: validate`. Schema changes require a new `V<n>__*.sql`, because Hibernate won't alter tables.
- **Sync call:** order-service calls product-service over HTTP (`ProductClient`, `PRODUCT_SERVICE_URL`) to validate products/stock when creating an order.
- **Async events (Kafka, topics `order.created` and `order.status-changed`):** order-service is the only producer. `OrderEventPublisher` sends from `@TransactionalEventListener(AFTER_COMMIT)`, keyed by orderId. There is no outbox, so a crash between commit and send loses the event. The topics are created by order-service's `KafkaTopicConfig` with 3 partitions.
  - **product-service** consumes both topics to reserve stock (`StockReservation`) on create and release it on `CANCELLED`.
  - **notification-service** consumes both topics and emails `notification.recipient` (property / `NOTIFICATION_RECIPIENT`) via SMTP (`MAIL_*` env vars; MailHog in compose).
- **Event DTOs are duplicated per service, not shared.** Each consumer has its own `OrderCreatedEvent`/`OrderStatusChangedEvent` records mirroring order-service's. Consumers deserialize with `spring.json.use.type.headers: false`, a per-listener `spring.json.value.default.type`, and `trusted.packages` set to the consumer's own event package. If you change an event payload, update all copies (order, product, notification). Order-service's status is an enum, but consumers receive it as a `String`.
- **Consumer error handling:** each consumer defines `DefaultErrorHandler` (5 retries, 1s apart, then the record is skipped; there is no DLT).
- **Order status workflow:** `Order.OrderStatus.canTransitionTo` defines the legal transitions. `OrderService` rejects others with `InvalidStatusTransitionException` and records each change in `OrderStatusHistory`.
- **Frontend routing:** nginx (`frontend/nginx.conf`) proxies `/api/v1/{users,products,orders}/` to the matching service. The notification service has no public API.
- **Auth:** JWT issued by user-service (`JwtService`).

## Gotchas

- Start order-service before (or with) any new Kafka consumer. If a consumer starts first, the topic is auto-created with 1 partition and the consumer won't see the partitions order-service adds later until the next metadata refresh (~5 min). In compose, notification-service `depends_on` order-service for this reason.
- `.vscode/tasks.json` and `.vscode/http/*.http` hold the dev shortcuts and sample API requests. `hoppscotch/` has an equivalent API collection.
- `scripts/refresh-aws-secrets.sh` pushes the shell's AWS credentials to GitHub Actions secrets via `gh` (the CI uses temporary AWS session credentials).
- `ROADMAP.md` is the user's working checklist (day-by-day React UI plan, improvements, future features). When a task completes an item, tick its `- [ ]` box.
- `AUDIT.md` and `Notes.md` are historical notes, not specs.
