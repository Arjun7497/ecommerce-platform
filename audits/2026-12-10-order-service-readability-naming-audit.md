# Readability & Naming Audit: order-service

- **Date:** 2026-12-10
- **Scope:** `services/order-service/src/main/java/**`, `src/main/resources/application.yml`, and the two test classes in `src/test/java/com/ecommerce/order/unit/`
- **Method:** Manual read of every file in scope. Cross-checks done with grep (spelling, `static final`, boolean params, underscore identifiers).
- **Rubric:** Importance is 1-10. 10 means fix now, 1 means cosmetic.
- **Not covered:** user-, product- and notification-service, and the frontend. Cross-service impacts are mentioned only where a rename would break them.
- **Author:** Written by hand. The `readability-naming-reviewer` subagent (`.claude/agents/readability-naming-reviewer.md`) was created in the same session but was not used to produce this report.

## 1. Summary

order-service is in good shape. No method takes more than 3 parameters, there are no boolean parameters, there are no nested ternaries, and comments explain *why* (see the Javadoc on `OrderEventPublisher`). The issues are about consistency and a handful of magic values, not about cryptic code.

| Category | Findings | Highest importance |
|---|---|---|
| Naming conventions | 5 | 4 |
| Naming consistency | 3 | 4 |
| Readability | 4 | 5 |
| Function signatures | 3 | 4 |

**Top 5**
1. **R-01** (5/10): `OrderService.createOrder` packs remote call, validation and mapping into one 15-line lambda.
2. **N-01** (4/10): Two vocabularies for the same concept, `from/to` vs `previous/new`, plus a vague `status` parameter.
3. **N-02** (4/10): `OrderEventPublisher.on(...)` overloads don't state intent.
4. **R-02** (4/10): Magic numbers and strings (`"10"`, `partitions(3)`, the duplicated default URL).
5. **S-01** (4/10): `OrderExceptionHandler` returns raw `Map<String,String>` from three identical handlers.

## 2. Findings

### R-01: Long lambda in `createOrder` mixes three concerns (5/10)
- **Location:** `service/OrderService.java:40-53` (`createOrder`, lambda param `itemReq`)
- **Evidence:** The lambda calls `productClient.getProduct(...)`, throws `InsufficientStockException`, computes `subtotal` and builds an `OrderItem`.
- **Remediation:** Extract the lambda body into a named private method (drop-in):
```java
List<OrderItem> items = request.getItems().stream().map(this::buildOrderItem).toList();
...
private OrderItem buildOrderItem(CreateOrderRequest.OrderItemRequest itemRequest) {
    var product = productClient.getProduct(itemRequest.getProductId());
    if (product.getStockQuantity() < itemRequest.getQuantity()) {
        throw new InsufficientStockException(itemRequest.getProductId(), product.getStockQuantity());
    }
    BigDecimal subtotal = product.getPrice().multiply(BigDecimal.valueOf(itemRequest.getQuantity()));
    return OrderItem.builder()
            .productId(itemRequest.getProductId())
            .productName(product.getName())
            .quantity(itemRequest.getQuantity())
            .unitPrice(product.getPrice())
            .subtotal(subtotal)
            .build();
}
```
- **Risk:** None (private refactor). `OrderServiceTest` exercises `createOrder` only through the public API.

### N-01: Two vocabularies for one concept, plus vague parameter names (4/10)
- **Location:**
  - `from/to`: `model/OrderStatusHistory.java:27,31` (`fromStatus`, `toStatus`), `dto/OrderStatusHistoryResponse.java:8-9`, `exception/InvalidStatusTransitionException.java:6` (`from`, `to`), `OrderService.java:111` (`recordHistory(UUID orderId, ..., from, to)`)
  - `previous/new`: `event/OrderStatusChangedEvent.java:10-11` (`previousStatus`, `newStatus`), `OrderService.java:90` (local `previous`)
  - Vague names: `OrderService.updateStatus(UUID id, Order.OrderStatus status)` at `:87`, and `findHistory(UUID id)` at `:102`
- **Evidence:** `updateStatus` receives `status` but also reads `order.getStatus()`, so two things are called "status" in one method.
- **Remediation:** Rename the parameters and locals only. Leave record and event fields alone.
```java
@Transactional
public OrderResponse updateStatus(UUID orderId, Order.OrderStatus newStatus) {
    Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new OrderNotFoundException(orderId));
    Order.OrderStatus previousStatus = order.getStatus();
    if (!previousStatus.canTransitionTo(newStatus)) {
        throw new InvalidStatusTransitionException(previousStatus, newStatus);
    }
    order.setStatus(newStatus);
    Order saved = orderRepository.save(order);
    recordHistory(saved.getId(), previousStatus, newStatus);
    eventPublisher.publishEvent(new OrderStatusChangedEvent(
            saved.getId(), saved.getUserId(), previousStatus, newStatus));
    return toResponse(saved);
}
// findHistory(UUID orderId)
```
- **Risk:** Parameter and local renames are safe. **Do not** rename `OrderStatusChangedEvent` fields: they are the Kafka payload and are duplicated in product- and notification-service (CLAUDE.md). Renaming `OrderStatusHistory.fromStatus/toStatus` also touches the repository method `findByOrderIdOrderByChangedAtAsc` and the DB columns (Flyway). Document the two vocabularies instead (see the guide).

### N-02: `OrderEventPublisher.on(...)` overloads don't state intent (4/10)
- **Location:** `event/OrderEventPublisher.java:35` and `:40`, both named `on`
- **Evidence:** `public void on(OrderCreatedEvent event)` and `public void on(OrderStatusChangedEvent event)`. The call site and stack traces read `on(...)`, and the verb doesn't say it publishes to Kafka.
- **Remediation:**
```java
@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
public void publishOrderCreated(OrderCreatedEvent event) { ... }

@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
public void publishOrderStatusChanged(OrderStatusChangedEvent event) { ... }
```
- **Risk:** Low. Spring dispatches by parameter type, not by method name. Before renaming, grep for direct `.on(` callers. **Unable to verify**, because no test for the publisher exists in the files read.

### R-02: Magic numbers and strings (4/10)
- **Location:**
  - `controller/OrderController.java:45-46`: `defaultValue = "0"` and `"10"`
  - `config/KafkaTopicConfig.java:14,19`: `partitions(3).replicas(1)` duplicated
  - `client/ProductClient.java:18` and `application.yml:40`: the default `http://localhost:8082` is declared twice
  - `client/ProductClient.java:25`: `"/api/v1/products/"`
  - `model/Order.java:39` and `model/OrderItem.java:35,38`: `precision = 10, scale = 2` repeated three times. JPA annotation values; low priority.
- **Remediation:**
```java
// OrderController
private static final String DEFAULT_PAGE = "0";
private static final String DEFAULT_PAGE_SIZE = "10";
@RequestParam(defaultValue = DEFAULT_PAGE) int page,
@RequestParam(defaultValue = DEFAULT_PAGE_SIZE) int size

// KafkaTopicConfig
private static final int TOPIC_PARTITIONS = 3;
private static final int TOPIC_REPLICAS = 1;
private static NewTopic topic(String name) {
    return TopicBuilder.name(name).partitions(TOPIC_PARTITIONS).replicas(TOPIC_REPLICAS).build();
}

// ProductClient: drop the duplicated default (application.yml already supplies one)
@Value("${product.service.url}") String productServiceUrl
private static final String PRODUCTS_PATH = "/api/v1/products/";
```
- **Risk:** None for the constants. Removing the `@Value` default means any test that builds `ProductClient` without the property will fail to start. **Unable to verify**; a grep for `ProductClient` in `src/test` would prove it.

### S-01: Raw `Map<String,String>` return type, three identical handlers (4/10)
- **Location:** `exception/OrderExceptionHandler.java:14,20,26`
- **Evidence:** `ResponseEntity<Map<String, String>>` with `Map.of("message", ...)` repeated three times. The map type hides the response contract.
- **Remediation:**
```java
@ExceptionHandler(OrderNotFoundException.class)
public ProblemDetail handleNotFound(OrderNotFoundException exception) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
}

@ExceptionHandler({InvalidStatusTransitionException.class, InsufficientStockException.class})
public ProblemDetail handleConflict(RuntimeException exception) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
}
```
- **Risk:** Breaking for clients. The JSON key changes from `message` to `detail`, and the content type becomes `application/problem+json`. **Unable to verify** which clients read `message`; run `grep -rn "\.message" frontend/src` to prove it.

### N-03: Mixed DTO styles and a redundant enum prefix (3/10)
- **Location:**
  - `dto/OrderStatusHistoryResponse.java:7` is a `record`, while `dto/OrderResponse.java:12-14` and `dto/CreateOrderRequest.java:13` use Lombok `@Data`.
  - `model/Order.java:51`: `Order.OrderStatus` repeats the prefix at every use (`Order.OrderStatus` appears in about 10 files).
  - `client/ProductClient.java:31`: `ProductDto` is the only `*Dto` type. All others use `*Request`/`*Response`.
- **Remediation:** None required. Adopt the rule in the guide (§3) for new types. If you want one consistent style, the cheapest step is to make new response DTOs `record`s.
- **Risk:** Renaming `Order.OrderStatus` to `Order.Status` is a wide mechanical change, and `OrderStatus` is imported by name in the event classes.

### N-04: `OrderServiceConfig` is named after the service, not its content (3/10)
- **Location:** `config/OrderServiceConfig.java:8`. It holds a single `RestTemplate` bean.
- **Remediation:**
```java
@Configuration
public class HttpClientConfig {
    @Bean
    RestTemplate restTemplate() { return new RestTemplate(); }
}
```
- **Risk:** None unless something references the class by name. **Unable to verify**; grep `OrderServiceConfig`.

### R-03: `null` passed as an argument to mean "no previous status" (3/10)
- **Location:** `service/OrderService.java:71`: `recordHistory(saved.getId(), null, saved.getStatus())`
- **Remediation:**
```java
recordInitialStatus(saved.getId(), saved.getStatus());
...
private void recordInitialStatus(UUID orderId, Order.OrderStatus status) {
    recordHistory(orderId, null, status);
}
```
- **Risk:** None. The `fromStatus` column is already nullable (`OrderStatusHistory.java:26-27` has no `nullable = false`).

### S-02: Boxed `Integer` vs primitive `int` for the same quantity (3/10)
- **Location:**
  - Boxed: `dto/CreateOrderRequest.java:31` (`Integer quantity`), `client/ProductClient.java:35` (`Integer stockQuantity`), `model/OrderItem.java:33`
  - Primitive: `event/OrderCreatedEvent.java:15` (`int quantity`), `exception/InsufficientStockException.java:6` (`int available`)
- **Evidence:** `OrderService.java:42` unboxes `product.getStockQuantity() < itemReq.getQuantity()`. A null from the product-service response would throw a `NullPointerException` at that line.
- **Remediation:** Keep `Integer` on request DTOs (that is what makes `@NotNull` meaningful). Make the unboxing explicit, or validate the product response:
```java
int available = Objects.requireNonNull(product.getStockQuantity(), "product-service returned no stockQuantity");
```
- **Risk:** None.

### N-05: Same concept, several event-topic names (2/10)
- **Location:** `event/OrderEventPublisher.java:23-24` (`createdTopic`, `statusChangedTopic`) vs `config/KafkaTopicConfig.java:13,18` (`orderCreatedTopic`, `orderStatusChangedTopic`) vs yml keys `order-created`, `order-status-changed`. The same two `@Value` strings are also repeated four times (`OrderEventPublisher.java:27-28`, `KafkaTopicConfig.java:13,18`).
- **Remediation:** Rename the publisher fields to `orderCreatedTopic` and `orderStatusChangedTopic`. Optionally centralize with `@ConfigurationProperties(prefix = "kafka.topics")`.
- **Risk:** None.

### N-06: Test naming styles differ between the two test classes (3/10)
- **Location:**
  - `unit/OrderServiceTest.java:38,55,70,105`: `shouldCreateOrder_whenStockSufficient`, `shouldThrow_whenInsufficientStock`
  - `unit/OrderStatusTransitionTest.java:12,20,28`: `allowsForwardFlow`, `terminalStatesAllowNothing`, `rejectsSkipsAndBackwardMoves`. No `@DisplayName` was found on these in the grep output.
- **Remediation:**
```java
void shouldAllowForwardFlow() { ... }
void shouldAllowNothing_fromTerminalStates() { ... }
void shouldReject_skipsAndBackwardMoves() { ... }
```
- **Risk:** None. The CI filter `-Dtest="**/*Test"` matches class names, not method names.

### N-07: Short or numbered names in wider scopes (2/10)
- **Location:**
  - `service/OrderService.java:107`: lambda `h` over a history row
  - `service/OrderService.java:40`: `itemReq`. Elsewhere the code spells out `request`.
  - `event/OrderCreatedEvent.java:23`: lambda `i`
  - `unit/OrderServiceTest.java:71-82`: `productId1`, `productId2`, `p1`, `p2`, `item1`, `item2`
- **Remediation:** `h` → `history`, `itemReq` → `itemRequest`, `i` → `item`. In the test, use `mouse`/`keyboard` (the product names it already uses) instead of `p1`/`p2`.
- **Risk:** None. Short lambda names over a one-line expression are acceptable; the renames are optional.

### R-04: Optional simplifications (2/10)
- **Location:** `model/Order.java:54-60`. `canTransitionTo` hand-writes each transition with `||`. It reads fine today; it only becomes hard to read if more statuses are added.
- **Remediation (optional):**
```java
public boolean canTransitionTo(OrderStatus next) {
    return allowedNext().contains(next);
}
private Set<OrderStatus> allowedNext() {
    return switch (this) {
        case PENDING -> EnumSet.of(CONFIRMED, CANCELLED);
        case CONFIRMED -> EnumSet.of(SHIPPED, CANCELLED);
        case SHIPPED -> EnumSet.of(DELIVERED);
        case DELIVERED, CANCELLED -> EnumSet.noneOf(OrderStatus.class);
    };
}
```
- **Risk:** None. `OrderStatusTransitionTest` covers the behavior.

### N-08: British spelling `CANCELLED` is the only spelling outlier (3/10)
- **Location:** `model/Order.java:52` (`CANCELLED`); also `OrderStatusTransitionTest` (3 uses).
- **Evidence:** Grep for `colour|behaviour|initialis|serialis|organis|centre|favourite|licence` found nothing in the repo. Everything else in the code is American English.
- **Remediation:** **Do not rename.** It is a persisted value (`@Enumerated(EnumType.STRING)` at `Order.java:34` and `OrderStatusHistory.java:26,29`), a Kafka payload value, and a string literal in product-service `OrderEventConsumer.java:28`. Record it as a deliberate exception in the guide.
- **Risk:** Renaming would break stored rows and the cross-service string match, and needs a Flyway data migration. No `CANCELLED` or `CHECK` literal appears in the order-service migrations (grep of `db/migration/*.sql`), so the schema itself doesn't constrain the value. **Unable to verify** the column type; read `V1__create_orders.sql` to confirm.

### Checked, no finding
- **Parameter count:** Maximum is 3 (`OrderEventPublisher` constructor, `recordHistory`, `OrderController.getByUser`, `ProductClient` has 2).
- **Boolean parameters:** None in `src/main`.
- **Constants:** There is no `static final` in order-service main code, so UPPER_CASE consistency is untestable. R-02 would introduce the first ones.
- **Private-method underscore convention:** Not applicable to Java and not used in the code.
- **Ternaries:** None in order-service main code.
- **Comments:** Only `OrderEventPublisher.java:10-17` (a *why* comment). No restating comments found.
- **Controller `get*` → service `find*` → repository `find*`:** Consistent layering, so not reported.

## 3. Naming Convention Guide (derived from order-service)

| Area | Rule | Observed practice | Outliers |
|---|---|---|---|
| Packages | `com.ecommerce.order.<layer>` | `controller`, `service`, `repository`, `model`, `dto`, `event`, `exception`, `client`, `config` | none |
| Classes | Noun, role suffix | `OrderService`, `OrderController`, `OrderRepository`, `*Request`, `*Response`, `*Event`, `*Exception` | `ProductDto` (N-03), `OrderServiceConfig` (N-04) |
| Entities | Singular noun, table in plural snake_case | `Order` → `orders`, `OrderItem` → `order_items` | none |
| Nested enums | No parent prefix | `User.Role` style | `Order.OrderStatus` (N-03) |
| Methods, controller | Lowercase verb phrase; `get*` for reads | `create`, `getById`, `getHistory`, `updateStatus` | none |
| Methods, service | `find*` for reads, verb + noun for writes | `findById`, `findByUser`, `createOrder`, `updateStatus` | `createOrder` repeats the type (service is already `OrderService`); prefer `create` |
| Methods, event handlers | `publish<Event>` (producer), `on<Event>` (consumer) | consumers use `onOrderCreated`; publisher uses bare `on` | N-02 |
| Variables | Full words; one-letter names only in one-line lambdas | `request`, `order`, `saved`, `previous` | `h`, `i`, `itemReq`, `p1/p2` (N-07) |
| Status transitions | Use `previousStatus` / `newStatus` for in-memory code; `fromStatus` / `toStatus` for persisted history | both in use | N-01. Keep both, document, don't mix within one class |
| Constants | `UPPER_SNAKE_CASE`, `private static final` | none present | R-02 |
| Booleans | `is`/`has`/`can` prefix on methods | `canTransitionTo` | none |
| Spelling | American English | all code | `CANCELLED` (N-08, wire value, keep) |
| DTOs | Requests: `@Data` class with Bean Validation. Responses and events: `record` for new types | mixed | N-03 |
| Test methods | `shouldX_whenY` with `@DisplayName` | `OrderServiceTest` | `OrderStatusTransitionTest` (N-06) |
| Parameters | ≤3 per method, no booleans, no `null` sentinels | held everywhere | R-03 |

## 4. Suggested Enforcement

Only rules that would have caught the findings above. Checkstyle (via `maven-checkstyle-plugin`, not currently in the order-service `pom.xml`; **Unable to verify** without reading it):

```xml
<module name="MagicNumber">
  <property name="ignoreNumbers" value="-1, 0, 1, 2"/>
  <property name="ignoreAnnotation" value="true"/>
</module>
<module name="ParameterNumber"><property name="max" value="3"/></module>
<module name="LocalVariableName">
  <property name="format" value="^[a-z][a-zA-Z0-9]{2,}$"/>
  <property name="allowOneCharVarInForLoop" value="true"/>
</module>
<module name="ConstantName"/>
<module name="AbbreviationAsWordInName"><property name="allowedAbbreviationLength" value="1"/></module>
```

`LocalVariableName` with a 3-character minimum would flag `h` and `i` but also lambda parameters in some Checkstyle versions; treat it as advisory first. `MagicNumber` with `ignoreAnnotation=false` would catch the `partitions(3)` case and the `precision = 10` repeat; set it deliberately.
