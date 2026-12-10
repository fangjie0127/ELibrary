# Codebase Structure

**Analysis Date:** 2026-12-10

## Directory Layout

### 当前实际结构（仓库里真实存在的文件）

```text
ELibrary/
├── .gitattributes
├── .gitignore                     # 忽略 target/、.idea/、HELP.md
├── .mvn/wrapper/                  # Maven Wrapper 3.3.4 → Maven 3.10.2
├── .planning/codebase/            # 本目录：生成的架构文档（分析产物，非源码）
├── AGENTS.md                      # 代理工作约定（技术栈、范围、禁止事项）
├── GLOSSARY.md                    # 领域术语契约（Book/BookCopy/Availability/Loan/Member）
├── HELP.md                        # Spring Initializr 生成物，已 gitignore
├── README.md                      # 交付物：API 表、业务假设、设计取舍、未做部分
├── pom.xml                        # Java 25 + Spring Boot 4.2.0，无 validation 依赖
├── mvnw / mvnw.cmd
├── Backend_Take_Home_E_Library_Service Chinese(6).docx   # 原始题目
├── docs/
│   ├── adr/                       # 三个已定稿决策（副本实体 / 全局锁 / 借阅服务用书目仓储）
│   │   ├── 0001-book-copies-as-entities.md
│   │   ├── 0002-global-lock-for-borrow-and-return.md
│   │   └── 0003-loan-service-uses-book-repository.md
│   └── agents/                    # 代理用元文档（issue tracker / triage labels / domain docs）
│       ├── domain.md
│       ├── issue-tracker.md
│       └── triage-labels.md
├── spec/
│   └── 电子图书馆服务-20261210-1955.md    # 规格：用户故事 + 实现决策 + 测试决策
└── src/
    ├── main/
    │   ├── java/com/example/elibrary/
    │   │   └── ELibraryApplication.java    # 唯一的生产代码（@SpringBootApplication）
    │   └── resources/
    │       └── application.properties      # 只有 spring.application.name=ELibrary
    └── test/java/com/example/elibrary/
        └── ELibraryApplicationTests.java   # 唯一的测试：contextLoads()
```

**关键事实：`src/main/java` 下只有 1 个类，没有任何 `book/`、`loan/`、`common/` 包。**
`spec/` 与 `README.md` 描述的全部结构目前都还是**计划**。本文档下方给出目标结构，
以便下游按图施工而不是重新设计。

### 目标结构（spec + ADR 已固定，尚未创建）

```text
src/main/java/com/example/elibrary/
├── ELibraryApplication.java                  # 已存在，不改
├── book/                                     # 功能包：Book 聚合
│   ├── web/
│   │   ├── BookController.java               # GET /books、GET /books/{id}、POST /books/{id}/loans
│   │   └── dto/                              # BookSummaryResponse、BookDetailResponse、PageResponse
│   ├── application/
│   │   └── BookService.java                  # 分页 + 关键字过滤 + 详情组装
│   ├── domain/
│   │   ├── Book.java                         # 聚合根：lendCopy() / returnCopy() / 派生计数
│   │   ├── BookCopy.java                     # 实体：copyId、copyNo、status
│   │   └── CopyStatus.java                   # AVAILABLE | ON_LOAN
│   └── infrastructure/
│       ├── BookRepository.java               # 接口：只声明用得到的查询
│       ├── InMemoryBookRepository.java       # ConcurrentHashMap 实现
│       └── BookSeeder.java                   # 启动载入 8–10 本书，不预置借阅
├── loan/                                     # 功能包：Loan 聚合
│   ├── web/
│   │   ├── LoanController.java               # GET /loans、POST /loans/{id}/return
│   │   └── dto/                              # LoanResponse、BorrowedLoanView（含书名/作者）
│   ├── application/
│   │   └── LoanService.java                  # 唯一 ReentrantLock 的持有者（ADR-0002）
│   ├── domain/
│   │   ├── Loan.java                         # 聚合根：return() 唯一状态迁移
│   │   └── LoanStatus.java                   # ACTIVE | RETURNED
│   └── infrastructure/
│       ├── LoanRepository.java
│       └── InMemoryLoanRepository.java
└── common/                                   # 横切，按依赖方向切两半
    ├── error/                                # 不依赖 Spring、不引用 HttpStatus
    │   ├── ErrorCode.java                    # 9 个错误码 + 默认消息
    │   ├── DomainException.java              # 携带 ErrorCode 的基类
    │   └── *.java                            # BookNotAvailableException 等具体异常
    └── web/                                  # 依赖 common.error（单向）
        └── GlobalExceptionHandler.java       # @RestControllerAdvice + 私有 Map<ErrorCode,HttpStatus>
```

## Directory Purposes

**`src/main/java/com/example/elibrary/book/`（计划）:**
- Purpose: `Book` 聚合的全部代码——书目元数据、副本、可借性、书目查询用例
- Contains: `web`（HTTP 适配）、`application`（用例）、`domain`（聚合与不变式）、`infrastructure`（仓储 + 种子）
- Key files: `book/domain/Book.java`（不变式所在）、`book/web/BookController.java`（借阅入口）

**`src/main/java/com/example/elibrary/loan/`（计划）:**
- Purpose: `Loan` 聚合与借阅/归还编排
- Contains: 同上四层
- Key files: `loan/application/LoanService.java`（锁与三条不变式）、`loan/domain/Loan.java`（状态机）

**`src/main/java/com/example/elibrary/common/`（计划）:**
- Purpose: 统一错误契约（`common.error`）与其 HTTP 投影（`common.web`）
- Contains: `ErrorCode`、领域异常基类、`GlobalExceptionHandler`
- Key files: `common/web/GlobalExceptionHandler.java`（唯一的状态码映射位置）
- **约束:** `common.error` 不得 import Spring 或 `HttpStatus`；依赖只能 `common.web → common.error`

**`src/main/resources/`（已存在，需扩充）:**
- Purpose: 运行时配置
- Contains: 目前仅 `application.properties`（`spring.application.name=ELibrary`）
- 待补: `library.loan.max-active=5`、`library.loan.period=14d`（或 `P14D`）

**`src/test/java/com/example/elibrary/`（已存在，仅 1 个测试）:**
- Purpose: 分层测试
- Contains: 目前只有 `ELibraryApplicationTests.contextLoads()`
- 待补: 与 `src/main` 镜像的 `book/domain`、`book/application`、`book/web`、`loan/*`、`concurrency`

**`spec/`（已存在）:**
- Purpose: 规格说明，是需求与实现决策的权威来源
- Contains: `电子图书馆服务-20261210-1955.md`（用户故事 30 条 + 实现决策 + 测试决策 + 不在范围）
- 命名: `<中文描述>-YYYYMMDD-HHMM.md`

**`docs/adr/`（已存在）:**
- Purpose: 记录被否掉的替代方案，供评审判断取舍
- Contains: `0001`（副本作为实体）、`0002`（全局锁）、`0003`（借阅服务直接使用书目仓储）
- 命名: `NNNN-kebab-case-title.md`，编号连续递增

**`docs/agents/`（已存在）:**
- Purpose: 代理工作流元文档（issue tracker 约定、triage 标签、领域文档读取方式）
- 注意: `docs/agents/issue-tracker.md` 指向 `.scratch/<feature-slug>/`，但 **`.scratch/` 目录当前不存在**，
  且未在 `.gitignore` 中。若使用该工作流需先创建或补 gitignore。

## Key File Locations

**Entry Points:**
- `src/main/java/com/example/elibrary/ELibraryApplication.java`: 应用启动，仅 `SpringApplication.run`
- `src/main/java/com/example/elibrary/book/web/BookController.java`（计划）: `/api/v1/books` 全部端点 + 借阅入口
- `src/main/java/com/example/elibrary/loan/web/LoanController.java`（计划）: `/api/v1/loans` 两个端点
- `src/main/java/com/example/elibrary/common/web/GlobalExceptionHandler.java`（计划）: 所有错误的唯一出口
- `src/main/java/com/example/elibrary/book/infrastructure/BookSeeder.java`（计划）: 启动时写入种子书目

**Configuration:**
- `pom.xml`: Java 25、Spring Boot 4.2.0 parent、Lombok annotation processor；**尚缺** `spring-boot-starter-validation`
- `src/main/resources/application.properties`: 应用名；待补两个 `library.loan.*` 配置项
- `.mvn/wrapper/maven-wrapper.properties`: Maven 3.10.2 分发地址
- `.gitignore`: 排除 `target/`、`.idea/`、`HELP.md`；**未**排除 `.planning/`、`.scratch/`

**Core Logic:**
- `book/domain/Book.java`（计划）: `lendCopy()` 挑最小 `copyNo`、`returnCopy(copyId)`、派生 `totalCopies`/`availableCopies`
- `loan/domain/Loan.java`（计划）: `return()` 是 `ACTIVE → RETURNED` 的唯一路径
- `loan/application/LoanService.java`（计划）: `ReentrantLock` 临界区 + 在借上限 + 同书目去重 + 归属校验
- `common/error/ErrorCode.java`（计划）: 9 个错误码的单一来源

**Testing:**
- `src/test/java/com/example/elibrary/ELibraryApplicationTests.java`: 现有唯一测试（context load）
- `src/test/java/com/example/elibrary/book/domain/BookTest.java`（计划）: 副本选取顺序、无可借拒绝、归还恢复、拒绝二次归还
- `src/test/java/com/example/elibrary/loan/application/LoanServiceTest.java`（计划）: 上限、重复书目、不存在、非本人归还、重复归还
- `src/test/java/com/example/elibrary/book/web/BookControllerTest.java`（计划）: `@WebMvcTest` + `MockMvc`，201/`Location`/409 结构/缺头 400/分页越界 400
- `src/test/java/com/example/elibrary/ELibraryFlowTests.java`（计划）: `@SpringBootTest` 端到端（浏览 → 借 → 查在借 → 还 → 再借）
- `src/test/java/com/example/elibrary/loan/application/ConcurrentBorrowTest.java`（计划）: 10 线程抢最后一本，恰好 1 成功

**Docs:**
- `README.md`: 对外交付物——运行方式、API 表、9 个错误码、curl 演示、业务假设 9 条、设计取舍、未做清单
- `GLOSSARY.md`: 术语契约；代码命名必须服从（禁止 "inventory"/"stock"/"checkout"）
- `AGENTS.md`: 代理约定；与 spec/ADR 冲突处以 spec/ADR 为准（见 `ARCHITECTURE.md` 偏离清单）

## Naming Conventions

**Files（Java）:**
- 类名 `PascalCase`，文件名与公有类同名：`BookController.java`、`InMemoryLoanRepository.java`
- 测试类 `<被测类>Test`：`LoanServiceTest.java`；跨层流程测试用 `<场景>Tests`：`ELibraryFlowTests.java`
- 一个文件一个顶层类型，不写包级多类

**Files（文档）:**
- ADR: `NNNN-kebab-case-title.md`（`0001-book-copies-as-entities.md`）
- Spec: `<中文描述>-YYYYMMDD-HHMM.md`（`电子图书馆服务-20261210-1955.md`）
- 根级文档: `README.md`、`AGENTS.md`、`GLOSSARY.md`（全大写或固定名）

**Packages:**
- 全小写，功能包用**单数**业务名词：`book`、`loan`、`common`（不是 `books`、`loans`、`utils`）
- 层包名固定四个：`web`、`application`、`domain`、`infrastructure`
- 不建 `impl`、`api`、`spi`、`util` 之类的兜底包

**Classes:**
- Controller: `<Aggregate>Controller`（`BookController`）
- Service: `<Aggregate>Service`（`BookService`、`LoanService`）
- Repository: 接口 `<Aggregate>Repository`，实现 `InMemory<Aggregate>Repository`
- DTO: 响应用 `<Thing>Response`（`BookSummaryResponse`、`BookDetailResponse`、`LoanResponse`），
  请求用 `<Thing>Request`，分页壳用 `PageResponse<T>`
- 领域异常: `<Condition>Exception`（`BookNotAvailableException`、`LoanAlreadyReturnedException`）
- 枚举: 单数名词（`ErrorCode`、`LoanStatus`、`CopyStatus`）

**Methods / Variables:**
- 方法 `camelCase`，领域行为用动词短语：`lendCopy()`、`returnCopy(copyId)`、`listActive(memberId)`
- 测试方法 `shouldXxxWhenYyy`：`shouldPickLowestCopyNoWhenSeveralAvailable`
- 布尔/派生读数用 `is*`/`has*` 或名词（`availableCopies()`）

**Constants / Config:**
- 配置键 kebab-case 点分层级：`library.loan.max-active`、`library.loan.period`
- 错误码 `SCREAMING_SNAKE_CASE`：`BOOK_NOT_AVAILABLE`

**Language:**
- 代码、注释、测试名、JSON 字段、错误消息一律**英文**
- `README.md`、`spec/`、ADR 正文用**中文**（评审者读中文），但术语沿用 `GLOSSARY.md` 的英文词

## Where to Add New Code

**新增一个端点:**
- 加在已有功能包的 `web/` 下：书目相关 → `book/web/BookController.java`；借阅相关 → `loan/web/LoanController.java`
- 响应 DTO 放 `{feature}/web/dto/`，用 record；不要返回领域对象
- 用例逻辑放对应 `{feature}/application/*Service.java`；Controller 只做协议转换
- 若产生新错误，按下方"新增错误码"三步走

**新增一条业务规则:**
- 单聚合内 → 放进聚合根：`book/domain/Book.java` 或 `loan/domain/Loan.java`（规则必须能脱离 Spring 单测）
- 跨聚合 / 需要查仓储 → 放进 `loan/application/LoanService.java`，并确认是否必须在 `ReentrantLock` 临界区内
- 需要新配置 → `application.properties` 加 `library.loan.*`，通过 `@ConfigurationProperties` 或构造器注入读取，不硬编码

**新增一个错误码（三处必须同步，缺一不可）:**
1. `common/error/ErrorCode.java` 加枚举常量 + 默认消息
2. `common/web/GlobalExceptionHandler.java` 的私有映射表加 `ErrorCode → HttpStatus`
3. `README.md` 的错误码表加一行（对外契约）
- 若需要新异常类型 → `common/error/` 下新建 `<Condition>Exception`，只携带 `ErrorCode`

**新增一个功能包（例如 `member`）:**
- 顶层建 `src/main/java/com/example/elibrary/member/`，内部分 `web`/`application`/`domain`/`infrastructure`
- **只在实际放入第一个类时创建该层目录**，不留空目录
- 与 `book` 的依赖方向要明确并记入 ADR；不要形成 `book ↔ member` 双向依赖

**新增仓储查询:**
- 改接口 `{feature}/infrastructure/*Repository.java`，只加功能真正需要的窄查询，不做通用 CRUD
- 同步改 `InMemory*Repository`；跨包使用仓储前先确认是否有 ADR 授权（ADR-0003 只授权了 `loan → BookRepository`）

**新增测试:**
- 领域规则 → `src/test/java/.../{feature}/domain/<Aggregate>Test.java`（纯 JUnit，无 Spring）
- 服务规则 → `src/test/java/.../{feature}/application/<Service>Test.java`（内存仓储 + `Clock.fixed`）
- HTTP 契约 → `src/test/java/.../{feature}/web/<Controller>Test.java`（`@WebMvcTest` + `MockMvc`）
- 端到端 → `src/test/java/.../<Flow>Tests.java`（`@SpringBootTest` + 真实端口或 `MockMvc`）
- 并发 → `src/test/java/.../loan/application/ConcurrentBorrowTest.java`
- 测试目录结构与 `src/main` 镜像，包名一致

**新增文档:**
- 设计决策 → `docs/adr/NNNN-kebab-title.md`，编号取当前最大值 +1
- 规格 → `spec/<中文描述>-YYYYMMDD-HHMM.md`
- 不新建根级散落 md 文件

## Special Directories

**`.planning/codebase/`:**
- Purpose: 本目录，代码库分析产物（`ARCHITECTURE.md`、`STRUCTURE.md` 等）
- Generated: Yes（由 `/gsd-map-codebase` 生成）
- Committed: 视团队约定；当前 `.gitignore` 未排除

**`target/`:**
- Purpose: Maven 构建输出
- Generated: Yes
- Committed: No（已在 `.gitignore`）

**`.mvn/wrapper/`:**
- Purpose: Maven Wrapper 脚本与分发配置，保证构建可复现
- Generated: No
- Committed: Yes（`maven-wrapper.jar` 被忽略，用 `distributionType=only-script` 免 jar）

**`.idea/`:**
- Purpose: IntelliJ 本地配置
- Generated: Yes
- Committed: No（已在 `.gitignore`）

**`docs/agents/`:**
- Purpose: 代理工作流元文档，不被应用代码引用
- Generated: No
- Committed: Yes

**`.scratch/`:**
- Purpose: `docs/agents/issue-tracker.md` 约定的 issue/spec 存放地
- Generated: No
- Committed: 当前**不存在**，也未在 `.gitignore`；使用前需决定是否提交

---

*Structure analysis: 2026-12-10*
