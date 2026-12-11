# Codebase Structure

**Analysis Date:** 2026-12-10
**Corrected:** 2026-12-11（原文的"目标结构"已全部落地，本文改为实际结构）

## Directory Layout

```text
ELibrary/
├── src/main/java/com/example/elibrary/
│   ├── ELibraryApplication.java
│   ├── book/
│   │   ├── domain/        Book.java, BookCopy.java, CopyStatus.java, BookRepository.java
│   │   ├── application/   BookQueryService.java
│   │   ├── infrastructure/ InMemoryBookRepository.java, BookSeeder.java
│   │   └── web/           BookController.java, BookSummaryResponse.java,
│   │                      BookDetailResponse.java, CopyResponse.java
│   ├── loan/
│   │   ├── domain/        Loan.java, LoanStatus.java, LoanRepository.java
│   │   ├── application/   LoanService.java, BorrowRule.java, BorrowContext.java,
│   │   │                  LoanLimitRule.java, DuplicateBookRule.java
│   │   ├── infrastructure/ InMemoryLoanRepository.java
│   │   └── web/           LoanController.java, BorrowResponse.java, LoanResponse.java,
│   │                      ActiveLoanResponse.java, ActiveLoansResponse.java
│   └── common/
│       ├── ClockConfig.java, LibraryProperties.java
│       ├── error/         ErrorCode.java, LibraryException.java
│       └── web/           GlobalExceptionHandler.java, PageResponse.java
├── src/main/resources/
│   ├── application.properties
│   └── db/migration/V1__init.sql        （Flyway 约定；当前不执行）
├── src/test/java/com/example/elibrary/  （19 个测试类）
│   ├── ArchitectureTest.java, ELibraryApplicationTests.java, LibraryFlowIntegrationTest.java
│   ├── book/{domain,application,infrastructure,web}/
│   ├── loan/{domain,application,infrastructure,web}/
│   └── common/{,web}/
├── src/test/resources/
│   ├── application.properties            （spring.profiles.active=test）
│   └── application-test.properties       （library.* 测试取值）
├── docs/
│   ├── adr/0001–0005
│   ├── agents/{domain,issue-tracker,triage-labels}.md
│   └── db/mysql-migration.md
├── spec/电子图书馆服务-20261210-1955.md
├── issues/01–08-*.md
├── .planning/                            （规划快照，已按 2026-12-11 校正）
├── AGENTS.md, README.md, GLOSSARY.md
├── pom.xml, mvnw, mvnw.cmd
└── Backend_Take_Home_E_Library_Service Chinese(6).docx
```

`src/main/java` 下共 32 个类，全部在 `book` / `loan` / `common` 三个顶层包内；没有空分层目录。

## Directory Purposes

**`book/domain`:** `Book` 聚合根、`BookCopy` 实体、`CopyStatus` 枚举、`BookRepository` 接口。
无 Spring 依赖（ArchUnit 强制）。

**`book/application`:** `BookQueryService`——分页默认值/上限、越界拒绝、DTO 组装、404。

**`book/infrastructure`:** `InMemoryBookRepository`（`ConcurrentHashMap` + 独立副本）、
`BookSeeder`（`@Profile("!test")`，9 本书）。

**`book/web`:** `BookController`（两个 GET，单行委托）与三个响应 record。

**`loan/domain`:** `Loan` 聚合根、`LoanStatus`、`LoanRepository`。

**`loan/application`:** `LoanService`（借/还/在借，持有唯一锁）、`BorrowRule` + `BorrowContext`、
`LoanLimitRule`、`DuplicateBookRule`。

**`loan/infrastructure`:** `InMemoryLoanRepository`。

**`loan/web`:** `LoanController` 与四个响应 record（借阅、归还、在借单条、在借列表）。

**`common`:** `ClockConfig`（UTC clock bean）、`LibraryProperties`（`library.*` 绑定，纯 record）。

**`common/error`:** `ErrorCode`（9 个码 + 默认消息）、`LibraryException`（只带错误码）。
不依赖 Spring/HTTP。

**`common/web`:** `GlobalExceptionHandler`（唯一状态码映射）、`PageResponse`。

**`src/main/resources`:** `application.properties` 是配置唯一来源（端口、借阅策略、分页窗口）；
`db/migration/V1__init.sql` 是目标 MySQL 结构，当前不执行。

**`src/test`:** 19 个测试类，119 个用例。`src/test/resources/application.properties` 固定
`spring.profiles.active=test`。

**`spec/`、`issues/`、`docs/`:** 需求与测试决策、实现工单（`Status:` / `Blocked by:`）、ADR 与
agent 约定。`docs/db/mysql-migration.md` 是切库清单。

## Key File Locations

**Entry Points:** `ELibraryApplication.java`；HTTP 入口 `BookController` / `LoanController`；
种子入口 `BookSeeder`。

**Configuration:** `src/main/resources/application.properties`；
`common/LibraryProperties.java`（只绑定，无默认值）。

**Core Logic:** `book/domain/Book.java`（副本选取与归还）、`loan/application/LoanService.java`
（锁 + 规则 + 保存）、`loan/domain/Loan.java`（到期时间与归还）。

**Testing:** `src/test/java/com/example/elibrary/`；端到端在 `LibraryFlowIntegrationTest`，
并发在 `BorrowConcurrencyTest`，结构约束在 `ArchitectureTest`。

**Docs:** `README.md`（对外契约）、`GLOSSARY.md`（术语）、`docs/adr/`（决策）、
`.planning/`（规划快照）。

## Naming Conventions

**Java 文件:** 一个 public 类型一个文件，文件名 = 类型名。

**文档文件:** spec 用 `<中文描述>-YYYYMMDD-HHMM.md`；issue 用 `NN-slug.md`；ADR 用 `NNNN-slug.md`。

**包:** 全小写、单数、按业务能力：`book`、`loan`、`common`；内部 `web` / `application` /
`domain` / `infrastructure`。

**类:** 聚合根用领域名词（`Book`、`Loan`）；实体 `BookCopy`；仓储接口 `*Repository`，
实现 `InMemory*Repository`；应用服务 `*Service`；响应 `*Response`；错误 `ErrorCode` /
`LibraryException`。

**方法:** 领域行为用动词（`lendCopy`、`returnCopy`）；查询用 `find*` / `count*` / `exists*`；
测试名 `shouldXxxWhenYyy`。

**常量/配置:** 配置键 `library.loan.max-active`、`library.page.max-size` 等；代码里不写默认值。

**语言:** 标识符、注释、Javadoc、测试名用英文；README/GLOSSARY/spec/issues/.planning 用中文。

## Where to Add New Code

**新增一个端点:** Controller 方法（只做委托）→ 应用服务方法 → DTO record（`from`/`of`）。
错误用 `LibraryException(ErrorCode)`。

**新增一条借阅规则:** 实现 `BorrowRule`，加进 `LoanService` 构造器里的规则列表；顺序即短路顺序。
参考 `docs/adr/0004`。

**新增一个错误码（两处必须同步）:** `ErrorCode` 加一项 → `GlobalExceptionHandler.statusOf`
加一支（不写 `default`，漏写编译失败）。README 的错误码表也需同步（对外契约）。

**新增一个功能包（例如 `member`）:** 建 `member/{domain,application,infrastructure,web}`，
只为实际放入的类建目录；跨包访问走应用服务或 DTO。

**新增仓储查询:** 先加接口方法（只加真正用到的查询），再实现内存版本；保持"存取独立副本"语义。

**新增测试:** 领域规则用纯 JUnit；应用服务经仓储回读断言；Controller 用 `MockMvc` standalone；
端到端用 `@SpringBootTest` 并造唯一数据。

**新增文档:** spec 放 `spec/`，工单放 `issues/`，决策放 `docs/adr/`，不要把新文档写进 `.scratch/`。

## Special Directories

**`.planning/`:** 规划与 onboarding 的快照。`codebase/` 是代码地图，`quick/` 是历史任务记录。
与代码冲突时以代码和 `README.md` 为准。

**`.mvn/wrapper/`:** Maven Wrapper 脚本与分发配置（`distributionType=only-script`，不提交 jar）。

**`target/`:** Maven 构建产物，已 gitignore，不要提交。

**`.idea/`:** IDE 配置，已 gitignore。

**`.scratch/`:** 已废弃（2026-12-11）。spec 与 issue 使用仓库根的 `spec/` 与 `issues/`，该目录从未创建。

---

*Structure analysis: 2026-12-10 · corrected: 2026-12-11*
