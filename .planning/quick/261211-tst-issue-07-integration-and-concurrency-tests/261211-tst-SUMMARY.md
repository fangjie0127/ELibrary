---
phase: 261211-tst-issue-07-integration-and-concurrency-tests
plan: 01
subsystem: testing
tags: [integration, concurrency, archunit, end-to-end]
status: complete
dependency_graph:
  requires:
    - all five endpoints (issues 04-06)
    - LoanService + single ReentrantLock (issue 05)
    - BorrowRule order (ADR-0004)
  provides:
    - end-to-end proof that the five features compose
    - proof that the global lock prevents over-lending
    - enforced package boundaries
  affects:
    - issue 08 (README can now cite a real end-to-end verification)
tech_stack:
  added:
    - com.tngtech.archunit:archunit-junit5:1.4.1 (test scope)
  patterns:
    - MockMvc from webAppContextSetup instead of @AutoConfigureMockMvc (Boot 4 moved it to a separate artifact)
    - CountDownLatch start gate for a real race
key_files:
  created:
    - src/test/java/com/example/elibrary/LibraryFlowIntegrationTest.java
    - src/test/java/com/example/elibrary/loan/application/BorrowConcurrencyTest.java
    - src/test/java/com/example/elibrary/loan/application/BorrowRuleOrderTest.java
    - src/test/java/com/example/elibrary/ArchitectureTest.java
    - src/test/resources/application-test.properties
  modified:
    - pom.xml
    - issues/07-integration-and-concurrency-tests.md
decisions:
  - D-tst-1: MockMvc built via MockMvcBuilders.webAppContextSetup, because @AutoConfigureMockMvc lives in spring-boot-webmvc-test which is not on the starter-test classpath in Boot 4
  - D-tst-2: the flow test creates its own book with a random title instead of relying on seeded data
  - D-tst-3: the concurrency test is a plain JUnit test over the real service, not @SpringBootTest — the lock is what is under test
  - D-tst-4: rule order is pinned by asserting LOAN_LIMIT_REACHED when both rules would reject
  - D-tst-5: ArchitectureTest was reverse-verified by temporarily adding a BookRepository field to BookController; the rule fired, the field was removed
metrics:
  duration: "~25 min"
  completed: 2026-12-11
  tasks: 2
  files: 7
  commits: 0
requirements: [REQ-browse-books, REQ-book-detail, REQ-borrow-book, REQ-return-loan, REQ-my-loans]
---

# Quick Task 261211-tst: 端到端、并发与结构测试

四类测试补齐：一次真实 HTTP 全流程、一次真实的并发抢书、一条规则顺序契约、三条包边界规则。

## 交付物

| 文件 | 作用 |
|---|---|
| `LibraryFlowIntegrationTest` | `@SpringBootTest` + `@ActiveProfiles("test")`，浏览 → 借 → 在借 → 还 → 再借 → 详情，7 步逐步断言 |
| `BorrowConcurrencyTest` | 10 线程 `CountDownLatch` 同时起跑抢 1 本单副本，恰好 1 成功 |
| `BorrowRuleOrderTest` | 同时触发上限与重复时，返回 `LOAN_LIMIT_REACHED`（ADR-0004 的顺序契约） |
| `ArchitectureTest` | ArchUnit 三条规则：domain 不碰 Spring/web、`common.error` 不碰 `common.web`、Controller 不碰 Repository |
| `src/test/resources/application-test.properties` | 显式固定 `max-active=5` / `period=P14D` |
| `pom.xml` | 新增 `archunit-junit5:1.4.1`（test scope），无其他改动 |

## 测试

| 测试类 | 数量 | 关键断言 |
|---|---|---|
| `LibraryFlowIntegrationTest` | 1 | 全流程 7 步：搜索命中 → 201 + `Location` → 在借含 `title` → 200 `RETURNED` → 列表空 → 再借 201 → 详情 `availableCopies=0` |
| `BorrowConcurrencyTest` | 1 | 成功恰好 1、其余 9 个全是 `BOOK_NOT_AVAILABLE`、`availableCopies=0`、全库在借总数 1 |
| `BorrowRuleOrderTest` | 1 | 双规则同时拒绝时返回靠前规则的错误码 |
| `ArchitectureTest` | 3 | 三条包依赖规则 |

`./mvnw test`：**118 tests, 0 failures, 0 errors**（此前 112，新增 6）。

## 验证记录

| 项 | 结果 |
|---|---|
| 并发测试连续 5 次 | 5/5 PASS |
| 端到端测试数据来源 | 测试内 `new Book(...)` + 随机标题，不依赖种子 |
| ArchUnit 反向验证 | 临时给 `BookController` 加 `BookRepository` 字段 → `controllersShouldNotDependOnRepositories` 失败并指出具体字段；已还原（`cmp` 确认字节一致） |
| 生产代码改动 | 本任务 0 处（`git diff src/main` 里唯一改动是 issue 04 的异常映射，早于本任务） |

## 关键设计取舍

**1. 不用 `@AutoConfigureMockMvc`。** Boot 4 把它搬到了 `spring-boot-webmvc-test`，该构件不在
`spring-boot-starter-test` 的传递依赖里。为一行注解再加一个依赖不值得，`MockMvcBuilders
.webAppContextSetup(context)` 用的还是应用自己的 advice 与 filter。

**2. 端到端测试自建数据。** 用随机标题创建一本单副本的书，断言只指向自己造的数据；测试 profile 本来
也不播种，这条约束因此是结构性的而不是靠约定。

**3. 并发测试直接构造 `LoanService`。** 它要证明的是锁，不是 Spring 装配；不起容器更快，失败时堆栈也更
干净。10 线程 + 同时起跑 + "恰好 1 成功"（不是"至少 1 成功"）才算数。

**4. 反向验证 ArchUnit。** 空转的规则和通过的规则长得一模一样。第一次尝试改构造器时测试类编译失败，
那不是规则生效的证据；改成加一个字段依赖后规则确实报错，才算验证过。

## 偏差

- 计划里的反向验证方式从"改构造器"改成"加字段"：改构造器会让 `BookControllerTest` 编译失败，失败原因
  是编译而不是规则，证明不了任何事。
- 未改任何生产代码；`pom.xml` 只新增一个测试依赖。
- **未提交代码**：按 `AGENTS.md` 的约束，AI 不执行 `git commit` / `git push`。

## 遗留

- README 尚未同步这些测试与 curl 示例（issue 08）。

## Self-Check: PASSED

- 四个新测试类 + `application-test.properties` — FOUND
- `./mvnw test` 118/118 — PASS
- 并发测试 5 连跑 — PASS
- ArchUnit 反向验证后 `BookController` 已还原 — `grep BookRepository` 结果为 0
