# Coding Conventions

**Analysis Date:** 2026-12-10

## 代码现状（读本文前必读）

仓库当前**只有 Spring Boot 骨架**，没有任何业务代码：

- `src/main/java/com/example/elibrary/ELibraryApplication.java` — 13 行，仅 `@SpringBootApplication` + `main`
- `src/test/java/com/example/elibrary/ELibraryApplicationTests.java` — 13 行，仅 `contextLoads()`
- `src/main/resources/application.properties` — 一行 `spring.application.name=ELibrary`
- `git log` 为空（`main` 分支尚无 commit），`README.md`、`spec/`、`docs/adr/`、`GLOSSARY.md` 全部为未跟踪文件

因此本文件记录的是**已书面约定、尚未被代码验证的规范**，来源按权威性排序：

1. `AGENTS.md`（仓库内共享约定，最高优先级）
2. `spec/电子图书馆服务-20261210-1955.md`（实现决策 + 测试决策）
3. `README.md`（已写好的对外承诺：API、错误码、设计取舍）
4. `docs/adr/0001-0003`（三个已定决策）
5. `GLOSSARY.md`（术语契约）

`README.md` 与 `spec/` 描述的完整服务**尚不存在**——这是当前最大的规范风险，见文末「Deviation Watchlist」。

## Naming Patterns

**Files:**
- 一个 public 类型一个文件，文件名与类型名一致：`Book.java`、`LoanService.java`、`GlobalExceptionHandler.java`
- 测试类以被测对象命名并加 `Test` 后缀：`BookTest`、`LoanServiceTest`、`BookControllerTest`

**Packages:**
- 全小写、单数、按业务能力划分：`com.example.elibrary.book`、`...loan`、`...common`
- 功能包内部再分 `web` / `application` / `domain` / `infrastructure`，**不留空层**（`AGENTS.md`、spec「代码组织」）
- `common` 按依赖方向切两半：`common.error`（`ErrorCode` + 领域异常基类，不依赖 Spring）与 `common.web`（`@RestControllerAdvice` + 状态码映射表）

**Classes:**
- 聚合根用领域名词，无后缀：`Book`、`Loan`
- 聚合内实体：`BookCopy`
- 仓储：接口 `BookRepository` / `LoanRepository`，内存实现 `InMemoryBookRepository` / `InMemoryLoanRepository`
- 应用服务：`BookService`、`LoanService`
- 领域异常：`...Exception` 后缀，如 `BookNotAvailableException`、`LoanLimitReachedException`
- DTO 用 `record`，按方向命名：`BookSummaryResponse`、`BookDetailResponse`、`LoanResponse`、`PageResponse<T>`；请求体为 `...Request`（本服务仅分页参数，多数接口无请求体）
- 枚举：`LoanStatus`、`BookCopyStatus`、`ErrorCode`

**Functions / Methods:**
- camelCase，动词开头：`lendCopy()`、`returnCopy(copyId)`、`findActiveByMember(memberId)`
- 领域方法用领域语言，不用技术语言：用 `lendCopy()`，不要 `updateStatus()` / `decrementAvailability()`
- 布尔查询用 `is` / `has` 前缀：`isAvailable()`、`hasActiveLoanFor(bookId)`

**Variables / Fields:**
- camelCase；注入依赖声明为 `private final`，名字与类型同名小写：`private final BookRepository bookRepository;`
- 时间字段统一 `...At` 后缀：`borrowedAt`、`dueAt`、`returnedAt`
- 标识字段统一 `...Id` 后缀：`bookId`、`copyId`、`loanId`、`memberId`

**Types / Enums:**
- 枚举常量 UPPER_SNAKE：`LoanStatus.ACTIVE` / `LoanStatus.RETURNED`、`BookCopyStatus.AVAILABLE` / `BookCopyStatus.ON_LOAN`
- 错误码枚举常量 UPPER_SNAKE，值即对外契约：`BOOK_NOT_FOUND`、`LOAN_LIMIT_REACHED`、`VALIDATION_FAILED`（完整清单见 `README.md` 错误码表）
- 禁止魔法字符串表示状态（`AGENTS.md`「领域词汇」）

**JSON / API 字段:**
- camelCase，与 Java 字段名一致，不额外加 `@JsonProperty` 改名：`totalCopies`、`availableCopies`、`publishedYear`、`copyNo`、`dueAt`
- 错误体字段：`code`、`message`（映射到 `ProblemDetail.detail`）、`timestamp`、`path`（映射到 `instance`）

**测试方法名:**
- `shouldXxxWhenYyy`，示例（`AGENTS.md` 命令示例）：`shouldRejectBorrowWhenLimitReached`
- 现有 `contextLoads()` **不符合**该约定（Initializr 生成），实现时应替换或改名

## 领域词汇（强制）

代码标识符、测试名、issue 标题必须使用 `GLOSSARY.md` 定义的词：

| 用 | 不用 |
|---|---|
| Book | 图书、条目、商品 |
| BookCopy | 实例、库存行、存货 |
| Availability | 库存量、是否有货标记 |
| Loan | 借书记录、交易、checkout |
| Active Loan | 未结借阅、未还借阅 |
| Member | 用户、读者、顾客、账号 |

推论：代码里不应出现 `inventory`、`stock`、`checkout`、`borrowRecord`、`user`、`customer` 这些标识符。

## Code Style

**Formatting:**
- 未配置任何格式化工具：无 `.editorconfig`、无 Spotless、无 Checkstyle、无 PMD（`pom.xml` 中仅有 `spring-boot-maven-plugin` 与 `maven-compiler-plugin`）
- 事实标准来自骨架：4 空格缩进、左大括号同行、类体前后各一个空行（Initializr 风格，见 `ELibraryApplication.java:6-13`）
- 行宽无强制限制；按可读性折行，长构造器参数每行一个

**Linting:**
- 无静态检查工具。质量门禁只有 `./mvnw test` 与编译器警告
- 不要为作业引入 Checkstyle/Spotless：`AGENTS.md`「禁止事项」要求不做与任务无关的改动

**Imports:**
- 显式导入，禁止 `*` 通配（骨架即如此，见 `ELibraryApplication.java:3-4`）
- 分组顺序：`java.*` → 第三方（`org.springframework.*`、`jakarta.*`、Lombok）→ 项目内 `com.example.elibrary.*`，组间一个空行
- 未使用的 import 必须删除（IDE 默认行为，勿提交）

**Lombok:**
- 已在 `pom.xml` 声明并配置 annotation processor（`pom.xml` 的 `maven-compiler-plugin` 两个 execution）
- 但 spec 明确「DTO 用 record」——**优先 record，不要用 `@Data`/`@Value` 生成 DTO**
- 聚合（`Book`、`Loan`）用普通类手写访问器，保持规则可见；不要用 `@Setter` 把状态改口暴露出去

## Import Organization 补充：依赖方向

包依赖必须单向，这是「领域不知道 HTTP」的结构落点：

```text
book.web / loan.web  ──►  book.application / loan.application  ──►  domain
        │                          │
        └──────────► common.web ───┴──► common.error（不依赖 Spring、不含 HttpStatus）
```

- `common.error` 不得 import `org.springframework.http.*`
- `common.web` 可以 import `common.error`，反向禁止
- Controller 不得直接依赖 Repository（`AGENTS.md`「建议的包结构」）
- 已知的有意例外：`LoanService` 直接依赖 `BookRepository`，见 `docs/adr/0003-loan-service-uses-book-repository.md`——新增跨包依赖前先确认是否已有 ADR 授权

## Error Handling

**分层策略（spec「错误处理」，`README.md` 设计取舍）：**

1. 领域层抛只携带 `ErrorCode` 的异常，例如 `throw new BookNotAvailableException()`；领域异常**不持有** `HttpStatus`
2. `ErrorCode` 是纯枚举：只有错误码与默认消息，零 Spring 依赖
3. `common.web.GlobalExceptionHandler`（`@RestControllerAdvice`）内持有一张私有 `Map<ErrorCode, HttpStatus>`，是唯一的「错误码 → 状态码」映射点
4. 输出 RFC 9457 `ProblemDetail`，附加 `code` 与 `timestamp` 扩展字段

**响应结构（`README.md:49-59` 已承诺）：**

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "All copies of this book are currently on loan",
  "instance": "/api/v1/books/{id}/loans",
  "code": "BOOK_NOT_AVAILABLE",
  "timestamp": "2026-12-10T11:20:31.442Z"
}
```

**必须遵守：**
- 绝不把堆栈或内部异常消息返回客户端；未预期异常统一兜底为 500 + 通用消息
- `code` 是稳定契约，客户端靠它分支，不解析 `detail` 文案
- 缺 `X-Member-Id` 返回 **400 `INVALID_MEMBER_ID`**，不是 401（无认证方案可「未授权」）
- 「借阅存在但不属于你」返回 **403 `LOAN_NOT_OWNED`**，这是对题目 400/404/409 清单的有意补充
- 参数校验失败统一 `VALIDATION_FAILED` 400，由同一个 handler 映射，不在 Controller 写 `if`

**异常类型命名对应错误码：** `BookNotAvailableException` ↔ `BOOK_NOT_AVAILABLE`，`LoanLimitReachedException` ↔ `LOAN_LIMIT_REACHED`，`DuplicateActiveLoanException` ↔ `DUPLICATE_ACTIVE_LOAN`，`LoanAlreadyReturnedException` ↔ `LOAN_ALREADY_RETURNED`，`LoanNotOwnedException` ↔ `LOAN_NOT_OWNED`。

## Logging

**Framework:** 未约定。骨架未声明 logger；`spring-boot-starter-web` 传递引入 SLF4J + Logback，可直接用。

**Patterns:**
- 不要用 `System.out.println`
- 用 SLF4J（`LoggerFactory.getLogger(...)` 或 Lombok `@Slf4j`）而非具体实现
- 记录领域事件（借出、归还）用 INFO，含 `loanId`/`bookId`/`memberId`；异常路径交给 handler，不在领域层打日志
- 不要在日志里输出整个请求体或异常堆栈到响应

## Comments

**When to Comment:**
- 标识符与注释一律英文（`AGENTS.md`「编码约定」）；`README.md` 用中文，这是唯一的中文文档
- 注释解释「为什么」，不解释「是什么」：并发临界区、锁的覆盖范围、副本选取顺序值得一句注释
- 不要用注释代替领域方法：规则写进 `Book.lendCopy()`，而不是 Controller 里的注释 + `if`

**JSDoc/TSDoc:** 不适用（Java）。Javadoc 非强制；公共仓储接口与聚合的公开方法建议一句 Javadoc 说明不变式。

## Function Design

**Size:** 无硬性行数限制，但一个方法只做一件事；`GlobalExceptionHandler` 的映射表应抽成静态常量而非散在 `if/else`。

**Parameters:**
- 多参数用 record 承载（如分页 `PageQuery(page, size, q)`），不用 5 个以上位置参数
- 时间参数注入 `Clock` 而非直接调 `Instant.now()`，以便测试固定时间（spec「代码组织」）

**Return Values:**
- 领域方法返回结果对象（`lendCopy()` 返回被借出的 `BookCopy`），失败抛异常而非返回 `null`/`Optional.empty()` 表示业务拒绝
- 查询类方法可用 `Optional`（`findById`），集合查询返回空集合而非 `null`
- 不返回领域对象给 web 层直接序列化，必须经 DTO（`AGENTS.md`「API 约定」）

## Module Design

**Exports:**
- 每个功能包只暴露 `web` 的 Controller 与 `application` 的 Service；`domain` 与 `infrastructure` 不对外
- 仓储接口是 `book` 包公开接口的一部分（ADR-0003 明确接受这一后果）

**Barrel Files:** 不适用（Java 无 barrel 概念）。不要建 `package-info.java` 或空 `common` 占位包。

**Repositories:**
- 接口只声明功能真正需要的查询（`findById`、`findAll(pageable)`、`search(q)`、`findActiveByMember(memberId)`），**不做通用 CRUD 面**
- 内存实现用 `ConcurrentHashMap`，构造器注入

## Concurrency

- 借阅与归还由 `LoanService` 持有的单个 `ReentrantLock` 串行化，覆盖：副本状态翻转、Loan 写入、按会员的规则校验（`docs/adr/0002-global-lock-for-borrow-and-return.md`）
- 不要在 `Book` 或 Repository 里另加锁；不要改用 `ConcurrentHashMap.compute` 替代（ADR-0002 已否决）
- `try/finally` 解锁，临界区内不做 I/O、不打日志

## 实现时的检查清单

新增代码前对照：

- [ ] 包放对了吗？按功能（`book`/`loan`）而非技术层
- [ ] 领域类有没有混进 Spring 注解或 `HttpStatus`？
- [ ] DTO 是 record 吗？有没有把领域对象直接序列化？
- [ ] 依赖是构造器注入 + `final` 吗？
- [ ] 状态是枚举吗？有没有魔法字符串？
- [ ] 用的是 `GLOSSARY.md` 的词吗？
- [ ] 新错误码是否同时加进 `ErrorCode`、`GlobalExceptionHandler` 映射表、`README.md` 表格？

## Deviation Watchlist

以下是「文档已承诺 / 代码尚未跟上」的具体条目，实现阶段需逐条消除：

| # | 现象 | 位置 | 影响 | 处理 |
|---|---|---|---|---|
| 1 | `README.md` 与 spec 描述完整服务，`src/` 只有骨架 | `README.md`、`spec/电子图书馆服务-20261210-1955.md`、`src/main/java/com/example/elibrary/ELibraryApplication.java` | 文档先于代码，评审者按 README 调用会全部 404；文档极易漂移 | 实现后逐条对照 README 的 API/错误码表验收；未实现的能力不要留在 README |
| 2 | README 声明新增 `spring-boot-starter-validation`，`pom.xml` 中**没有**该依赖 | `README.md:22`、`pom.xml` dependencies | `@Valid`、`VALIDATION_FAILED`、分页越界 400 全部无法编译/生效 | 实现校验前先加依赖，或在 README 改口 |
| 3 | 测试方法名 `contextLoads` 不符合 `shouldXxxWhenYyy` | `src/test/java/com/example/elibrary/ELibraryApplicationTests.java:10` | 与 spec「命名沿用 shouldXxxWhenYyy」冲突 | 被端到端测试取代，或改名为 `shouldLoadContextWhenApplicationStarts` |
| 4 | Lombok 已引入但零使用 | `pom.xml` | 后续容易用 `@Data` 生成 DTO，与「DTO 用 record」冲突 | 保持不用；需要日志时才用 `@Slf4j` |
| 5 | `.idea/` 存在于工作目录 | `.idea/`（已被 `.gitignore:17` 忽略） | 无实际风险，但 `AGENTS.md` 禁止提交 IDE 配置 | 保持忽略，勿 `git add -f` |
| 6 | `pom.xml` 保留空的 `<url/>`、`<licenses>`、`<developers>`、`<scm>` | `pom.xml` | Initializr 为覆盖父 POM 而生成，无功能影响 | 不动（删掉反而会继承父 POM 的元数据） |
| 7 | 骨架两个类在闭合大括号前各有一个空行 | `ELibraryApplication.java:12`、`ELibraryApplicationTests.java:12` | 纯风格，与后续手写代码可能不一致 | 新代码不必模仿；不必专门改骨架 |
| 8 | 无 lint/format 配置 | 仓库根目录 | 风格靠人工与评审 | 接受；`AGENTS.md` 禁止为此引入工具 |

---

*Convention analysis: 2026-12-10*
