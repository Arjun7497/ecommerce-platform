# Product-service readability and naming audit (2026-12-10)

## 1. Summary
Scope: all 17 Java files under `services/product-service/src/main` and `src/test`, plus `application.yml`. SQL migrations were not reviewed.
The code is clean overall. Findings are mostly small.

Counts: Naming 3, Consistency 3, Readability 3, Signatures 4 (13 total).

Top 5:
1. N-01 The wire string `"CANCELLED"` is hard-coded in the consumer (`OrderEventConsumer.java:28`).
2. S-01 `@Query` named params have no `@Param` and rely on the `-parameters` compiler flag (`ProductRepository.java:23,28,32`).
3. R-01 `StockService.reserve` records a reservation even when the product does not exist, and this is undocumented.
4. S-02 Paging params: unbounded `size`, free-form `sortBy`, and repeated `"0"`/`"10"` literals.
5. C-01 and C-02 Quantity is `Integer` vs `int`, and `qty` vs `quantity`.

## 2. Findings (ordered by importance)

### N-01 Naming: magic wire string `"CANCELLED"`
- **Location**: `services/product-service/src/main/java/com/ecommerce/product/event/OrderEventConsumer.java:28`
- **Evidence**: `if ("CANCELLED".equals(event.newStatus()))`
- **Importance**: 6/10. It is a cross-service contract value with no named constant.
- **Remediation**:
  ```java
  private static final String CANCELLED_STATUS = "CANCELLED"; // order-service OrderStatus.CANCELLED, sent as String
  ...
  if (CANCELLED_STATUS.equals(event.newStatus())) {
  ```
  Or add `public boolean isCancellation() { return "CANCELLED".equals(newStatus); }` to `OrderStatusChangedEvent`.
- **Risk of change**: none. Do not change the value itself (wire value).

### S-01 Signatures: named JPQL params rely on `-parameters`
- **Location**: `repository/ProductRepository.java:23,28,32` (`searchByKeyword`, `decrementStock`, `incrementStock`)
- **Evidence**: `Page<Product> searchByKeyword(String keyword, Pageable pageable);` with `:keyword` and no `@Param`.
- **Importance**: 6/10. It works only while the compiler keeps parameter names (Spring Boot's parent POM enables `-parameters`). It fails at startup or at runtime if that changes.
- **Remediation**: `searchByKeyword(@Param("keyword") String keyword, Pageable pageable)`, `decrementStock(@Param("id") UUID id, @Param("quantity") int quantity)` (see C-02).
- **Risk of change**: none.
- **Unable to verify**: that `-parameters` is active. `services/product-service/pom.xml` was not read. CLAUDE.md says the parent is `spring-boot-starter-parent`.

### R-01 Readability: undocumented policy when a product is missing
- **Location**: `service/StockService.java:30-40`
- **Evidence**: `if (updated == 0) { log.warn(...) }` is followed by an unconditional `reservationRepository.save(...)`.
- **Importance**: 5/10. A reservation is recorded for a product that was not decremented. This is probably deliberate (it keeps `existsByOrderId` and `release` consistent) but nothing says so.
- **Remediation**: add a why-comment:
  ```java
  // Still record the reservation so the order counts as processed and release() stays idempotent.
  ```
  Optionally extract `private void reserveItem(UUID orderId, OrderCreatedEvent.Item item)`.
- **Risk of change**: none.

### S-02 Signatures: paging parameters
- **Location**: `controller/ProductController.java:34-36, 44-46, 53-55`
- **Evidence**: `@RequestParam(defaultValue = "10") int size, @RequestParam(defaultValue = "createdAt") String sortBy`
- **Importance**: 5/10. Defaults `"0"` and `"10"` are repeated 3 times. `size` has no upper bound. `sortBy` goes straight into `Sort.by`, so an unknown field raises an error. Each method takes 3 params plus paging (`getAll` has 3, within the limit, but the repeated page/size pair suggests a shared type).
- **Remediation**:
  ```java
  private static final String DEFAULT_PAGE = "0";
  private static final String DEFAULT_PAGE_SIZE = "10";
  private static final String DEFAULT_SORT_FIELD = "createdAt";
  @RequestParam(defaultValue = DEFAULT_PAGE_SIZE) @Max(100) int size   // add @Validated on the class
  ```
  Or accept a `Pageable` argument with `@PageableDefault(size = 10)`.
- **Risk of change**: API behaviour changes only if a bound is added.

### C-01 Consistency: `Integer` vs `int` for quantity
- **Location**: `model/Product.java:36`, `dto/ProductResponse.java:17`, `dto/ProductRequest.java:22` use `Integer stockQuantity`. `model/StockReservation.java:31`, `event/OrderCreatedEvent.java:14` use `int quantity`.
- **Evidence**: `private Integer stockQuantity = 0;` vs `private int quantity;`
- **Importance**: 3/10. `Integer` is needed in the request for `@NotNull`. In the entity (`nullable = false`) and response it only adds a null path.
- **Remediation**: use `int stockQuantity` in `Product` and `ProductResponse`. Keep `Integer` in `ProductRequest`.
- **Risk of change**: none for JSON or DB. Builders and tests that pass `Integer` still compile.

### C-02 Consistency: `qty` vs `quantity`, and `id` vs `productId`
- **Location**: `repository/ProductRepository.java:27-32`
- **Evidence**: `int decrementStock(UUID id, int qty);`
- **Importance**: 3/10. The same concept is called `quantity` everywhere else, and `StockService` passes a `productId`.
- **Remediation**:
  ```java
  int decrementStock(@Param("productId") UUID productId, @Param("quantity") int quantity);
  ```
  and use `:productId`/`:quantity` in the JPQL for both stock methods.
- **Risk of change**: none (internal). Mockito calls in `StockServiceTest` are positional and still compile.

### S-03 Signatures: controller/service verb vocabulary
- **Location**: `ProductController.java:33,43,52,59` vs `ProductService.java:36-52`
- **Evidence**: controller `getAll`/`getByCategory`/`getById` map to service `findAll`/`findByCategory`/`findById`.
- **Importance**: 2/10. It is consistent: the controller uses `getX`, the service uses `findX`. Documented in the guide below. No change needed.

### C-03 Consistency: test naming styles
- **Location**: `ProductServiceTest.java:35,50,67,86,100,115` (`shouldCreateProduct`, `shouldThrow_whenNotFound`) vs `StockServiceTest.java` (`reserve_decrementsStock`, `release_isIdempotent`).
- **Importance**: 2/10. Each file is internally consistent. Pick one style when adding tests.
- **Risk of change**: none.

### N-02 Naming: factory/helper names in tests
- **Location**: `StockServiceTest.java:188` `event()`, `ProductServiceTest.java:132-143` (`req`, `int stock`)
- **Evidence**: `private OrderCreatedEvent event()`, `var req = new ProductRequest();`
- **Importance**: 2/10. `event()` is a noun where the rest of the file uses verbs.
- **Remediation**: `buildOrderCreatedEvent()`, `int stockQuantity`, `request`.
- **Risk of change**: none.

### R-02 Readability: duplicated field mapping in `ProductService`
- **Location**: `service/ProductService.java:25-32` (`create`) and `58-63` (`update`)
- **Evidence**: six identical field copies from `request`, plus a third mapping in `toResponse`.
- **Importance**: 2/10. It grows with every new field.
- **Remediation**: `private void applyRequest(Product product, ProductRequest request)` called from `update`, and use `Product.builder()` only for create.
- **Risk of change**: none.

### S-04 Signatures: redundant `save` on managed entities
- **Location**: `ProductService.java:64,72`
- **Importance**: 1/10. `save` inside `@Transactional` on a managed entity is redundant but harmless. `ProductServiceTest.shouldSoftDelete` verifies it, so removing it needs a test change.

### R-03 Readability: banner comment
- **Location**: `ProductServiceTest.java:130` (`// --- Helpers ---` banner)
- **Importance**: 1/10. Cosmetic.

### N-03 Naming: spelling
- **Evidence**: `"CANCELLED"` (`OrderEventConsumer.java:28`), comment "cancel" (`StockService.java:45`). A grep of `cancell?ed` across `services/**/*.java` found only the British form (`CANCELLED`/`cancelled`), with no American `canceled`.
- **Importance**: 1/10. Consistent, so no action.
- **Risk of change**: BREAKING if changed. `CANCELLED` is a persisted enum and Kafka payload value in order-service, consumed here as a String.

### Non-findings and unverified items
- `ProductResponse.active` with Lombok `isActive()` reads as a predicate. Fine.
- `OrderCreatedEvent.Item(UUID productId, int quantity, BigDecimal unitPrice)` matches order-service line 15. For `OrderStatusChangedEvent`, only the declaration was matched. **Unable to verify** full field alignment. Reading `services/order-service/src/main/java/com/ecommerce/order/event/OrderStatusChangedEvent.java` would prove it.
- A grep for `ControllerAdvice` and `ResponseStatus` in `product-service/src` found nothing, so `ProductNotFoundException` probably results in a 500. Outside naming scope. **Unable to verify** at runtime.

## 3. Naming Convention Guide (observed)
| Rule | Dominant practice | Outliers |
|---|---|---|
| Controller methods | `create/update/delete`, `getX`, `search` | none |
| Service methods | `create/update/delete`, `findX`, `search`; stock: `reserve/release` | none |
| Repository | Spring Data derived names; custom queries are verb+Noun (`decrementStock`) | `qty` params |
| Quantity | `quantity`, `stockQuantity` | `qty` in `ProductRepository` |
| Booleans | `active`, `released` (Lombok `isX`) | none |
| Events | records `Order<Thing>Event`, status carried as `String` | none |
| Constants | `UPPER_SNAKE_CASE` `static final`; none exist yet | `"CANCELLED"`, `"0"`, `"10"`, `"createdAt"` inline |
| DTOs | `*Request`/`*Response`, Lombok `@Data` | events are records |
| Spelling | British for `CANCELLED` | none |
| Tests | `<Class>Test`, `@DisplayName` | two method-name styles |

## 4. Suggested enforcement
Checkstyle:
```xml
<module name="ConstantName"/>
<module name="MagicNumber"><property name="ignoreNumbers" value="-1,0,1,2"/></module>
<module name="AvoidStarImport"/>
```
`AvoidStarImport` would flag `ProductController.java:10,13`, `Product.java:3-4`, `StockReservation.java:3-4`, `ProductRequest.java:3`. Checkstyle does not catch N-01 or S-01 (MagicNumber ignores strings), so use code review for those.
For S-01 make the flag explicit in `maven-compiler-plugin`: `<parameters>true</parameters>`.
