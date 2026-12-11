# Coding Conventions

**Analysis Date:** 2026-12-10
**Corrected:** 2026-12-11（原文描述的是实现前的约定；本文改为代码里实际执行的约定）

## 代码现状

v1 已交付：`src/main/java` 下 32 个类，`src/test` 下 19 个测试类 / 119 个用例。
下文的每一条都能在代码中找到对应实例；未落实的条目列在文末「未落实 / 有意不做」。

## Naming Patterns

**Files:**
- 一个 public 类型一个文件，文件名与类型名一致：`Book.java`、`LoanService.java`、`GlobalExceptionHandler.java`
- 测试类以被测对象命名并加 `Test` 后缀：`BookTest`、`LoanServiceTest`、`BookControllerTest`；
  跨层流程用场景名：`LibraryFlowIntegrationTest`、`BorrowConcurrencyTest`、`ArchitectureTest`

**Packages:**
- 全小写、单数、按业务能力划分：`com.example.elibrary.book`、`...loan`、`...common`
- 功能包内部再分 `web` / `application` / `domain` / `infrastructure`，**不留空层**
- `common` 按依赖方向切两半：`common.error`（`ErrorCode` + `LibraryException`，不依赖 Spring）与
  `common.web`（`GlobalExceptionHandler` + `PageResponse`）

**Classes:**
- 聚合根用领域名词，无后缀：`Book`、`Loan`
- 聚合内实体：`BookCopy`
- 仓储：接口 `BookRepository` / `LoanRepository`，内存实现 `InMemoryBookRepository` / `InMemoryLoanRepository`
- 应用服务：`BookQueryService`、`LoanService`
- 规则：`BorrowRule`（接口）、`LoanLimitRule`、`DuplicateBookRule`
- 响应：`*Response`（`BookSummaryResponse`、`BookDetailResponse`、`CopyResponse`、`BorrowResponse`、
  `LoanResponse`、`ActiveLoanResponse`、`ActiveLoansResponse`）
- 错误：`ErrorCode`、`LibraryException`（**只有一个异常类**，靠错误码区分；不建一码一异常）

**Methods / Fields:**
- 领域行为用动词：`lendCopy()`、`returnCopy(...)`、`markOnLoan()`、`markAvailable()`
- 查询用 `find*` / `count*` / `exists*`：`findActiveByMemberId`、`countMatching`
- 访问器是 record 风格的短名：`id()`、`title()`、`copyNo()`，不写 `getId()`
- 时间字段 `...At` 后缀；标识字段 `...Id` 后缀
- 测试方法名 `shouldXxxWhenYyy`：`shouldRejectSixthLoanWhenLimitReached`

**Types / Enums:** UPPER_SNAKE：`CopyStatus.AVAILABLE / ON_LOAN`、`LoanStatus.ACTIVE / RETURNED`；
错误码即对外契约：`BOOK_NOT_FOUND`、`LOAN_LIMIT_REACHED`、`VALIDATION_FAILED`。禁止魔法字符串。

**JSON / API 字段:** camelCase，与 record 组件名一致，不加 `@JsonProperty`：
`totalCopies`、`availableCopies`、`publishedYear`、`copyNo`、`dueAt`。错误体用 `code`、`detail`、
`timestamp`、`instance`。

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

代码里不应出现 `inventory`、`stock`、`checkout`、`borrowRecord`、`user`、`customer` 这些标识符。

## Code Style

**Formatting:**
- 无格式化工具：无 `.editorconfig`、无 Spotless/Checkstyle/PMD
- 事实标准：4 空格缩进、左大括号同行、`import` 分组、record 组件每行一个
- 不要为作业引入格式化/静态检查工具（AGENTS.md 禁止与任务无关的改动）

**Imports:**
- 显式导入，禁止 `*` 通配
- 分组顺序：`java.*` → 第三方（`org.springframework.*`、`jakarta.*`）→ 项目内 `com.example.elibrary.*`，
  组间一个空行（见 `LoanService.java`、`GlobalExceptionHandler.java`）
- 未使用的 import 必须删除

**Lombok:**
- 依赖仍在 `pom.xml` 且 annotation processor 已配置，但**生产代码零使用**（`grep lombok src/` 无结果）
- 不要用 `@Data`/`@Setter` 生成聚合访问器——会绕过 `Book.lendCopy()` 破坏不变式
- DTO 与值对象一律 `record`

## 依赖方向

```text
book.web / loan.web  ──►  book.application / loan.application  ──►  domain
        │                          │
        └──────────► common.web ───┴──► common.error（不依赖 Spring、不含 HttpStatus）
```

- `common.error` 不得 import `org.springframework.http.*`
- `common.web` 可以 import `common.error`，反向禁止
- Controller 不得直接依赖 Repository
- 已知的有意例外：`LoanService` 直接依赖 `BookRepository`（`docs/adr/0003`）
- 以上三条由 `ArchitectureTest`（ArchUnit）强制，违反即构建失败

## Error Handling

**分层策略：**

1. 领域/应用服务抛 `LibraryException(ErrorCode)`；异常**只带错误码**，不持有 `HttpStatus`
2. `ErrorCode` 是纯枚举：错误码 + 默认英文消息，零 Spring 依赖
3. `GlobalExceptionHandler` 的 `statusOf(ErrorCode)` 是唯一的「错误码 → 状态码」映射点，
   写成**穷尽 `switch`**（不写 `default`，漏映射编译失败）
4. 输出 RFC 9457 `ProblemDetail`，附加 `code` 与 `timestamp`；`instance` 是请求路径

**响应结构：**

```json
{
  "title": "Conflict",
  "status": 409,
  "detail": "All copies of this book are currently on loan",
  "instance": "/api/v1/books/{id}/loans",
  "code": "BOOK_NOT_AVAILABLE",
  "timestamp": "2026-12-11T03:45:30.406Z"
}
```

**必须遵守：**
- 绝不把堆栈或内部异常消息返回客户端；未预期异常兜底 500 `INTERNAL_ERROR`，堆栈只写日志
- `code` 是稳定契约，客户端靠它分支，不解析 `detail` 文案
- 缺 `X-Member-Id` → **400 `INVALID_MEMBER_ID`**，不是 401
- 「借阅存在但不属于你」→ **403 `LOAN_NOT_OWNED`**（对题目 400/404/409 清单的有意补充）
- 参数类型转换失败（非法 UUID、非数字分页参数）→ 400 `VALIDATION_FAILED`，带 `errors` 数组
- 分页越界 → 400 `VALIDATION_FAILED`，由 `BookQueryService` 拒绝，不钳制

## Logging

- 只有 `GlobalExceptionHandler` 声明 logger（SLF4J），且只在未预期异常路径 `log.error`
- 借阅/归还成功不打日志：临界区内不打日志是 ADR-0002 的约束
- 不要用 `System.out.println`；不要打印完整请求体或敏感信息

## Comments

- 标识符、注释、Javadoc 一律英文；文档（README/GLOSSARY/spec/issues/.planning）用中文
- 注释解释「为什么」：锁的覆盖范围、副本选取顺序、仓储为何交出副本、`Locale.ROOT` 的理由
- 类级 Javadoc 说明该类型在架构中的角色；公开方法 Javadoc 说明不变式与抛出的错误码
- 不要用注释代替领域方法：规则写进 `Book.lendCopy()`，而不是 Controller 里的注释 + `if`

## Function Design

**Size:** 无硬性行数限制，一个方法只做一件事。`LoanService.borrow` / `returnLoan` 是唯一较长的
方法，因为临界区必须完整可见。

**Parameters:**
- 规则所需事实用 `BorrowContext` record 承载，规则不碰仓储
- 时间从注入的 `Clock` 取，业务代码不调 `Instant.now()`

**Return Values:**
- 领域方法返回结果对象（`lendCopy()` 返回被借出的 `BookCopy`），业务拒绝抛异常而非返回 `null`
- 查询用 `Optional`（`findById`），集合查询返回空集合而非 `null`
- 不把领域对象交给 web 层直接序列化，必须经 DTO

## Module Design

**Exports:**
- 功能包对外是 `web` 的 Controller 与 `application` 的 Service；`domain` 与 `infrastructure` 不作为跨包入口
- 仓储接口是 `book` 包公开接口的一部分（ADR-0003 明确接受）

**Repositories:**
- 接口只声明实际用到的查询，不做通用 CRUD 面
- 实现用 `ConcurrentHashMap`，`@Component`（**不用 `@Repository`**：没有持久化异常要翻译）
- **`save` 存拷贝、查询返回拷贝**（ADR-0005）；改了聚合必须 `save`

## Concurrency

- 借阅与归还由 `LoanService` 持有的单个 `ReentrantLock` 串行化，覆盖：锁内读书目、会员规则、
  副本状态翻转、两个聚合的保存
- 不要在 `Book` 或 Repository 里另加锁；不要改用 `ConcurrentHashMap.compute`（ADR-0002 已否决）
- `try/finally` 解锁；临界区内不做 I/O、不打日志、不组装 DTO
- 只读查询（浏览、详情、在借列表）不加锁

## 实现时的检查清单

- [ ] 包放对了吗？按功能（`book`/`loan`）而非技术层
- [ ] 领域类有没有混进 Spring 注解或 `HttpStatus`？
- [ ] DTO 是 record 吗？有没有把领域对象直接序列化？
- [ ] 依赖是构造器注入 + `final` 吗？
- [ ] 状态是枚举吗？有没有魔法字符串？
- [ ] 用的是 `GLOSSARY.md` 的词吗？
- [ ] 新错误码是否同时加进 `ErrorCode`、`GlobalExceptionHandler.statusOf`、`README.md` 表格？
- [ ] 改了聚合后有没有 `save`？

## 未落实 / 有意不做

| 项 | 状态 | 说明 |
|---|---|---|
| `spring-boot-starter-validation` | 有意不做 | 无请求体；上限来自配置，注解绑不上；校验在应用服务 |
| Lombok 注解 | 未使用 | 依赖保留但生产代码零使用；DTO 用 record |
| Checkstyle / Spotless / JaCoCo | 有意不做 | 质量门禁是 `./mvnw test` |
| 一错误码一异常类 | 有意不做 | 只有 `LibraryException(ErrorCode)`，避免 9 个空壳类 |
| ADR `Status` 行 | 未完成 | 五个 ADR 仍无 `Status`（`INGEST-CONFLICTS.md` WARNING 2） |

---

*Convention analysis: 2026-12-10 · corrected: 2026-12-11*
