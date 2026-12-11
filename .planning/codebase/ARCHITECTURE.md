<!-- corrected: 2026-12-11 -->
# Architecture

**Analysis Date:** 2026-12-10
**Corrected:** 2026-12-11（按已交付代码重写；原文描述的是"代码未开始"时的目标态）

## 前提：v1 已交付

五个功能全部实现，`./mvnw test` 全绿：19 个测试类、119 个用例（116 个 `@Test` + 3 条 ArchUnit 规则）。
本文记录的是**实际代码**，不是计划。

| 层面 | 状态 | 权威来源 |
|---|---|---|
| 需求 | 已交付 | `README.md`、`spec/电子图书馆服务-20261210-1955.md` |
| 架构 | 已实现 | `src/main/java/com/example/elibrary/` |
| 决策 | 五条 ADR 均已在代码中落地 | `docs/adr/0001`–`0005` |

## System Overview

```text
                    HTTP/JSON  +  请求头 X-Member-Id
                                 │
┌────────────────────────────────▼─────────────────────────────────────┐
│ web 层（功能包内部）                                                  │
│  book/web/BookController        loan/web/LoanController              │
│  common/web/GlobalExceptionHandler（ErrorCode → HttpStatus，穷尽 switch）│
│  record DTO：BookSummary/BookDetail/Copy/Borrow/Loan/ActiveLoan(s)   │
└──────────┬───────────────────────────────────────┬───────────────────┘
           │ 调用应用服务                          │ 抛 LibraryException
┌──────────▼───────────────────────────────────────▼───────────────────┐
│ application 层                                                        │
│  book/application/BookQueryService（分页规整 + DTO 组装）             │
│  loan/application/LoanService（唯一 ReentrantLock，ADR-0002）         │
│  loan/application/BorrowRule + BorrowContext + 两个规则实现           │
└──────────┬───────────────────────────────────────┬───────────────────┘
           │                                           │
┌──────────▼──────────────────────────┐  ┌─────────────▼───────────────────┐
│ domain 层                            │  │ infrastructure 层                │
│  book/domain/Book（聚合根）          │  │  InMemoryBookRepository          │
│   └ BookCopy（实体，带状态）         │  │  InMemoryLoanRepository          │
│  book/domain/CopyStatus              │  │  BookSeeder（9 本种子书目）      │
│  loan/domain/Loan（聚合根）          │  │  （ConcurrentHashMap 支撑）      │
│  loan/domain/LoanStatus              │  │                                  │
│  common/error/ErrorCode（纯枚举）    │  │                                  │
│  无框架注解，只依赖 JDK              │  │                                  │
└──────────────────────────────────────┘  └──────────────────────────────────┘
```

`common` 按依赖方向切成两半：`common.error`（`ErrorCode` + `LibraryException`，不依赖 Spring/HTTP）与
`common.web`（`@RestControllerAdvice` + 状态码映射）。依赖只能 `common.web → common.error`，
`ArchitectureTest` 强制这一点。

## Component Responsibilities

| Component | Responsibility | File |
|---|---|---|
| `ELibraryApplication` | `@SpringBootApplication` + `@ConfigurationPropertiesScan` | `src/main/java/com/example/elibrary/ELibraryApplication.java` |
| `BookController` | 列表、详情；只做一行委托 | `book/web/BookController.java` |
| `LoanController` | 借阅、归还、我的在借 | `loan/web/LoanController.java` |
| `BookQueryService` | 分页默认值与上限、越界拒绝、DTO 组装、404 | `book/application/BookQueryService.java` |
| `LoanService` | 借阅/归还编排；持全局锁；会员规则；在借列表补书名 | `loan/application/LoanService.java` |
| `Book` | 聚合根：持有副本，`lendCopy()` / `returnCopy(copyId)`，派生计数 | `book/domain/Book.java` |
| `BookCopy` | 实体：`id`、`copyNo`、`status`；迁移方法包级可见 | `book/domain/BookCopy.java` |
| `Loan` | 聚合根：`create(...)` 由 `Clock` 推导 `dueAt`；`returnCopy(Instant)` | `loan/domain/Loan.java` |
| `BorrowRule` / `BorrowContext` | 只读前置条件；上下文一次收集，规则不做 I/O | `loan/application/` |
| `ErrorCode` / `LibraryException` | 错误码与默认消息；异常只携带错误码 | `common/error/` |
| `GlobalExceptionHandler` | 唯一把 `ErrorCode` 映射为状态码的地方；`ProblemDetail` | `common/web/GlobalExceptionHandler.java` |
| `InMemoryBookRepository` / `InMemoryLoanRepository` | `ConcurrentHashMap`；存取独立副本（ADR-0005） | `*/infrastructure/` |
| `BookSeeder` | `@Profile("!test")`，启动写 9 本书、每本 1–3 副本 | `book/infrastructure/BookSeeder.java` |

## Pattern Overview

**Overall:** Package-by-feature + 分层聚合（不是六边形/端口适配器，也不是按技术层分包）。

- 顶层按业务能力分包：`book`、`loan`、`common`；功能包内分 `web` / `application` / `domain` / `infrastructure`。
- `book` 拥有 `Book` + `BookCopy`；`loan` 拥有 `Loan`。
- 领域层是框架无关的普通类：无 Spring 注解、无 `HttpStatus`、只依赖 JDK。
- 错误是领域概念，状态码是 web 概念，只在 `GlobalExceptionHandler` 相遇。
- 构造器注入，字段 `final`，服务类 `final`；`Clock` 是 bean。
- 不可变值对象与 DTO 用 `record`；聚合用普通类，状态私有。
- Availability 永不存储，每次从副本集合派生（ADR-0001）。

## Layers

**web:** HTTP 适配——路径、状态码、`Location`、`X-Member-Id`、DTO。依赖 application 与 `common.web`。

**application:** 用例编排、锁边界、跨聚合规则、分页规整。依赖同包 domain、`BookRepository`
（ADR-0003 有意允许）、`LibraryProperties`、`Clock`。

**domain:** 不变式与状态迁移。只依赖 JDK（`Book`/`Loan` 引用 `common.error`，不引用 Spring）。

**infrastructure:** 内存存储与种子。依赖 domain 接口。

**common.error / common.web:** 横切。`common.web → common.error` 单向；两者都不依赖 `book`/`loan`。

## Data Flow

### 借阅（`POST /api/v1/books/{bookId}/loans`）

1. `LoanController` 取 `X-Member-Id`（`required = false`），交给 `LoanService.borrow`。
2. `LoanService.requireMemberId`：缺失/空白 → `INVALID_MEMBER_ID` → 400（在加锁前）。
3. **加锁**（`ReentrantLock`，ADR-0002）。
4. `books.findById`（**锁内**读）→ 不存在 `BOOK_NOT_FOUND` 404。
5. 构造 `BorrowContext`（在借数、是否已借同一书目），按顺序执行规则：
   `LoanLimitRule` → `LOAN_LIMIT_REACHED`；`DuplicateBookRule` → `DUPLICATE_ACTIVE_LOAN`（均 409）。
6. `book.lendCopy()`：挑 `copyNo` 最小的可借副本并翻转状态；无 → `BOOK_NOT_AVAILABLE` 409。
7. `Loan.create(book, copy, member, clock, loanPeriod)`：`borrowedAt = clock.instant()`，
   `dueAt = borrowedAt + period`。
8. `books.save(book)`、`loans.save(loan)`——**两个聚合都必须保存**（ADR-0005）。
9. 解锁；Controller 返回 201 + `Location: /api/v1/loans/{loanId}`。

### 归还（`POST /api/v1/loans/{loanId}/return`）

1. 取头、校验会员（同上）→ **加同一把锁**。
2. `loans.findById` → 404 `LOAN_NOT_FOUND`；`loan.memberId != borrower` → 403 `LOAN_NOT_OWNED`。
3. 先解析 `books.findById(loan.bookId())`（在变更前，避免书缺失却留下已关闭的借阅）→ 404。
4. `loan.returnCopy(clock.instant())`（二次归还 → 409 `LOAN_ALREADY_RETURNED`）；
   `book.returnCopy(loan.copyId())`。
5. 保存两个聚合，解锁，返回 200 + `LoanResponse`。

### 我的在借（`GET /api/v1/loans`）

1. 校验头；`loans.findActiveByMemberId`（仅 `ACTIVE`，`borrowedAt` 倒序、id 兜底）。
2. 逐条 `books.findById` 补 `title`/`author`（不冗余存储在 `Loan` 上）。
3. **不加锁**：只读，最坏情况是"刚好正在归还"的那条仍出现一次。

### 浏览与详情（`GET /api/v1/books`、`/books/{id}`）

1. `BookController` 原样传 `q`/`page`/`size` 给 `BookQueryService`。
2. `resolvePage`：`null`→0，负数→400 `VALIDATION_FAILED`；`resolveSize`：`null`→配置默认值，
   `<1` 或 `> max`→400（**不钳制**）。
3. 仓储 `search` 对 title/author/ISBN 做 `Locale.ROOT` 小写包含匹配，按 title（忽略大小写）+ id 全序排序。
4. 返回 `PageResponse{content, page, size, totalElements, totalPages}`。

**State Management:** 无状态 HTTP 层；唯一可变状态是两个 `ConcurrentHashMap`。借还的一致性由
`LoanService` 的单把锁提供；读路径不加锁。`Member` 不是实体。

## Key Abstractions

**`Book`（聚合根，ADR-0001）** — 对外只暴露派生读数与两个行为：

```java
public BookCopy lendCopy();      // 最小 copyNo 的可借副本 → ON_LOAN；无可借抛 BOOK_NOT_AVAILABLE
public void returnCopy(UUID copyId);  // 未知 copyId 抛 IllegalArgumentException（编程错误）
public int totalCopies();        // 派生
public int availableCopies();    // 派生
public Book copy();              // 深拷贝，仓储存取用
```

**`BookCopy`（实体）** — `id`、`copyNo`、`status`；`markOnLoan()` / `markAvailable()` 是包级可见，
只能由 `Book` 调用。

**`Loan`（独立聚合根）** — `create(book, copy, memberId, clock, loanPeriod)`；
`returnCopy(Instant now)` 同时改状态与 `returnedAt`；`copy()` 供仓储使用。

**`ErrorCode`（纯枚举）** — 只含码与默认消息，不 import Spring/HTTP。

**`GlobalExceptionHandler`** — 处理 `LibraryException`、`MethodArgumentTypeMismatchException`
（`/books/not-a-uuid`、`?page=abc` → 400 `VALIDATION_FAILED`，带 `errors` 数组）与兜底 `Exception`
（500 `INTERNAL_ERROR`，堆栈只进日志）。响应形状：

```json
{
  "title": "Conflict", "status": 409,
  "detail": "All copies of this book are currently on loan",
  "instance": "/api/v1/books/{id}/loans",
  "code": "BOOK_NOT_AVAILABLE",
  "timestamp": "2026-12-11T03:45:30.406Z"
}
```

**Repository（接口 + 内存实现）** — 只声明用到的查询：`BookRepository.findById/search/countMatching/save`，
`LoanRepository.findById/findActiveByMemberId/countActiveByMemberId/existsActiveByMemberIdAndBookId/save`。
`save` 存拷贝、读返回拷贝（ADR-0005）。

**`Clock`（可测时间源）** — `ClockConfig` 提供 `Clock.systemUTC()`；`LoanService` 构造器注入。

## Entry Points

**应用启动:** `ELibraryApplication.main` → `./mvnw spring-boot:run` 或 `java -jar`。

**HTTP 端点（全部已实现，前缀 `/api/v1`）:**

| 方法 | 路径 | 入口 | 成功 |
|---|---|---|---|
| GET | `/api/v1/books?page&size&q` | `BookController` | 200 |
| GET | `/api/v1/books/{bookId}` | `BookController` | 200 |
| POST | `/api/v1/books/{bookId}/loans` | `LoanController` | 201 + `Location` |
| POST | `/api/v1/loans/{loanId}/return` | `LoanController` | 200 |
| GET | `/api/v1/loans` | `LoanController` | 200 |

**全局异常入口:** `GlobalExceptionHandler`（`@RestControllerAdvice`）。

**种子数据入口:** `BookSeeder`（`ApplicationRunner`，`@Profile("!test")`，已有数据则跳过）。

## Architectural Constraints

- **线程模型:** Spring MVC Servlet 线程池；无异步、无响应式。
- **借阅/归还全局串行:** `LoanService` 的唯一 `ReentrantLock`；锁内只做校验、状态变更与保存。
- **全局可变状态:** 两个内存仓储；重启即回到种子数据（有意）。
- **无持久化:** 无数据库/JPA/Redis/MQ。MySQL 表结构已建模未接入（`db/migration/V1__init.sql`）。
- **无认证:** 身份 = 非空 `X-Member-Id`，不校验存在性。
- **包依赖方向:** `common.web → common.error`；`loan → book` 单向，`book` 不得反向依赖 `loan`。
- **领域层零框架:** `domain/` 与 `common/error/` 不允许 Spring 注解或 `HttpStatus`。
- **配置不是常量:** `library.loan.max-active`、`library.loan.period`、`library.page.*` 只在 properties 里。
- **逾期不参与判定:** `dueAt` 仅记录与展示。

## Anti-Patterns

### 把可借数量存成字段
成为与 Loan 并存的第二份真相。只存副本状态，计数派生（ADR-0001）。

### 让领域异常携带 HTTP 状态码
`common.error → common.web` 反向依赖。异常只带 `ErrorCode`，映射只在 `GlobalExceptionHandler`。

### 用 `BookService` 中转借阅所需的聚合行为
ADR-0003 已否掉。`LoanService` 直接依赖 `BookRepository`，不要"顺手修正"。

### 按书加锁或 `ConcurrentHashMap.compute`
会员规则跨书，单个 key 覆盖不了；按书锁需要第二把锁与加锁顺序（ADR-0002）。

### 直接序列化领域对象
每个端点用专用 record DTO（`BookSummaryResponse` / `BookDetailResponse` / `BorrowResponse` /
`LoanResponse` / `ActiveLoanResponse`）。

### 把业务规则写在 Controller 里
规则落在 `Book`（副本级）与 `LoanService`（跨聚合、锁内）。

### 静默钳制越界分页参数
`size=1000` 必须 400 `VALIDATION_FAILED`，在 `BookQueryService.resolveSize` 拒绝。

### 在 `save` 之外依赖对象引用
仓储交出独立副本；不 `save` 的改动不存在。不要为了"方便"让仓储返回活对象（ADR-0005）。

## Error Handling

**Strategy:** 领域抛 `LibraryException(ErrorCode)`，web 层集中翻译为 `ProblemDetail`。

- 状态码映射是 `GlobalExceptionHandler.statusOf` 里的**穷尽 `switch`**，无 `default`；新增错误码漏映射即编译失败。
- 类型转换失败（非法 UUID、非数字分页参数）→ 400 `VALIDATION_FAILED` + `errors`。
- 未预期异常 → 500 `INTERNAL_ERROR`，堆栈只写日志。
- 错误码全表（9 个）：

| code | 状态码 | 含义 |
|---|---|---|
| `BOOK_NOT_FOUND` | 404 | 书目不存在 |
| `LOAN_NOT_FOUND` | 404 | 借阅记录不存在 |
| `BOOK_NOT_AVAILABLE` | 409 | 所有副本已借出 |
| `LOAN_LIMIT_REACHED` | 409 | 达到在借上限（默认 5 本） |
| `DUPLICATE_ACTIVE_LOAN` | 409 | 同一书目已有未归还借阅 |
| `LOAN_ALREADY_RETURNED` | 409 | 该借阅已归还 |
| `LOAN_NOT_OWNED` | 403 | 借阅不属于当前会员 |
| `INVALID_MEMBER_ID` | 400 | 缺少或为空的 `X-Member-Id` |
| `VALIDATION_FAILED` | 400 | 请求参数校验失败 |

## Cross-Cutting Concerns

**Logging:** 使用 Spring Boot 默认 Logback；只在 `GlobalExceptionHandler` 记录未预期异常。

**Validation:** **没有** `spring-boot-starter-validation`。校验集中在 `BookQueryService` 与
`LoanService.requireMemberId`；理由（无请求体、上限来自配置）写在 README「设计取舍」。

**Authentication:** 无。`X-Member-Id` 非空即有效；缺失 → 400 而非 401。

## 已知的有意偏离

| 项 | 偏离内容 | 依据 |
|---|---|---|
| 跨包访问 | `LoanService` 直接依赖 `BookRepository` | ADR-0003 |
| 仓储语义 | 存取独立副本，改动必须显式 `save` | ADR-0005 |
| 校验依赖 | 不引入 Bean Validation，校验写在应用服务 | README「设计取舍」 |
| 403 | 超出题目建议的 400/404/409 | README「设计取舍」 |

---

*Architecture analysis: 2026-12-10 · corrected: 2026-12-11*
