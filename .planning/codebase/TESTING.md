# Testing Patterns

**Analysis Date:** 2026-12-10

## 代码现状（读本文前必读）

仓库当前**只有一个测试**，即 Spring Initializr 生成的 context 加载测试：

```java
// src/test/java/com/example/elibrary/ELibraryApplicationTests.java
@SpringBootTest
class ELibraryApplicationTests {

    @Test
    void contextLoads() {
    }

}
```

没有任何领域单测、Controller 测试、端到端测试或测试夹具。`README.md:206-220` 与
`spec/电子图书馆服务-20261210-1955.md` 的「测试决策」章节描述了完整的测试策略，但**尚无一行对应代码**。
本文因此分两部分：已约定的目标策略（可执行规范），以及实现时必须补齐的具体缺口。

## Test Framework

**Runner:**
- JUnit 5（Jupiter），由 `spring-boot-starter-test` 传递引入，版本由父 POM `spring-boot-starter-parent:4.2.0` 统一管理
- `pom.xml` 未覆盖任何测试相关版本，也未配置 `maven-surefire-plugin`
- 配置：无独立测试配置文件（无 `src/test/resources/`），测试直接用 `src/main/resources/application.properties`

**Assertion Library:**
- AssertJ（`assertThat`、`assertThatThrownBy`、`assertThatCode`），随 starter 提供
- MockMvc 的 `MockMvcResultMatchers`（`status()`、`jsonPath()`、`header()`）用于 HTTP 断言

**Mocking:**
- Mockito 随 starter 提供；**本项目的策略是尽量不用**（见「Mocking」）

**Run Commands:**
```bash
./mvnw test                                    # 全部测试（提交前必须全绿，AGENTS.md 交付清单）
./mvnw test -Dtest=LoanServiceTest             # 单个测试类
./mvnw test -Dtest=LoanServiceTest#shouldRejectBorrowWhenLimitReached   # 单个方法
./mvnw -q -DskipTests package                  # 打包，跳过测试
```

**Coverage tooling:** 未配置。`pom.xml` 中没有 JaCoCo 或任何覆盖率插件，因此**当前无法生成覆盖率报告**。
spec 明确「不设覆盖率目标」，见「Coverage」。

## Test File Organization

**Location:**
- 与主代码同包镜像：`src/test/java/com/example/elibrary/<feature>/...`
- 当前仅有 `src/test/java/com/example/elibrary/ELibraryApplicationTests.java`
- 不建 `src/test/resources/`，除非后续需要测试专用 `application.properties`（目前不需要）

**Naming:**
- 被测类型 + `Test`：`BookTest`、`LoanTest`、`LoanServiceTest`、`BookControllerTest`、`LoanControllerTest`
- 端到端测试保留 `ELibraryApplicationTests`（`@SpringBootTest` 全流程）
- 并发测试单独成类：`LoanConcurrencyTest`，便于单独运行与观察
- 方法名 `shouldXxxWhenYyy`（`AGENTS.md`「测试策略」、spec「测试决策」）

**Structure（实现后应形成的布局）:**
```text
src/test/java/com/example/elibrary/
├── ELibraryApplicationTests.java        # @SpringBootTest 端到端：浏览 → 借 → 查在借 → 还 → 再借
├── book/
│   ├── domain/BookTest.java             # 副本选取顺序、无可借拒绝、归还后恢复
│   └── web/BookControllerTest.java      # @WebMvcTest + MockMvc：分页、过滤、详情、400
└── loan/
    ├── domain/LoanTest.java             # 状态迁移、二次归还拒绝
    ├── application/LoanServiceTest.java # 上限、重复书目、归属、并发
    └── web/LoanControllerTest.java      # 201 + Location、409 错误体、缺头 400
```

## Test Structure

**Suite Organization（现有唯一先例）:**
```java
package com.example.elibrary;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ELibraryApplicationTests {

    @Test
    void contextLoads() {
    }

}
```

由此确立并应延续的约定：

- 测试类与测试方法**均为 package-private**（无 `public`）
- 一个测试类一个 `@SpringBootTest`/`@WebMvcTest` 注解，注解在类上
- 类体首尾空行风格与主代码一致
- import 显式、无通配

**Patterns（按 spec 的两个接缝组织，不要自创第三套风格）:**

**接缝 1 —— HTTP（主接缝）**：能力最强、最贴近评审者视角，优先在此断言。

```java
@WebMvcTest(BookController.class)
class BookControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BookService bookService;

    @Test
    void shouldReturnPageMetadataWhenListingBooks() throws Exception {
        // given
        given(bookService.list(any())).willReturn(samplePage());

        // when / then
        mockMvc.perform(get("/api/v1/books").param("page", "0").param("size", "5"))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$.content").isArray())
               .andExpect(jsonPath("$.totalElements").value(9));
    }
}
```

> Spring Boot 4.2 使用 `@MockitoBean`（`org.springframework.test.context.bean.override.mockito.MockitoBean`）
> 替换旧的 `@MockBean`。`@MockBean` 已废弃，不要在新测试中使用。

**接缝 2 —— 聚合 API（纯 JUnit，无 Spring 上下文）**：只用于通过 HTTP 驱动很啰嗦的规则。

```java
class BookTest {

    @Test
    void shouldLendLowestAvailableCopyWhenMultipleCopiesAvailable() {
        Book book = BookFixtures.bookWithCopies(3);

        BookCopy lent = book.lendCopy();

        assertThat(lent.copyNo()).isEqualTo(1);
        assertThat(book.availableCopies()).isEqualTo(2);
    }

    @Test
    void shouldRejectLendWhenAllCopiesOnLoan() {
        Book book = BookFixtures.bookWithCopies(1);
        book.lendCopy();

        assertThatThrownBy(book::lendCopy)
                .isInstanceOf(BookNotAvailableException.class);
    }
}
```

**Setup / Teardown:**
- 不用 `@BeforeEach` 做重量级装配；每个测试自建数据（`BookFixtures...`），测试间零共享状态
- 需要 Spring 上下文时优先复用缓存（`@WebMvcTest` 已隔离，`@SpringBootTest` 只写一个类）
- 无 `@AfterEach` 清理逻辑：内存仓储在测试内新建，天然隔离

**Assertion Pattern:**
- 只断言外部可观察行为：HTTP 状态码/响应体/响应头，或聚合方法的返回值
- **禁止**读私有字段（不要用 `ReflectionTestUtils`）
- **禁止** `verify(mock, times(1))` 式交互断言（spec「测试决策」明示）
- 断言顺序：状态码 → 关键字段 → 副作用

## Mocking

**Framework:** Mockito（经 `spring-boot-starter-test`），仅在 `@WebMvcTest` 切片中用于替换应用服务。

**Patterns:**
```java
@MockitoBean
private LoanService loanService;

@Test
void shouldReturnConflictWithCodeWhenBookNotAvailable() throws Exception {
    given(loanService.borrow(eq(bookId), eq("member-alice")))
            .willThrow(new BookNotAvailableException());

    mockMvc.perform(post("/api/v1/books/{bookId}/loans", bookId)
                    .header("X-Member-Id", "member-alice"))
           .andExpect(status().isConflict())
           .andExpect(jsonPath("$.code").value("BOOK_NOT_AVAILABLE"))
           .andExpect(jsonPath("$.timestamp").exists());
}
```

**What to Mock:**
- `@WebMvcTest` 中：被切片排除的 `@Service` 依赖（`BookService`、`LoanService`），因为该切片只加载 web 层
- 外部不可控因素（当前不存在：无数据库、无 HTTP 客户端、无消息队列）

**What NOT to Mock:**
- **仓储**：用真实的 `InMemoryBookRepository` / `InMemoryLoanRepository`，比 mock 更接近生产行为，且能暴露真实的状态变更 bug
- **聚合**（`Book`、`Loan`）：它们是纯内存对象，直接 new
- **`Clock`**：注入 `Clock.fixed(Instant.parse("2026-12-10T00:00:00Z"), ZoneOffset.UTC)`，不要 mock 时间
- **`LoanService` 的内部协作者**：服务测试用内存仓储全真实装配，不 mock `BookRepository`

## Fixtures and Factories

**Test Data:**
- 目前**没有任何夹具**，实现时必须新建。推荐放在 `src/test/java/com/example/elibrary/support/`（或各功能包下的 `Fixtures` 类）
- 用静态工厂方法，不用 builder 模式（作业规模不需要）

```java
// 建议形态：src/test/java/com/example/elibrary/book/BookFixtures.java
final class BookFixtures {

    private BookFixtures() {
    }

    static Book bookWithCopies(int copyCount) {
        return Book.create("Clean Code", "Robert C. Martin", "9780132350884",
                           "Software", 2008, "A handbook of agile software craftsmanship", copyCount);
    }

    static Book singleCopyBook() {
        return bookWithCopies(1);
    }
}
```

**Location:**
- `src/test/java/com/example/elibrary/**/Fixtures.java`（与被测包同层）
- 不建 `src/test/resources/*.json`：种子数据与测试数据都用 Java 代码构造，避免两处真相

**固定时间常量：** 在夹具里定义 `static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");`，所有涉及 `dueAt` 的断言引用它，避免测试随真实时间漂移。

## Coverage

**Requirements:** 无。spec 明示「不设覆盖率目标，不为 getter、record 或框架装配写测试」。不要为达标而补无意义测试。

**View Coverage:**
```bash
# 当前不可用：pom.xml 未配置 JaCoCo
# 如需临时查看，可加 -Djacoco 或用 IDE 内置覆盖率，但不要提交插件配置
./mvnw test
```

**质量门禁的实际替代：** `./mvnw test` 全绿 + README 里的 curl 流程能走通（`AGENTS.md` 交付检查清单）。

## Test Types

**Unit Tests（纯 JUnit，无 Spring 上下文）:**
- `Book` 聚合：副本选取顺序（`copyNo` 最小）、无可借时抛 `BookNotAvailableException`、归还后恢复可借、拒绝归还已可借副本
- `Loan` 聚合：`ACTIVE → RETURNED` 迁移、二次归还抛 `LoanAlreadyReturnedException`、`dueAt = borrowedAt + 14d`
- `LoanService`（内存仓储）：在借上限 5、同书目重复借阅、书目不存在、归还非本人借阅、重复归还
- 断言工具：AssertJ

**Integration Tests（Spring 切片）:**
- `@WebMvcTest` + `MockMvc`，每个 Controller 一个类：201 + `Location` 头、409 错误体结构（`code`/`timestamp`）、缺 `X-Member-Id` 返回 400、分页越界（`size=101`、`page=-1`）返回 400 `VALIDATION_FAILED`
- 需要 `spring-boot-starter-validation` 才能真正覆盖校验分支——该依赖当前**不在** `pom.xml`，见 CONVENTIONS.md「Deviation Watchlist」第 2 条

**E2E Tests:**
- 一个 `@SpringBootTest` 全流程：浏览 → 借 → 查在借 → 还 → 再借
- **必须**用 `webEnvironment = RANDOM_PORT` + `TestRestTemplate`，才是 spec 要求的「全程走 HTTP」；现有 `ELibraryApplicationTests` 用的是默认 `MOCK` 环境，不满足该要求：

```java
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ELibraryApplicationTests {

    @Autowired
    private TestRestTemplate rest;

    @Test
    void shouldBorrowReturnAndBorrowAgainWhenEndToEndFlowRuns() {
        // GET /api/v1/books → POST .../loans → GET /api/v1/loans → POST .../return → POST .../loans
    }
}
```

**Concurrency Tests（不可省）:**
- 10 个线程同时借最后一本副本，断言**恰好 1 个成功**、其余 9 个为 `BOOK_NOT_AVAILABLE`
- 这是 ADR-0002 全局锁确实起作用的唯一证据
- 必须用 `ExecutorService` + `CountDownLatch` 让线程同时起跑，否则测试可能因串行执行而假绿：

```java
@Test
void shouldAllowExactlyOneBorrowWhenTenThreadsRaceForLastCopy() throws Exception {
    Book book = BookFixtures.singleCopyBook();
    // ... 存入内存仓储
    int threads = 10;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CountDownLatch start = new CountDownLatch(1);
    CountDownLatch done = new CountDownLatch(threads);
    AtomicInteger successes = new AtomicInteger();

    for (int i = 0; i < threads; i++) {
        pool.submit(() -> {
            start.await();
            try {
                loanService.borrow(book.id(), "member-" + Thread.currentThread().threadId());
                successes.incrementAndGet();
            } catch (BookNotAvailableException expected) {
                // 预期冲突
            } finally {
                done.countDown();
            }
            return null;
        });
    }

    start.countDown();
    assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
    assertThat(successes.get()).isEqualTo(1);
}
```

## Common Patterns

**Async / Concurrency Testing:** 见上节。要点：`CountDownLatch` 同步起跑、`AtomicInteger` 计数、`await` 带超时（避免 CI 挂死）、线程池必须 `shutdown()`。

**Error Testing（HTTP 层）:**
```java
mockMvc.perform(post("/api/v1/books/{bookId}/loans", bookId))   // 故意不带 X-Member-Id
       .andExpect(status().isBadRequest())
       .andExpect(jsonPath("$.code").value("INVALID_MEMBER_ID"))
       .andExpect(jsonPath("$.instance").value("/api/v1/books/" + bookId + "/loans"));
```

**Error Testing（领域层）:**
```java
assertThatThrownBy(() -> loan.returnCopy(NOW))
        .isInstanceOf(LoanAlreadyReturnedException.class);
```

**Time Testing:** 构造服务时传入 `Clock.fixed(...)`，断言 `dueAt` 恰好为 `borrowedAt + Duration.ofDays(14)`；不要用 `Thread.sleep` 或真实时钟。

**JSON 断言用 `jsonPath`，不要反序列化成 Map 再断言**——前者失败信息更可读，且能直接断言嵌套路径（`$.content[0].availableCopies`）。

## Test Coverage Gaps

实现阶段需逐条补齐（当前全部缺失）：

| # | 缺失内容 | 应放在 | 风险 | 优先级 |
|---|---|---|---|---|
| 1 | 领域单测（`Book`、`Loan`） | `src/test/java/com/example/elibrary/book/domain/BookTest.java`、`.../loan/domain/LoanTest.java` | 借阅不变式无回归保护，最容易在重构中悄悄破坏 | High |
| 2 | `LoanService` 应用服务测试（上限、重复书目、归属、重复归还） | `src/test/java/com/example/elibrary/loan/application/LoanServiceTest.java` | 业务规则散落无人验证；README 承诺的 409 场景无证据 | High |
| 3 | Controller 切片测试（201 + `Location`、错误体结构、缺头 400、分页越界 400） | `src/test/java/com/example/elibrary/book/web/BookControllerTest.java`、`.../loan/web/LoanControllerTest.java` | API 契约（状态码、`code` 字段）无测试，评审者最直接的观察面失守 | High |
| 4 | 端到端流程（浏览 → 借 → 查 → 还 → 再借），且用 `RANDOM_PORT` 走真实 HTTP | `src/test/java/com/example/elibrary/ELibraryApplicationTests.java`（改造现有类） | 现有 `contextLoads` 只证明上下文能起，不证明任何功能 | High |
| 5 | 并发借最后一本副本（恰好 1 成功） | `src/test/java/com/example/elibrary/loan/LoanConcurrencyTest.java` | 全局锁失效无法被发现，可能超借 | High |
| 6 | 测试夹具（`BookFixtures`、`LoanFixtures`、固定 `Clock`） | `src/test/java/com/example/elibrary/**/Fixtures.java` | 每个测试手写构造，重复且易漂移 | Medium |
| 7 | 种子数据测试（8–10 本书、至少一本期刊分类、无预置借阅） | `src/test/java/com/example/elibrary/book/infrastructure/SeedDataTest.java` 或并入 E2E | README 承诺「第一个请求就有数据」无验证 | Medium |
| 8 | 测试方法命名未遵循 `shouldXxxWhenYyy` | `ELibraryApplicationTests.contextLoads` | 与 spec 冲突，示范作用错误 | Low |
| 9 | 无 `@WebMvcTest` 所需的 `@MockitoBean` 使用先例 | — | 实现者可能误用已废弃的 `@MockBean`（Boot 4 中不可用/废弃） | Low |

---

*Testing analysis: 2026-12-10*
