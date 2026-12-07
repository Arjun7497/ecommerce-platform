# Roadmap

Working checklist. Tick items off (`- [x]`) as they are finished. Each item is meant to be a small, self-contained piece of work.

Where the code is today: the backend has user, product, order and notification services connected by Kafka. The frontend is a single page (product list, search, cart counter). `react-router-dom`, `react-hook-form`, `zod` and `recharts` are installed but not used yet, and `authSlice`, `cartSlice` and `api.js` already exist.

---

## 1. React UI: day-by-day plan

Each day adds one screen and teaches one or two concepts. Every day ends with a Vitest test for the new piece (MSW is already set up in `src/mocks`) and a manual check in the browser. Backend endpoints for every screen already exist unless noted.

| Day | Screen / task | You will learn | Backend it uses |
|---|---|---|---|
| [ ] 1 | **App shell and routing**: header, nav, `<Routes>`, 404 page; move the current catalog to `/` | React Router, layout routes, `Link`/`NavLink` | none |
| [ ] 2 | **Product list polish**: loading skeleton, empty state, error state, pagination | `useEffect`, loading/error state, paging params | `GET /products` |
| [ ] 3 | **Product detail page** `/products/:id` | route params, `useParams`, fetch by id | `GET /products/{id}` |
| [ ] 4 | **Search and category filter** with debounce, synced to the URL query string | controlled inputs, `useSearchParams`, custom hook (`useDebounce`) | `/products/search`, `/products/category/{c}` |
| [ ] 5 | **Cart page** `/cart`: change quantity, remove, totals, persist to `localStorage` | Redux Toolkit slices and selectors, derived state | none (uses `cartSlice`) |
| [ ] 6 | **Register page** with validation | `react-hook-form` + `zod`, form errors | `POST /users/register` |
| [ ] 7 | **Login page** and auth state; show the user in the header; logout | thunks, `authSlice`, axios interceptor (token already attached) | `POST /users/login` |
| [ ] 8 | **Protected routes**: redirect to `/login` and back; restore the session on refresh | route guards, `Navigate`, state in `location` | `GET /users/{id}` |
| [ ] 9 | **Checkout page**: shipping address form, order summary, place order, clear cart | multi-field forms, mutations, handling API errors (e.g. insufficient stock) | `POST /orders` |
| [ ] 10 | **Order confirmation page** | navigating with data, success state | `GET /orders/{id}` |
| [ ] 11 | **My Orders page**: list with status badges and pagination | tables/lists, reusable `StatusBadge` component | `GET /orders/user/{userId}` |
| [ ] 12 | **Order detail page** with a status-history timeline | composing components, timeline UI | `GET /orders/{id}`, `GET /orders/{id}/history` (add to `api.js`) |
| [ ] 13 | **Cancel order** button, shown only when the transition is legal; confirm dialog | conditional rendering, modal, optimistic UI | `PATCH /orders/{id}/status` |
| [ ] 14 | **Toasts and global error handling**: success/error notifications, error boundary, 401 handling | context, error boundaries, interceptors | none |
| [ ] 15 | **Admin: product management** table with create/edit/delete form | CRUD UI, reusable form component, role-gated route | `POST/PUT/DELETE /products` |
| [ ] 16 | **Admin: order management**: view all orders, change status via a dropdown limited to legal transitions | state machines in the UI | needs an "all orders" endpoint (see Backend) |
| [ ] 17 | **Admin: dashboard** with order and revenue charts | `recharts`, data aggregation | needs a stats endpoint (see Backend) |
| [ ] 18 | **User profile page** (view, edit name/password) | forms with prefilled data | needs an update-profile endpoint |
| [ ] 19 | **Responsive and accessible pass**: mobile layout, keyboard focus, labels, contrast | CSS, a11y checks | none |
| [ ] 20 | **Performance**: lazy-loaded routes, `React.memo`/`useMemo` where measured, image lazy loading | `React.lazy`, `Suspense`, profiler | none |
| [ ] 21 | **Migrate data fetching to TanStack Query** (optional): caching, refetch, invalidation | server state vs client state | none |
| [ ] 22 | **Cypress BDD**: extend `shopping.feature` to cover register, login, checkout, my orders | E2E tests, Gherkin | whole stack |

Related frontend clean-up that can be done at any point:
- [ ] Replace the hardcoded `userId` usage in `.vscode/http/orders.http`-style flows with the logged-in user in the UI.
- [ ] Move the inline `App.jsx` header and search into their own components.
- [ ] Add ESLint to the frontend CI workflow (`npm run lint` exists but `frontend-ci.yml` should be checked to confirm it runs).

---

## 2. Improvements (fix or harden what already exists)

### Reliability
- [ ] **Dead-letter topic** for failed Kafka messages. Today each consumer retries 5 times and then silently skips the record (product-service and notification-service).
- [ ] **Transactional outbox** in order-service. `OrderEventPublisher` sends after commit, so a crash between commit and send loses the event.
- [ ] **Idempotent consumers**: redelivery must not reserve stock twice or send duplicate mails (track processed event ids / orderIds).
- [ ] **Timeouts, retries and a circuit breaker** on order-service's `ProductClient` (`RestTemplate`). Consider Resilience4j.
- [ ] Decide what happens when product-service is down while an order is created.
- [ ] Create Kafka topics from one place. Order-service owns them today, which causes the 1-partition problem if a consumer starts first. Alternatively add the same `NewTopic` beans to each consumer.

### Notification service
- [ ] Send the mail to the **customer** too (needs the user's email, via user-service or an email field in the event), not only the fixed `notification.recipient`.
- [ ] HTML email templates (Thymeleaf) with item names and prices, instead of the plain text with IDs only.
- [ ] Make the mail sending asynchronous or isolated so a slow SMTP server doesn't stall Kafka consumption.
- [ ] Record sent notifications (small DB table) for audit and de-duplication.
- [ ] Real SMTP provider configuration via secrets (not committed), with a `.env.example`.
- [ ] Add a Kafka consumer test (`@EmbeddedKafka` or Testcontainers) for notification-service. Only the email service has unit tests now.

### Security
- [ ] Enforce authentication and roles (customer/admin) on product and order endpoints. Confirm what is protected today.
- [ ] Make sure a user can only read and cancel their own orders.
- [ ] Move secrets (DB passwords, JWT secret, SMTP) out of compose and yml defaults into env/secret store for deployed environments.
- [ ] Store the JWT in a safer place than `localStorage` (httpOnly cookie) and add refresh tokens.
- [ ] Rate limiting on login and register.

### Testing and CI
- [ ] Re-enable the commented-out integration and BDD jobs in the CI workflows.
- [ ] Add integration tests (Testcontainers) for product-service and order-service. Only user-service has them.
- [ ] Apply the JaCoCo 80% check to all services, not just user-service.
- [ ] Add a CI workflow for notification-service (copy `product-service-ci.yml`) and a Terraform/ECS entry for it.
- [ ] Contract tests for the Kafka event payloads (the event records are copied into three services and can drift).
- [ ] Fix the stale README: it describes three services, a different layout and old file lists. `AUDIT.md` is a historical log.

### Backend quality
- [ ] Standardize error responses (one error shape, `ProblemDetail`) across services.
- [ ] Add pagination and sorting to every list endpoint.
- [ ] Structured logging with a correlation/trace id carried through HTTP and Kafka headers.
- [ ] Share the event records through a small common module instead of copying them (trade-off: couples releases).
- [ ] Add the notification service and MailHog to `README.md` and the `.vscode/tasks.json` shortcuts.

---

## 3. Future enhancements (new features)

### Customer-facing
- [ ] Product images (upload to S3, served via CDN) and multiple images per product.
- [ ] Product reviews and ratings.
- [ ] Wishlist.
- [ ] Persisted server-side cart (survives across devices).
- [ ] Coupons and discount codes.
- [ ] Address book and saved shipping addresses.
- [ ] Order tracking page driven by the status history.
- [ ] "Forgot password" and email verification flow (reuses the notification service).

### Platform
- [ ] **Payment service** (Stripe test mode): order stays `PENDING` until `payment.succeeded`; failed payment cancels the order and releases stock (a saga across order, payment, product).
- [ ] **API gateway** (Spring Cloud Gateway) in front of the services, replacing the nginx proxy routes and centralizing auth.
- [ ] Service discovery / config server, or just document why not needed.
- [ ] Search with Elasticsearch/OpenSearch for the catalog.
- [ ] Redis cache for hot product reads.
- [ ] Inventory low-stock alert emails to the admin (new event from product-service).
- [ ] More notification channels (SMS, push) behind one interface.
- [ ] Admin audit log.

### Operations
- [ ] Observability: Actuator health/metrics on every service, Prometheus + Grafana, distributed tracing (OpenTelemetry).
- [ ] Centralized logs (ELK or CloudWatch).
- [ ] Health checks and readiness probes in compose and the ECS task definitions.
- [ ] Deploy Kafka and mail in AWS (MSK/SES) via Terraform; today the Terraform covers the existing services only.
- [ ] Database backup and restore runbook.
- [ ] Load testing (k6) to find the first bottleneck.

---

## 4. Suggested order

1. Frontend days 1-5 (shell, catalog, cart). These need nothing new on the backend.
2. Frontend days 6-14 (auth, checkout, orders). Meanwhile do **Reliability: dead-letter topic and idempotent consumers**, since checkout will start generating real events.
3. **Security** items before building the admin screens (days 15-18).
4. Payment service saga once the order flow works end to end.
5. CI/test improvements in small pieces alongside everything else, because they are quick wins.

New backend work needed by the UI (add as you reach it):
- [ ] `GET /orders` (admin, all orders, paginated, filter by status): UI day 16.
- [ ] Order statistics endpoint (counts and revenue by day/status): UI day 17.
- [ ] `PUT /users/{id}` update profile and change password: UI day 18.
