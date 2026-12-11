# AGENTS.md

本文件为在此仓库中工作的 AI 代理提供上下文与约定。修改代码前请先读完。

## 当前状态（2026-12-11）

五个必需功能**已全部实现并通过 HTTP 调通**；`./mvnw test` 全绿：19 个测试类、119 个用例
（116 个 `@Test` + 3 条 ArchUnit 规则），0 失败 0 跳过。

- 分支 `main`，11 个 commit；`issues/01`–`issues/08` 全部 `Status: done`。
- 工作区**有未提交改动**（issue 04–08 的实现与文档）。提交由用户手动完成，见"禁止事项"。
- 文档入口：`README.md` 是对外契约（端点、错误码、业务假设、设计取舍、未做的部分）；
  `GLOSSARY.md` 是术语契约；`docs/adr/0001`–`0005` 是关键决策；`spec/` 是需求与测试决策。
- `.planning/` 是规划过程的快照，**已部分过时**：`ROADMAP.md` 仍写 Not started、`STATE.md`
  仍写"下一步 issue 08"、`.planning/codebase/*` 仍写"仓库只有骨架"。与代码冲突时以代码和
  `README.md` 为准，不要照抄这些文件。

## 技术栈

| 项 | 值 |
|---|---|
| 语言 | Java 25（`pom.xml` 中 `java.version=25`） |
| 框架 | Spring Boot 4.2.0（`spring-boot-starter-parent`） |
| 构建 | Maven Wrapper（`./mvnw`），Maven 3.10.2 |
| Web | `spring-boot-starter-web`（Spring MVC，非 WebFlux） |
| 测试 | `spring-boot-starter-test`（JUnit 5 + MockMvc + AssertJ + Mockito） |
| 结构测试 | `archunit-junit5` 1.4.1（test scope），只用于 `ArchitectureTest` |
| 其他 | Lombok（已配置 annotation processor）、DevTools（runtime） |

**没有**数据库、JPA、Validation、Security 依赖。存储是进程内存（`ConcurrentHashMap`）；
引入新依赖前先看 README 的"设计取舍"——`spring-boot-starter-validation` 被**有意撤掉**过，
理由是没有请求体、且分页上限来自配置，注解绑不上配置值。不要重新加回来。

**MySQL 已建模、尚未接入**：目标表结构在 `src/main/resources/db/migration/V1__init.sql`
（Flyway 约定，当前不会执行），切库步骤见 `docs/db/mysql-migration.md`。仓储接口已按 SQL 形状设计
（保存整个聚合、读取返回独立副本，见 ADR-0005），切库时只替换实现，不改应用层。

## 常用命令

```bash
./mvnw spring-boot:run                 # 本地启动，默认 http://localhost:8080
./mvnw test                            # 全部测试（提交前必须全绿）
./mvnw test -Dtest=LoanServiceTest     # 单个测试类
./mvnw test -Dtest=LoanServiceTest#shouldRejectSixthLoanWhenLimitReached
./mvnw -q -DskipTests package          # 打包
```

启动时会由 `BookSeeder` 写入 9 本种子书目（test profile 下不执行）。

## 需求范围

必须实现（均已实现）：

1. 浏览书籍（列表，可分页/可按关键字过滤）
2. 查询书籍详情
3. 借阅书籍
4. 归还书籍
5. 查看当前已借阅的书籍

需求未明确之处**自行做合理假设**，但必须把每条假设写进 README。当前的假设清单在
`README.md` 的"业务假设"一节（身份来自 `X-Member-Id`、上限 5 本、借期 14 天、逾期不判定、
重启丢数据等）；改行为就要同步改那一节。

## 领域词汇（代码中统一使用）

- **Book**：书目（标题、作者、ISBN、分类、年份、简介），聚合根，**拥有**它的副本
- **BookCopy**：副本实体，`copyNo` 从 1 开始，状态 `CopyStatus.AVAILABLE / ON_LOAN`；
  状态迁移方法（`markOnLoan` / `markAvailable`）是包级可见的，只能由 `Book` 调用
- **Availability**：由副本状态**每次推导**（`totalCopies()` / `availableCopies()`），绝不存字段
- **Loan**：借阅记录，聚合根，状态 `LoanStatus.ACTIVE / RETURNED`；`returnedAt` 与状态一起变
- **Member / Borrower**：借阅人。不是实体，只是 `X-Member-Id` 里的字符串
- **BorrowRule / BorrowContext**：借阅前置条件的可组合单元，只读、按顺序执行、失败即抛
- 禁用词：inventory、stock、库存量、借书记录、读者、用户（完整术语与禁用词见 `GLOSSARY.md`）

## 代码结构（按业务能力分包）

```
com.example.elibrary
├── ELibraryApplication        @SpringBootApplication + @ConfigurationPropertiesScan
├── book/
│   ├── domain/                Book, BookCopy, CopyStatus, BookRepository（无 Spring）
│   ├── application/           BookQueryService（分页规整 + DTO 组装）
│   ├── infrastructure/        InMemoryBookRepository, BookSeeder
│   └── web/                   BookController, BookSummaryResponse, BookDetailResponse, CopyResponse
├── loan/
│   ├── domain/                Loan, LoanStatus, LoanRepository（无 Spring）
│   ├── application/           LoanService, BorrowRule, BorrowContext, LoanLimitRule, DuplicateBookRule
│   ├── infrastructure/        InMemoryLoanRepository
│   └── web/                   LoanController, BorrowResponse, LoanResponse,
│                              ActiveLoanResponse, ActiveLoansResponse
└── common/
    ├── ClockConfig            Clock bean（UTC）
    ├── LibraryProperties      @ConfigurationProperties("library")，纯绑定
    ├── error/                 ErrorCode, LibraryException（不依赖 Spring/HTTP）
    └── web/                   GlobalExceptionHandler, PageResponse
```

约定：

- 跨包只经应用服务或 DTO；`LoanService` 直接依赖 `BookRepository` 是**已记录的例外**
  （ADR-0003），不要"顺手"再开一个例外。
- 内存仓储用 `@Component`，**不用 `@Repository`**：没有持久化异常要翻译，那个 stereotype 会误导。
- 不为空分层建目录；新增包前先问这一层是否真的承担了不同的职责。

## API 约定

REST + JSON，前缀 `/api/v1`，资源名复数。身份从请求头 `X-Member-Id` 读取（模拟认证，
没有登录体系）。

| 方法 | 路径 | 说明 | 成功 |
|---|---|---|---|
| GET | `/api/v1/books?q=&page=&size=` | 列表，分页 + 关键字（书名/作者/ISBN，忽略大小写） | 200 |
| GET | `/api/v1/books/{bookId}` | 详情，含简介与每个副本的状态 | 200 |
| POST | `/api/v1/books/{bookId}/loans` | 借出一本副本，无请求体 | 201 + `Location` |
| POST | `/api/v1/loans/{loanId}/return` | 归还，仅本人可还 | 200 |
| GET | `/api/v1/loans` | 我的在借（仅未归还，最新在前，包在 `loans` 字段里） | 200 |

- 状态码：`200` 查询/归还成功，`201` 创建成功（带 `Location`），`400` 参数错误或身份缺失，
  `403` 借阅不属于当前会员，`404` 资源不存在，`409` 业务冲突，`500` 未预期异常。
- 错误体统一为 RFC 9457 `ProblemDetail`，额外带 `code`（稳定错误码）与 `timestamp`；
  `detail` 是消息、`instance` 是请求路径。由 `GlobalExceptionHandler` 集中产出，
  **禁止**把堆栈或内部异常信息返回给客户端（只写日志）。
- 错误码只有 `common/error/ErrorCode` 一处定义：`BOOK_NOT_FOUND`、`LOAN_NOT_FOUND`、
  `BOOK_NOT_AVAILABLE`、`LOAN_LIMIT_REACHED`、`DUPLICATE_ACTIVE_LOAN`、
  `LOAN_ALREADY_RETURNED`、`LOAN_NOT_OWNED`、`INVALID_MEMBER_ID`、`VALIDATION_FAILED`，
  外加处理器内部的 `INTERNAL_ERROR`。
- 领域异常与 HTTP 解耦：Service/领域抛 `LibraryException(ErrorCode)`，状态码映射只存在于
  `GlobalExceptionHandler.statusOf`。新增错误码必须同时补 `ErrorCode` 与那个**穷尽 `switch`**
  （不写 `default`，漏映射就编译失败）。
- 列表与在借列表都包一层对象（`PageResponse` / `ActiveLoansResponse`），不返回裸数组。
- 入参是查询参数与请求头，响应是 `record` DTO（`from` / `of` 静态工厂）；**不要直接序列化领域对象**。

## 编码约定

- 构造器注入，不用字段注入；依赖尽量 `final`，服务类声明为 `final`。
- 不可变值对象与 DTO 用 `record`；聚合用普通类，状态私有、迁移方法内聚在聚合里。
- 时间统一 `java.time`。业务代码**不调 `Instant.now()`**，用注入的 `Clock` bean；
  `Loan` 的到期时间在创建时由 `clock` 推导，测试可固定时间。
- **可配置的取值只写在配置文件里**：`@ConfigurationProperties` 类（`LibraryProperties`）
  只负责绑定，不写 `@DefaultValue`、不在构造器兜底、不在代码里写常量默认值。默认值写在
  `src/main/resources/application.properties`（测试用 `src/test/resources/application-test.properties`），
  可通过 profile、环境变量、命令行参数覆盖。缺配置就在启动时失败，不要静默回退。
  当前配置项：`library.loan.max-active`、`library.loan.period`（只接受天数，如 `P14D`）、
  `library.page.default-size`、`library.page.max-size`、`server.port`。
- 分页越界（`page < 0`、`size < 1`、`size > max`）返回 400 `VALIDATION_FAILED`，**不要钳制**；
  规整逻辑在 `BookQueryService`，Controller 只做一行委托。
- 字符串比较与大小写折叠用 `Locale.ROOT`（土耳其语 locale 下 `I` 会折成 `ı`）。
- 业务规则放在领域对象/应用服务里，不散落在 Controller。
- 公共逻辑出现第三次再抽象；不要为单次使用写工具类。
- 命名、注释、Javadoc 用英文；`README.md`、`GLOSSARY.md`、`spec/`、`issues/` 用中文。
- 不加与任务无关的重构、格式化或"顺手优化"。

## 并发与一致性

- 借阅与归还共用 `LoanService` 里**同一把** `ReentrantLock`（ADR-0002）。不要改成按书加锁：
  会员规则跨书，会需要第二把锁和加锁顺序。
- 临界区内只做校验与写入，不做 I/O、不打日志、不调用规则之外的东西；规则是只读的。
- **读要在锁内**：仓储交出的是独立副本，锁外读到的书在写入时可能已经过期。
- 仓储语义（ADR-0005）：`save` 存一份拷贝，查询返回另一份拷贝。**改了聚合就必须 `save`**，
  否则改动不存在——这是为了和未来的 SQL 实现保持一致，不是可以绕过的实现细节。
- 所有校验在第一次状态变更之前完成，失败时两个聚合都必须保持原样。
- 只读查询（如在借列表）不加锁；允许读到"刚好正在归还"的那一条。

## 测试策略

- `./mvnw test` 必须全绿（当前 119 个用例）。测试名用 `shouldXxxWhenYyy`。
- 分层：
  - 领域规则：纯 JUnit（`BookTest`、`LoanTest`、`BorrowRuleTest`）
  - 应用服务：`LoanServiceTest`、`BookQueryServiceTest`，经仓储回读断言，不依赖对象身份
  - Controller：`MockMvc` standalone（真实 service + 内存仓储），断言状态码与错误体
  - 端到端：`LibraryFlowIntegrationTest`（`@SpringBootTest` + `MockMvc`）：浏览 → 借 → 查在借 → 还 → 再借
  - 并发：`BorrowConcurrencyTest`，10 线程抢最后一本，断言恰好 1 个成功
  - 结构：`ArchitectureTest`（ArchUnit）断言 `domain` 不依赖 Spring/web、`common.error` 不依赖
    `common.web`、Controller 不直接依赖 Repository
- `src/test/resources/application.properties` 固定 `spring.profiles.active=test`，所以测试类
  **不需要** `@ActiveProfiles`；`BookSeeder` 是 `@Profile("!test")`，测试里书目库初始为空。
  该文件会覆盖 main 下的同名文件（测试环境没有 `server.port`，也不需要）。
- 同一个 Spring 上下文里的测试共享内存仓储：需要写数据的 `@SpringBootTest` 必须造**自己唯一的数据**
  （参考 `LibraryFlowIntegrationTest` 用随机 title），不要依赖种子或别的测试留下的状态。
- 只断言外部可观察行为（HTTP 状态码/响应体、聚合返回值），不读私有字段、不验证调用次数。
  唯一例外是 ArchUnit：它断言依赖方向，因为约定会随代码增长而失效。

## 禁止事项

- 不引入数据库/JPA/Redis/消息队列，不引入 Spring Security 或任何登录体系。
- 不做 CQRS、事件溯源、六边形架构全套、微服务拆分等超出题目范围的过度设计。
- 不写只有 getter/setter 的贫血模型却声称做了领域建模；规则要真的落在模型里。
- 不提交 `target/`、IDE 配置、本地密钥。
- **禁止 AI 自动提交代码**：不得自行执行 `git commit`、`git push` 或创建 PR，改动完成后交由用户审阅并由用户手动提交。

## 交付检查清单

提交前逐项确认：

- [ ] `./mvnw test` 全绿
- [ ] 五个必需功能都能通过 HTTP 调通（README 给出 curl 示例）
- [ ] `README.md` 与实现一致：端点、错误码、业务假设、设计取舍、未做的部分
- [ ] 错误响应格式一致，无堆栈泄漏
- [ ] 包结构与命名符合上文约定，`ArchitectureTest` 通过
- [ ] 没有遗留 TODO 或无用的死代码

## Agent skills

### Issue tracker

Issues and specs live as markdown files at the repo root: specs in `spec/<中文描述>-YYYYMMDD-HHMM.md`, implementation tickets in `issues/NN-slug.md`. See `docs/agents/issue-tracker.md`.

### Triage labels

Five canonical roles, label strings equal to their names: `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`. See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: `GLOSSARY.md` and `docs/adr/` at the repo root. See `docs/agents/domain.md`.
