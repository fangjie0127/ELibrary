# Testing Patterns

**Analysis Date:** 2026-12-10
**Corrected:** 2026-12-11（原文描述的是"只有一个 contextLoads"时的计划；本文改为实际测试结构）

## 代码现状

19 个测试类、119 个用例（116 个 `@Test` + 3 条 ArchUnit 规则），`./mvnw test` 全绿，0 失败 0 跳过。
测试全部通过真实对象装配：**没有 Mockito、没有 `@MockitoBean`、没有 `@WebMvcTest` 切片**。

## Test Framework

**Runner:**
- JUnit Jupiter（经 `spring-boot-starter-test`，版本由 Boot BOM 管理）
- `pom.xml` 未覆盖测试版本，未单独配置 surefire

**Assertion:**
- AssertJ（`assertThat`、`assertThatThrownBy`）
- MockMvc 的 `MockMvcResultMatchers`（`status()`、`jsonPath()`、`header()`）
- `com.jayway.jsonpath.JsonPath` 读取响应里的 `loanId` 等动态值

**Mocking:** 不使用。需要协作者时用真实内存仓储或真实服务。

**Run Commands:**
```bash
./mvnw test                                    # 全部测试（提交前必须全绿）
./mvnw test -Dtest=LoanServiceTest             # 单个测试类
./mvnw test -Dtest=LoanServiceTest#shouldRejectSixthLoanWhenLimitReached
./mvnw -q -DskipTests package                  # 打包，跳过测试
```

**Coverage:** 未配置 JaCoCo，也不设覆盖率目标（spec 明确不设）。

## Test Configuration

- `src/test/resources/application.properties` 只有两行：`spring.application.name=ELibrary` 与
  `spring.profiles.active=test`。因此**每个测试都跑在 `test` profile 下，测试类不需要 `@ActiveProfiles`**
- 该文件会覆盖 `src/main/resources/application.properties`（同名资源，test-classes 优先），
  所以测试环境没有 `server.port`，也不需要
- `src/test/resources/application-test.properties` 提供 `library.*` 取值（上限 5、借期 P14D、
  页大小 20/100）
- `BookSeeder` 是 `@Profile("!test")`，测试里书目库初始为空；`BookSeederProfileTest` 断言了这一点

## Test File Organization

```text
src/test/java/com/example/elibrary/
├── ELibraryApplicationTests.java        # 上下文加载 + 配置绑定（2 个用例）
├── LibraryFlowIntegrationTest.java      # 端到端：浏览 → 借 → 查在借 → 还 → 再借
├── ArchitectureTest.java                # 3 条 ArchUnit 规则
├── book/
│   ├── domain/BookTest.java             # 10 个用例
│   ├── application/BookQueryServiceTest.java
│   ├── infrastructure/InMemoryBookRepositoryTest.java
│   ├── infrastructure/BookSeederTest.java
│   ├── infrastructure/BookSeederProfileTest.java
│   └── web/BookControllerTest.java
├── loan/
│   ├── domain/LoanTest.java
│   ├── application/LoanServiceTest.java
│   ├── application/BorrowRuleTest.java
│   ├── application/BorrowRuleOrderTest.java
│   ├── application/BorrowConcurrencyTest.java
│   ├── infrastructure/InMemoryLoanRepositoryTest.java
│   └── web/LoanControllerTest.java
└── common/
    ├── CommonConfigTest.java
    ├── web/GlobalExceptionHandlerTest.java
    └── web/PageResponseTest.java
```

命名：被测类型 + `Test`；跨层流程用场景名（`LibraryFlowIntegrationTest`）；并发与结构测试单独成类。
方法名统一 `shouldXxxWhenYyy`。

## Test Structure

**通用约定：**
- 测试类与测试方法均为 package-private
- 测试名 `shouldXxxWhenYyy`；只断言外部可观察行为（HTTP 状态码/响应体、聚合返回值）
- 不读私有字段、不验证方法调用次数；唯一例外是 ArchUnit（断言依赖方向）
- 需要时间时注入 `Clock.fixed(Instant.parse("2026-01-01T09:00:00Z"), ZoneOffset.UTC)`，
  不用真实时钟、不 `Thread.sleep`

**四类接缝：**

1. **领域（纯 JUnit）** — `BookTest`、`LoanTest`、`BorrowRuleTest`、`BorrowRuleOrderTest`：
   副本选取顺序、无可借拒绝、归还后恢复、二次归还、`dueAt` 推导、规则顺序。
2. **应用服务（真实内存仓储）** — `LoanServiceTest`、`BookQueryServiceTest`：经仓储回读断言，
   不依赖对象身份；覆盖上限、重复书目、不存在、非本人归还、分页越界。
3. **HTTP（MockMvc standalone）** — `BookControllerTest`、`LoanControllerTest`、
   `GlobalExceptionHandlerTest`：`MockMvcBuilders.standaloneSetup(new BookController(new BookQueryService(
   repository, properties)))`，接**真实** service 与内存仓储，断言状态码、`Location`、`ProblemDetail` 字段。
4. **端到端（`@SpringBootTest`）** — `LibraryFlowIntegrationTest`：
   `MockMvcBuilders.webAppContextSetup(context)`（不用 `@AutoConfigureMockMvc`，该注解已移出核心测试包），
   测试内用随机 title 自建书目，避免依赖种子或其他测试留下的数据。

**并发：** `BorrowConcurrencyTest` 用 `ExecutorService` + 两个 `CountDownLatch` 让 10 个线程同时起跑，
断言恰好 1 个成功、其余 `BOOK_NOT_AVAILABLE`，最终可借数为 0。

**结构：** `ArchitectureTest` 三条规则——`domain` 不依赖 Spring/web、`common.error` 不依赖
`common.web`、Controller 不直接依赖 Repository。

**种子：** `BookSeederTest`（纯 JUnit，包级 `seed()`）与 `BookSeederProfileTest`
（`@SpringBootTest`，断言 test profile 下没有 `BookSeeder` bean、仓储为空）。

## Fixtures

- 没有独立的 `Fixtures` 类；测试在方法内用构造器或 `new Book(...)` 直接造数据
- `LoanServiceTest` 等用私有 helper 构造仓储与服务；固定时钟是类级 `static final Clock`
- 共享 Spring 上下文的内存仓储会跨测试类保留数据：**需要写数据的 `@SpringBootTest` 必须造唯一数据**
  （`LibraryFlowIntegrationTest` 用 `"Integration Flow " + UUID.randomUUID()`）
- 不建 `src/test/resources/*.json`：测试数据用 Java 代码构造

## Coverage

无覆盖率门槛。质量门禁是 `./mvnw test` 全绿 + README 的 curl 走查能跑通。

## Test Types

**Unit:** 聚合不变式、规则、仓储的存取副本语义、`PageResponse` 计算、配置绑定。

**Integration:** Controller 的 HTTP 契约（201/200/400/403/404/409、`Location`、`code`/`timestamp`/
`instance`）；异常处理器的类型转换与兜底路径。

**E2E:** 一条完整流程（`LibraryFlowIntegrationTest`），走真实 Spring 上下文与 MockMvc。

**Concurrency:** 10 线程抢最后一本副本（ADR-0002 的唯一证据）。

**Architecture:** ArchUnit 三条规则。

## Common Patterns

**错误断言（HTTP）:**
```java
mockMvc.perform(post("/api/v1/books/{bookId}/loans", bookId))   // 故意不带 X-Member-Id
       .andExpect(status().isBadRequest())
       .andExpect(jsonPath("$.code").value("INVALID_MEMBER_ID"))
       .andExpect(jsonPath("$.instance").value("/api/v1/books/" + bookId + "/loans"));
```

**错误断言（领域）:**
```java
assertThatThrownBy(() -> loan.returnCopy(NOW))
        .isInstanceOf(LibraryException.class)
        .extracting(e -> ((LibraryException) e).code())
        .isEqualTo(ErrorCode.LOAN_ALREADY_RETURNED);
```

**时间断言:** 注入 `Clock.fixed(...)`，断言 `dueAt` 恰好等于 `borrowedAt + Duration.ofDays(14)`。

**JSON 断言用 `jsonPath`**，不要反序列化成 Map 再断言。

## Test Coverage Gaps（仍存在）

| # | 缺口 | 风险 | 优先级 |
|---|---|---|---|
| 1 | 读写并发：借/还的同时 `GET /books`，断言 `availableCopies ∈ [0, totalCopies]` 且不抛异常 | ADR-0002 只覆盖写-写；仓储交副本已大幅降低风险，但没有测试证明 | Medium |
| 2 | 框架级错误路径（未知路径 404、错误方法 405）的响应体是否也是 `ProblemDetail` | `GlobalExceptionHandler` 只显式处理类型转换与兜底；框架异常可能走默认 error body | Low |
| 3 | 覆盖率报告 | 有意不做（spec 不设目标） | — |

---

*Testing analysis: 2026-12-10 · corrected: 2026-12-11*
