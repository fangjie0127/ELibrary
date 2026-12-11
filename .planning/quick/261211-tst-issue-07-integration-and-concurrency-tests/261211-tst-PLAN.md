---
phase: 261211-tst-issue-07-integration-and-concurrency-tests
plan: 01
type: execute
wave: 1
depends_on: []
files_modified:
  - pom.xml
  - src/test/resources/application-test.properties
  - src/test/java/com/example/elibrary/LibraryFlowIntegrationTest.java
  - src/test/java/com/example/elibrary/loan/application/BorrowConcurrencyTest.java
  - src/test/java/com/example/elibrary/loan/application/BorrowRuleOrderTest.java
  - src/test/java/com/example/elibrary/ArchitectureTest.java
  - issues/07-integration-and-concurrency-tests.md
autonomous: true
requirements: [REQ-browse-books, REQ-book-detail, REQ-borrow-book, REQ-return-loan, REQ-my-loans]
estimate:
  tokens: 36000
  raw_tokens: 18000
  tasks: 2
  confidence: medium
---

<objective>
落地 issue 07：端到端流程、并发超借、规则顺序、包依赖方向四类测试。

Purpose: 前 06 个任务各自证明了局部正确；这一个证明它们**组合起来**仍然正确，并且把两个只有运行时才能
暴露的承诺钉死 —— 全局锁确实防住超借（ADR-0002），规则列表顺序确实是契约（ADR-0004）。ArchUnit 是
唯一不测外部行为的测试，理由是没有别的手段能强制包边界。

Output:
- `LibraryFlowIntegrationTest`：浏览 → 借 → 在借 → 还 → 再借，全程 HTTP
- `BorrowConcurrencyTest`：10 线程抢最后一本，恰好 1 成功
- `BorrowRuleOrderTest`：同时触发上限与重复时返回靠前规则的错误码
- `ArchitectureTest`：domain 不依赖 Spring/web、`common.error` 不依赖 `common.web`、Controller 不碰 Repository
- `pom.xml` 加 `archunit-junit5`；`src/test/resources/application-test.properties` 固定借阅策略
</objective>

<context>
# 已存在（不要重写、不要改签名）
- 五个功能已全部实现：`GET /api/v1/books`、`GET /api/v1/books/{id}`、`POST /api/v1/books/{id}/loans`、
  `POST /api/v1/loans/{id}/return`、`GET /api/v1/loans`。
- `LoanService`：`borrow(UUID, String)`、`returnLoan(UUID, String)`、`findActiveLoans(String)`，
  内部单把 `ReentrantLock`；`LoanLimitRule` 在 `DuplicateBookRule` 之前（ADR-0004）。
- `InMemoryBookRepository` / `InMemoryLoanRepository`：`@Component`，进程内单例。
- `BookSeeder`：`@Profile("!test")`，测试里不播种。
- `src/test/resources/application.properties`：已设 `spring.profiles.active=test`。
- `GlobalExceptionHandler`：所有失败走 `ProblemDetail`，含 `code`。

# 技术栈事实（已核对）
- Spring Boot 4.2.0。`@AutoConfigureMockMvc` 在 Boot 4 里搬到了 `spring-boot-webmvc-test`，**不在**
  `spring-boot-starter-test` 的传递依赖里。因此本任务**不新增**那个依赖，改用
  `MockMvcBuilders.webAppContextSetup(webApplicationContext).build()` —— 只需 `spring-test`，已在类路径上。
- `@SpringBootTest`：`org.springframework.boot.test.context.SpringBootTest`。
- ArchUnit `1.4.1` 已确认可从 Maven Central 解析。

# 有意不做
- 不加性能测试、不测启动时间。
- 不做分布式/多进程并发（内存实现 + 单 JVM 是既定范围）。
- 不把并发测试改成 `@SpringBootTest`：它测的是 `LoanService` 的锁，直接构造服务更快也更稳定。
- 不改任何生产代码（除非 ArchUnit 立刻发现真实违规——那时先报告，不擅自重构）。

# 术语（GLOSSARY.md）
book / copy / loan / member / availability。
</context>

<tasks>

<task type="tracer">
  <name>Task 1: 端到端流程 + 并发 + 规则顺序</name>
  <files>
    src/test/java/com/example/elibrary/LibraryFlowIntegrationTest.java,
    src/test/java/com/example/elibrary/loan/application/BorrowConcurrencyTest.java,
    src/test/java/com/example/elibrary/loan/application/BorrowRuleOrderTest.java,
    src/test/resources/application-test.properties
  </files>
  <behavior>
    - 一次完整流程：书目可搜到 → 借出 201 → 在借列表可见 → 归还 200 → 列表清空 → 可再借 201 → 详情 `availableCopies=0`。
    - 10 个不同会员同时抢 1 本单副本：恰好 1 个 201/成功，其余 `BOOK_NOT_AVAILABLE`，`availableCopies=0`。
    - 同时满足"已达上限"和"重复借同一书目"时，返回 `LOAN_LIMIT_REACHED`（靠前规则）。
  </behavior>
  <action>
    一、新建 `src/test/resources/application-test.properties`，内容为固定策略（默认值相同，但显式写死让
    断言不依赖默认值漂移）：
    `library.loan.max-active=5` 与 `library.loan.period=P14D`，顶部加一行注释说明 seeder 由
    `@Profile("!test")` 关闭、不靠属性。**不要**在这里写 `spring.profiles.active`（那已在
    `src/test/resources/application.properties` 里）。

    二、新建 `src/test/java/com/example/elibrary/LibraryFlowIntegrationTest.java`：
    `@SpringBootTest` + `@ActiveProfiles("test")`，注入 `WebApplicationContext` 与 `BookRepository`
    （构造器注入，`final` 字段），`@BeforeEach` 里
    `mockMvc = MockMvcBuilders.webAppContextSetup(context).build()`。
    每个测试自建数据：`new Book(UUID.randomUUID(), "Integration Flow " + UUID.randomUUID(), "Test Author",
    "9780000000001", "Software", 2024, "Flow test book.", 1)` 存进仓储 —— **不要**依赖种子内容。
    单个测试 `shouldCompleteBrowseBorrowReturnBorrowFlowWhenDrivingTheApi`，按顺序断言：
    1. `GET /api/v1/books?q=<title>` → 200，`totalElements=1`，`availableCopies=1`
    2. `POST /api/v1/books/{id}/loans` + `X-Member-Id: flow-member` → 201，`Location` 存在，`copyNo=1`
    3. `GET /api/v1/loans` + 同头 → 200，`length=1`，`[0].title` 等于书名，`[0].dueAt` 存在
    4. `POST /api/v1/loans/{loanId}/return` + 同头 → 200，`status=RETURNED`
    5. `GET /api/v1/loans` → 200，`length=0`
    6. 再 `POST /api/v1/books/{id}/loans` → 201
    7. `GET /api/v1/books/{id}` → 200，`availableCopies=0`，`copies[0].status=ON_LOAN`
    `loanId` 从第 2 步响应用 `com.jayway.jsonpath.JsonPath` 取（已在测试类路径上）。

    三、新建 `src/test/java/com/example/elibrary/loan/application/BorrowConcurrencyTest.java`，包私有 class，
    纯 JUnit 5 + AssertJ + 真实内存仓储 + `new LoanService(...)`（固定 `Clock`、上限 5、借期 14 天）。
    测试 `shouldLendExactlyOnceWhenTenMembersRaceForTheLastCopy`：
    - 1 本 `totalCopies=1` 的书；
    - `int racers = 10;`，`ExecutorService pool = Executors.newFixedThreadPool(racers);`
      `CountDownLatch ready = new CountDownLatch(racers);` `CountDownLatch start = new CountDownLatch(1);`
    - 每个任务：`ready.countDown(); start.await();` 然后 `service.borrow(book.id(), "member-" + i)`，
      成功返回 `null`、捕获 `LibraryException` 返回 `ex.code()`；
    - 主线程 `ready.await(); start.countDown();`，再 `future.get(10, TimeUnit.SECONDS)` 收集；
    - 断言：成功数为 1、失败数为 9 且全部是 `BOOK_NOT_AVAILABLE`、`book.availableCopies()` 为 0、
      `loans.findActiveByMemberId(...)` 合计为 1（用 `IntStream` 或把成功者的 memberId 记下来再查）。
    - `finally { pool.shutdownNow(); }`；断言超时上限 10 秒，避免挂死 CI。

    四、新建 `src/test/java/com/example/elibrary/loan/application/BorrowRuleOrderTest.java`，包私有 class，
    纯 JUnit。测试 `shouldReportLimitBeforeDuplicateWhenBothRulesWouldReject`：会员 `"member-1"` 先借
    5 本不同书目（其中第一本记为 `book`），第 6 次借 `book` —— 此时既达上限又重复，断言抛
    `LOAN_LIMIT_REACHED`（不是 `DUPLICATE_ACTIVE_LOAN`），并在注释里指向 ADR-0004 说明顺序即契约。
  </action>
  <verify>
    <automated>./mvnw -q -Dtest='LibraryFlowIntegrationTest,BorrowConcurrencyTest,BorrowRuleOrderTest' test</automated>
  </verify>
  <done>
    三个测试类全绿；并发测试连续跑 5 次稳定通过；端到端测试自建数据、不依赖种子。
  </done>
</task>

<task type="auto">
  <name>Task 2: ArchUnit 结构测试</name>
  <files>
    pom.xml,
    src/test/java/com/example/elibrary/ArchitectureTest.java,
    issues/07-integration-and-concurrency-tests.md
  </files>
  <behavior>
    - `..domain..` 不依赖 `org.springframework..`，也不依赖 `..web..`。
    - `..common.error..` 不依赖 `..common.web..`。
    - 名字以 `Controller` 结尾的类不依赖名字以 `Repository` 结尾的类。
  </behavior>
  <action>
    一、`pom.xml`：在 `<properties>` 加 `<archunit.version>1.4.1</archunit.version>`；在 `<dependencies>`
    末尾加
    `<dependency><groupId>com.tngtech.archunit</groupId><artifactId>archunit-junit5</artifactId>
    <version>${archunit.version}</version><scope>test</scope></dependency>`。
    不改动其他依赖。

    二、新建 `src/test/java/com/example/elibrary/ArchitectureTest.java`，包 `com.example.elibrary`：
    `@AnalyzeClasses(packages = "com.example.elibrary")`（`com.tngtech.archunit.junit.AnalyzeClasses`），
    三个 `@ArchTest static final ArchRule` 字段（`com.tngtech.archunit.junit.ArchTest`、
    `com.tngtech.archunit.lang.ArchRule`，用 `com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses()`）：
    - `domainShouldNotDependOnSpringOrWeb`：
      `noClasses().that().resideInAPackage("..domain..").should().dependOnClassesThat()
      .resideInAnyPackage("org.springframework..", "..web..")`，`.because(...)` 说明领域模型必须能在
      无框架环境下编译与测试。
    - `commonErrorShouldNotDependOnWeb`：
      `noClasses().that().resideInAPackage("..common.error..").should().dependOnClassesThat()
      .resideInAPackage("..common.web..")`，`.because("HTTP concerns must not leak into the error model")`。
    - `controllersShouldNotDependOnRepositories`：
      `noClasses().that().haveSimpleNameEndingWith("Controller").should().dependOnClassesThat()
      .haveSimpleNameEndingWith("Repository")`，`.because("controllers talk to application services only")`。
    每个字段加 `allowEmptyShould(true)` 仅当 ArchUnit 报告"no classes matched"时再加；先不加。

    三、验证规则真的会失败：临时把 `BookController` 的构造器改成一个注入 `BookRepository` 的版本，跑
    `./mvnw -q -Dtest=ArchitectureTest test` 确认失败，然后**立即还原**（用 `git diff` 确认生产代码无残留）。
    这一步只为了证明测试不是空转，不留在提交里。

    四、把 `issues/07-integration-and-concurrency-tests.md` 的 `Status:` 改为 `done` 并勾选四条验收标准。
  </action>
  <verify>
    <automated>./mvnw -q -Dtest=ArchitectureTest test</automated>
  </verify>
  <done>
    `ArchitectureTest` 全绿；反向验证（Controller 注入 Repository）确实让测试失败后已还原；
    `pom.xml` 只新增 `archunit-junit5` 一个测试依赖。
  </done>
</task>

</tasks>

<threat_model>
## Trust Boundaries

| Boundary | Description |
|----------|-------------|
| 测试 → 生产代码 | 测试只通过 HTTP 或已存在的服务接口驱动，不新增写接口 |
| 并发测试 → 全局锁 | 这是锁存在意义的唯一证据；弱化它就等于放弃 ADR-0002 的可验证性 |

## STRIDE Threat Register

| Threat ID | Category | Component | Severity | Disposition | Mitigation Plan |
|-----------|----------|-----------|----------|-------------|-----------------|
| T-tst-01 | Tampering | 并发测试偶发通过（假阳性） | high | mitigate | 10 线程 + `CountDownLatch` 同时起跑，断言"恰好 1 成功"而非"至少 1 成功"；连续跑 5 次 |
| T-tst-02 | Repudiation | 端到端测试依赖种子内容 | medium | mitigate | 测试内自建带随机后缀的书目，只按自己的数据断言 |
| T-tst-03 | Tampering | 结构规则空转（匹配不到类） | medium | mitigate | 反向验证：故意让 Controller 依赖 Repository，确认测试失败后还原 |
| T-tst-SC | Tampering | 依赖安装 | high | mitigate | 只新增 `archunit-junit5:1.4.1`（已确认可解析），不加其他依赖 |
</threat_model>

<verification>
1. `./mvnw -q -Dtest='LibraryFlowIntegrationTest,BorrowConcurrencyTest,BorrowRuleOrderTest' test`
2. `./mvnw -q -Dtest=ArchitectureTest test`
3. `for i in 1 2 3 4 5; do ./mvnw -q -Dtest=BorrowConcurrencyTest test || exit 1; done` —— 连续 5 次
4. `./mvnw test` —— 全绿
5. `git diff --stat src/main` —— 生产代码零改动
6. `git status --short` —— 改动只落在 `files_modified`
</verification>

<success_criteria>
- 五个必需功能在一次 HTTP 流程里串通
- 并发抢最后一本恰好 1 成功，连续 5 次稳定
- 规则顺序作为契约被测试固定（上限优先于重复）
- ArchUnit 三条规则可执行且经反向验证确实会失败
- `./mvnw test` 全绿，生产代码零改动
</success_criteria>

<output>
在 `.planning/quick/261211-tst-issue-07-integration-and-concurrency-tests/` 下写 `261211-tst-SUMMARY.md`，
并把 `issues/07-integration-and-concurrency-tests.md` 的 `Status:` 改为 `done`、勾选验收标准。
**不执行任何 git commit / push**（AGENTS.md 禁止 AI 自动提交）。
</output>
