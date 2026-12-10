<!-- refreshed: 2026-12-10 -->
# Architecture

**Analysis Date:** 2026-12-10

## 关键前提：当前代码只有骨架

仓库的**架构契约**已经完整写下，但**实现尚未开始**。三者需要区分清楚：

| 层面 | 状态 | 权威来源 |
|---|---|---|
| 需求 | 已定稿 | `Backend_Take_Home_E_Library_Service Chinese(6).docx` |
| 架构契约（目标态） | 已定稿，非常详细 | `spec/电子图书馆服务-20261210-1955.md`、`README.md`、`docs/adr/0001-0003`、`GLOSSARY.md` |
| 代码（当前态） | 只有 Spring Boot 骨架，**零业务代码** | `src/main/java/com/example/elibrary/ELibraryApplication.java` |

`src/main/java` 下实际只有 2 个 Java 文件（1 个 `@SpringBootApplication` + 1 个 context-load 测试），
`src/main/resources/application.properties` 只有一行 `spring.application.name=ELibrary`。`git log` 为空，
所有文件都处于 staged 但未提交状态。

因此本文档有两个用途：**记录当前真实结构**（避免下游误以为已有实现），并**把 spec/README/ADR 中的
目标架构落成可执行的蓝图**（下游 `/gsd-plan-phase` 与 `/gsd-execute-phase` 据此建包、放文件）。
凡是尚未存在的路径，均标注「计划」。

## System Overview

### 当前态（实际代码）

```text
┌──────────────────────────────────────────────────────────┐
│  Spring Boot 应用上下文（当前全部内容）                   │
├──────────────────────────────────────────────────────────┤
│  ELibraryApplication  @SpringBootApplication              │
│  `src/main/java/com/example/elibrary/ELibraryApplication.java` │
│  src/main/resources/application.properties（仅 application.name）│
└──────────────────────┬───────────────────────────────────┘
                       │ 没有 Controller / Service / Repository / 领域模型
                       ▼
              无 HTTP 端点，无领域模型，无种子数据
```

### 目标态（spec + README + ADR 已固定的分层）

```text
                        HTTP/JSON  +  请求头 X-Member-Id
                                     │
┌────────────────────────────────────▼─────────────────────────────────────┐
│ web 层（功能包内部）                                                      │
│  `book/web/BookController`          `loan/web/LoanController`            │
│  `common/web/GlobalExceptionHandler`  ← ErrorCode → HttpStatus 私有映射表 │
│  DTO（record）：请求参数 + 响应体，绝不直接序列化领域对象                  │
└──────────┬───────────────────────────────────────────┬───────────────────┘
           │ 调用应用服务（传基本类型 + DTO）           │ 抛领域异常
┌──────────▼───────────────────────────────────────────▼───────────────────┐
│ application 层                                                            │
│  `book/application/BookService`      `loan/application/LoanService`      │
│                                      └ 持有唯一 ReentrantLock（ADR-0002） │
└──────────┬───────────────────────────────────────────┬───────────────────┘
           │                                           │
┌──────────▼──────────────────────────┐  ┌─────────────▼───────────────────┐
│ domain 层                            │  │ infrastructure 层                │
│  `book/domain/Book`（聚合根）        │  │  `InMemoryBookRepository`        │
│   └ `BookCopy`（实体，带状态）       │  │  `InMemoryLoanRepository`        │
│  `loan/domain/Loan`（聚合根）        │  │  （ConcurrentHashMap 支撑）      │
│   └ `LoanStatus`（ACTIVE/RETURNED）  │  │  `BookSeeder`（启动载入 8–10 本）│
│  `common/error/ErrorCode`（纯枚举）  │  │                                  │
│  无框架注解，只依赖 java.time        │  │                                  │
└──────────────────────────────────────┘  └──────────────────────────────────┘
```

关键：`common` 被**按依赖方向切成两半**——`common.error`（`ErrorCode` + 领域异常基类，不依赖 Spring、
不引用 HTTP 类型）与 `common.web`（`@RestControllerAdvice` + 状态码映射表）。依赖只能
`common.web → common.error`，反向禁止。这是「领域不知道 HTTP」在包结构上的落点。

## Component Responsibilities

| Component | Responsibility | File |
|---|---|---|
| 应用入口 | 启动 Spring 上下文 | `src/main/java/com/example/elibrary/ELibraryApplication.java`（**已存在**） |
| 应用配置 | 应用名；计划追加 `library.loan.max-active`、`library.loan.period` | `src/main/resources/application.properties`（**已存在，但缺少上述两项**） |
| `BookController` | 书目列表、详情；借阅入口 `POST /books/{id}/loans` | `src/main/java/com/example/elibrary/book/web/BookController.java`（计划） |
| `LoanController` | 我的在借列表、归还 `POST /loans/{id}/return` | `src/main/java/com/example/elibrary/loan/web/LoanController.java`（计划） |
| `BookService` | 分页 + 关键字过滤、详情组装、种子查询 | `src/main/java/com/example/elibrary/book/application/BookService.java`（计划） |
| `LoanService` | 借阅/归还编排；持有全局 `ReentrantLock`；按会员的三条不变式 | `src/main/java/com/example/elibrary/loan/application/LoanService.java`（计划） |
| `Book` | 聚合根：持有 `BookCopy[]`，派生 `totalCopies`/`availableCopies`，提供 `lendCopy()` / `returnCopy(copyId)` | `src/main/java/com/example/elibrary/book/domain/Book.java`（计划） |
| `BookCopy` | 实体：`copyId`、`copyNo`、`status: AVAILABLE/ON_LOAN` | `src/main/java/com/example/elibrary/book/domain/BookCopy.java`（计划） |
| `Loan` | 聚合根：借阅事实；`return()` 同时写 `returnedAt` 与 `status`，拒绝二次归还 | `src/main/java/com/example/elibrary/loan/domain/Loan.java`（计划） |
| `ErrorCode` | 纯枚举：错误码 + 默认消息；不含 `HttpStatus`、不依赖 Spring | `src/main/java/com/example/elibrary/common/error/ErrorCode.java`（计划） |
| `GlobalExceptionHandler` | 唯一把 `ErrorCode` 映射为 HTTP 状态的地方；输出 RFC 9457 `ProblemDetail` + `code` + `timestamp` | `src/main/java/com/example/elibrary/common/web/GlobalExceptionHandler.java`（计划） |
| `BookRepository` / `InMemoryBookRepository` | 书目存取；接口只声明功能真正需要的查询 | `book/infrastructure/`（计划） |
| `LoanRepository` / `InMemoryLoanRepository` | 借阅存取 + 按会员/书目的查询 | `loan/infrastructure/`（计划） |
| `BookSeeder` | 非测试环境启动时载入 8–10 本书、每本 1–3 副本、不预置借阅 | `book/infrastructure/BookSeeder.java`（计划） |

## Pattern Overview

**Overall:** Package-by-feature + 分层聚合（不是六边形/端口适配器，也不是按技术层分包）。

**Key Characteristics:**
- 顶层按**业务能力**分包：`book`、`loan`、`common`；每个功能包内部再分 `web` / `application` / `domain` / `infrastructure`。
- 每个功能包是**一个聚合的边界**：`book` 拥有 `Book` + `BookCopy`，`loan` 拥有 `Loan`。
- 领域层是**框架无关的 POJO**：无 Spring 注解、无 `HttpStatus`、只依赖 `java.time`。
- 错误是**领域概念**，状态码是**web 概念**，两者只在 `GlobalExceptionHandler` 相遇。
- 依赖注入一律**构造器注入**，字段 `final`；`Clock` 作为 bean 注入，使借期规则可测。
- 值对象与 DTO 用 `record`；领域实体用普通类。
- 状态用枚举（`LoanStatus.ACTIVE/RETURNED`、副本 `AVAILABLE/ON_LOAN`），不用魔法字符串。
- 可借性（Availability）**永不存储**，每次从副本集合派生（ADR-0001）。

## Layers

**web（每个功能包内）:**
- Purpose: HTTP 协议适配——路径、状态码、`Location` 头、请求头解析、DTO 校验
- Location: `src/main/java/com/example/elibrary/{book,loan}/web/`、`src/main/java/com/example/elibrary/common/web/`
- Contains: `@RestController`、请求/响应 record、`@RestControllerAdvice`
- Depends on: application 层、`common.error`（只读 `ErrorCode`）
- Used by: Spring MVC 前端控制器

**application:**
- Purpose: 用例编排、事务边界（此处即锁边界）、跨聚合规则
- Location: `src/main/java/com/example/elibrary/{book,loan}/application/`
- Contains: `@Service` 类，构造器注入仓储与 `Clock`
- Depends on: 同包的 domain、`book` 包的 `BookRepository`（ADR-0003 有意允许）、`common.error`
- Used by: web 层、测试

**domain:**
- Purpose: 不变式与业务规则的家
- Location: `src/main/java/com/example/elibrary/{book,loan}/domain/`
- Contains: 聚合根、实体、枚举、领域异常
- Depends on: 仅 JDK（`java.time`、`java.util`）
- Used by: application 层、infrastructure 层（仅作为被存取的类型）

**infrastructure:**
- Purpose: 内存存储实现、种子数据
- Location: `src/main/java/com/example/elibrary/{book,loan}/infrastructure/`
- Contains: 仓储接口的内存实现、`BookSeeder`
- Depends on: 同包 domain
- Used by: application 层（通过接口）

**common.error / common.web:**
- Purpose: 横切——统一错误契约与其 HTTP 投影
- Location: `src/main/java/com/example/elibrary/common/error/`、`.../common/web/`
- Contains: `ErrorCode`、领域异常基类；`GlobalExceptionHandler`、`Map<ErrorCode, HttpStatus>` 私有映射表
- Depends on: `common.web → common.error`（单向）；两者都不依赖 `book`/`loan`
- Used by: 所有功能包

## Data Flow

### 借阅路径（`POST /api/v1/books/{bookId}/loans`，最复杂的一条）

1. 请求带 `X-Member-Id` 到达 `BookController`（计划 `book/web/BookController.java`）。请求无 body。
2. Controller 解析会员标识；缺失或空白 → `INVALID_MEMBER_ID` → **400**（不是 401：此处没有可"未授权"的认证方案）。
3. 调用 `LoanService.borrow(bookId, memberId)`（计划 `loan/application/LoanService.java`）。
4. `LoanService` **获取全局 `ReentrantLock`**——临界区覆盖后续全部步骤（ADR-0002）。
5. `BookRepository.findById(bookId)`；不存在 → `BOOK_NOT_FOUND` → **404**。
6. 按会员校验两条跨书不变式：在借数 ≥ `library.loan.max-active`（默认 5）→ `LOAN_LIMIT_REACHED`；
   该会员对该 `bookId` 已有 ACTIVE 借阅 → `DUPLICATE_ACTIVE_LOAN`（均 **409**）。
7. `book.lendCopy()`：挑出 `copyNo` 最小的 `AVAILABLE` 副本并翻转为 `ON_LOAN`，返回该副本；
   无可借 → `BOOK_NOT_AVAILABLE` → **409**。
8. 构造 `Loan`：`borrowedAt = clock.instant()`，`dueAt = borrowedAt + library.loan.period`（默认 14 天），
   `status = ACTIVE`；`LoanRepository.save(loan)`。
9. 释放锁，返回借阅 DTO。
10. Controller 返回 **201** + `Location: /api/v1/loans/{loanId}`，响应体含 `loanId/bookId/copyId/copyNo/borrowedAt/dueAt`。

> 顺序注意：spec 未固定第 6 步与第 7 步的先后（即"上限已满"与"已借光"同时成立时返回哪个码）。
> 实现时必须选定一个顺序并让测试固定它，否则错误码不可预测。

### 归还路径（`POST /api/v1/loans/{loanId}/return`）

1. `LoanController` 解析 `X-Member-Id`（缺失 → 400 `INVALID_MEMBER_ID`）。
2. `LoanService.returnLoan(loanId, memberId)`，同样在**同一把锁**内执行。
3. `LoanRepository.findById`；不存在 → `LOAN_NOT_FOUND` → 404。
4. `loan.memberId != memberId` → `LOAN_NOT_OWNED` → **403**（对题目 400/404/409 清单的有意补充）。
5. `loan.return()`：`ACTIVE → RETURNED` 并写 `returnedAt`；已是 RETURNED → `LOAN_ALREADY_RETURNED` → 409。
6. `BookRepository.findById(loan.bookId).returnCopy(loan.copyId)` → 副本翻回 `AVAILABLE`，立即可被下一位读者借到。
7. 返回 **200** + 更新后的借阅。

### 在借列表（`GET /api/v1/loans`）

1. `LoanController` 解析 `X-Member-Id`。
2. `LoanService.listActive(memberId)` → `LoanRepository.findActiveByMember(memberId)`（仅 `ACTIVE`）。
3. **读取时**用 `BookRepository` 补书名与作者——不在 `Loan` 上冗余存储（避免第二份真相）。
4. 按 `borrowedAt` 倒序（不依赖 ID 顺序；UUID 无时间序，见 README 取舍）。
5. 已归还的记录自然从列表中消失。

### 浏览路径（`GET /api/v1/books?page&size&q`）

1. `BookController` 接收 `page`（默认 0）、`size`（默认 20、上限 100）、可选 `q`；越界 → `VALIDATION_FAILED` → 400（**拒绝而非静默钳制**）。
2. `BookService.search(page, size, q)`：对 `title`/`author`/`isbn` 做不区分大小写的包含匹配。
3. 偏移分页，包成对象而非裸数组：`{content, page, size, totalElements, totalPages}`，便于日后加字段不破坏客户端。
4. 每项含 `totalCopies`/`availableCopies`，均由副本集合**派生**。

**State Management:**
- 无状态 HTTP 层；唯一可变状态是 `ConcurrentHashMap` 支撑的两个仓储。
- 借阅/归还的一致性由 `LoanService` 持有的单个 `ReentrantLock` 提供；读路径（浏览、详情、在借列表）不加锁。
- `Member` 不是实体，只是请求头里的一个字符串；没有任何会话或缓存。

## Key Abstractions

**`Book`（聚合根，ADR-0001）:**
- Purpose: 一本书目及其副本集合；"不超借"这条不变式的守卫
- 计划路径: `src/main/java/com/example/elibrary/book/domain/Book.java`
- Pattern: 聚合根 + 内部实体。对外只暴露派生读数与两个行为：

```java
// 目标契约（来自 spec/README，非现有代码）
public BookCopy lendCopy();              // 返回 copyNo 最小的 AVAILABLE 副本并翻转状态；无可借抛 BOOK_NOT_AVAILABLE
public void returnCopy(String copyId);   // 翻回 AVAILABLE
public int totalCopies();                // 派生，不存字段
public int availableCopies();            // 派生，不存字段
```

**`BookCopy`（实体）:**
- Purpose: 真正被借出的东西；让"哪一本在外面"可回答
- 计划路径: `src/main/java/com/example/elibrary/book/domain/BookCopy.java`
- Pattern: 身份 + 序号（`copyNo`）+ 可变状态。`copyNo` 使副本选取确定、便于断言。

**`Loan`（独立聚合根）:**
- Purpose: 借阅行为的历史事实
- 计划路径: `src/main/java/com/example/elibrary/loan/domain/Loan.java`
- Pattern: 状态机，唯一合法迁移封装在一个方法里：

```java
public void returnLoan(Instant returnedAt); // ACTIVE → RETURNED，同时写 returnedAt；已 RETURNED 抛 LOAN_ALREADY_RETURNED
```

**`ErrorCode`（纯枚举，错误的唯一词汇表）:**
- Purpose: 领域与 web 之间的稳定契约；机器可读、与 HTTP 解耦
- 计划路径: `src/main/java/com/example/elibrary/common/error/ErrorCode.java`
- Pattern: 枚举只含码与默认消息，**不 import `HttpStatus`、不 import Spring**。领域异常只携带它，
  因此领域包在编译期就无法表达状态码。

**`GlobalExceptionHandler`（唯一的协议翻译层）:**
- Purpose: 把领域异常、校验失败、缺头等统一投影为 `ProblemDetail`
- 计划路径: `src/main/java/com/example/elibrary/common/web/GlobalExceptionHandler.java`
- Pattern: `@RestControllerAdvice` 内一张私有 `Map<ErrorCode, HttpStatus>`，不外泄为公共 API。
  响应形状（README 已对外承诺，测试须锁定）：

```json
{
  "type": "about:blank", "title": "Conflict", "status": 409,
  "detail": "All copies of this book are currently on loan",
  "instance": "/api/v1/books/{id}/loans",
  "code": "BOOK_NOT_AVAILABLE",
  "timestamp": "2026-12-10T11:20:31.442Z"
}
```

**Repository（接口 + 内存实现）:**
- Purpose: 隔离存储细节；接口只声明功能真正需要的查询，不做通用 CRUD 面
- 计划路径: `book/infrastructure/`、`loan/infrastructure/`
- Pattern: `interface BookRepository { Optional<Book> findById(String id); List<Book> findAll(); }` 之类的窄接口，
  实现类用 `ConcurrentHashMap`。

**`Clock`（可测的时间源）:**
- Purpose: 让"借期 14 天"这条规则在测试里可断言
- Pattern: 以 bean 注入 `LoanService`，生产用 `Clock.systemUTC()`，测试用 `Clock.fixed(...)`。

## Entry Points

**应用启动:**
- Location: `src/main/java/com/example/elibrary/ELibraryApplication.java`（**已存在**）
- Triggers: `./mvnw spring-boot:run`、打包后的 `java -jar`
- Responsibilities: 仅 `SpringApplication.run`；不承载任何业务逻辑

**HTTP 端点（全部计划，均以 `/api/v1` 为前缀）:**

| 方法 | 路径 | 入口类 | 成功 |
|---|---|---|---|
| GET | `/api/v1/books?page&size&q` | `BookController` | 200 |
| GET | `/api/v1/books/{bookId}` | `BookController` | 200 |
| POST | `/api/v1/books/{bookId}/loans` | `BookController` → `LoanService` | 201 + `Location` |
| POST | `/api/v1/loans/{loanId}/return` | `LoanController` | 200 |
| GET | `/api/v1/loans` | `LoanController` | 200 |

**全局异常入口:**
- Location: `src/main/java/com/example/elibrary/common/web/GlobalExceptionHandler.java`（计划）
- Triggers: 任何 Controller 抛出的领域异常、`MethodArgumentNotValidException`、缺头
- Responsibilities: 错误码 → 状态码映射、`ProblemDetail` 组装、**绝不泄漏堆栈或内部异常消息**

**种子数据入口:**
- Location: `src/main/java/com/example/elibrary/book/infrastructure/BookSeeder.java`（计划）
- Triggers: 应用启动（非测试 profile）
- Responsibilities: 载入 8–10 本真实书目、每本 1–3 副本、其中至少一本 `category` 为期刊；**不预置借阅**

## Architectural Constraints

- **线程模型:** Spring MVC 的 Servlet 线程池并发处理请求；应用层无异步、无响应式。
- **借阅/归还全局串行:** `LoanService` 持有**唯一一把** `ReentrantLock`，临界区覆盖副本状态变更、借阅写入与按会员的规则校验。
  这不是实现细节而是 ADR-0002 的决定：按书加锁挡不住"每人 5 本"这类跨书规则；`ConcurrentHashMap.compute`
  只能原子化单个 key，而一次借阅同时要动 `Book`、`Loan` 存储与会员规则。全局锁从结构上不可能死锁。
- **全局可变状态:** 两个内存仓储（`ConcurrentHashMap`）。重启即回到种子数据——这是有意的范围控制，不是缺陷。
- **无持久化:** 不引入数据库 / JPA / Redis / 消息队列。唯一的存储是进程内存。
- **无认证:** 身份 = 请求头 `X-Member-Id` 的非空字符串；不校验存在性（没有 Member 实体）。
- **无循环依赖（包级）:** `common.web → common.error` 单向；`book` 与 `loan` 之间只有 `loan → book`
  一个方向（ADR-0003），`book` **不得**反向依赖 `loan`。
- **领域层零框架:** `domain/` 与 `common/error/` 下不允许出现 Spring 注解或 `HttpStatus`。
- **配置不是常量:** `library.loan.max-active`、`library.loan.period` 必须可配置；硬编码数字视为违反 spec。
- **逾期不参与判定:** `dueAt` 仅记录与展示；无逾期状态、无罚金、无定时任务。逾期的副本仍在借阅人手上，因此本来就不计入可借数。

## Anti-Patterns

### 把可借数量存成字段

**What happens:** 在 `Book` 上放 `int availableCopies` 并随借还 `++`/`--`。
**Why it's wrong:** 它成为与 `Loan` 记录并存的第二份真相，任何一条路径漏改就会超借或"有书借不出"。
ADR-0001 明确否掉了这条路。
**Do this instead:** 只存副本状态，`totalCopies()` / `availableCopies()` 每次从副本集合数出来
（`book/domain/Book.java`）。

### 让领域异常携带 HTTP 状态码

**What happens:** `class BookNotAvailableException extends RuntimeException { HttpStatus status = CONFLICT; }`。
**Why it's wrong:** 领域包在编译期就依赖了 web 协议，`common.error → common.web` 反向依赖出现，
领域无法脱离 Spring 测试，题目考察的"领域与 HTTP 解耦"直接失分。
**Do this instead:** 领域异常只携带 `ErrorCode`；状态码只存在于
`common/web/GlobalExceptionHandler` 的私有映射表里。

### 用 `BookService` 中转借阅所需的聚合行为

**What happens:** `LoanService` 调 `BookService.lendCopy(bookId)`，为此在 `BookService` 上新增一个
只被别的包使用的方法。
**Why it's wrong:** ADR-0003 已评估并否掉：它会让 `BookService` 长出为他人存在的方法；端口 + 适配器
在只有两个功能包的代码库里是多余仪式。
**Do this instead:** `LoanService` 直接依赖 `BookRepository` 并调用 `Book.lendCopy()`。不要"顺手修正"
这条偏离——它是有记录的决策。

### 按书加锁或 `ConcurrentHashMap.compute`

**What happens:** 为提升并发，把全局锁换成 `map.compute(bookId, ...)` 或每书一把锁。
**Why it's wrong:** 一次借阅同时改 `Book`、`Loan` 存储和按会员的计数，没有任何单个 key 能覆盖；
换成按书锁后"每人 5 本"需要第二把锁并规定加锁顺序，否则死锁。这是 ADR-0002 的备选方案，已被否。
**Do this instead:** 保留 `LoanService` 里的单把 `ReentrantLock`；若真要提升吞吐，正确方向是把不变式
下沉到数据库（超出本题范围）。

### 直接序列化领域对象

**What happens:** Controller 直接返回 `Book` / `Loan`。
**Why it's wrong:** 领域内部结构（副本集合、`returnedAt` 的可空性）变成对外 API 契约，任何领域重构都是
破坏性变更；还会泄漏不该暴露的字段。
**Do this instead:** 每个端点用专用 record（`BookSummaryResponse` / `BookDetailResponse` / `LoanResponse`），
在 web 层或 application 层组装。

### 把业务规则写在 Controller 里

**What happens:** 在 `BookController` 里判断"这本书还有没有副本"、"该会员借了几本"。
**Why it's wrong:** 规则无法被领域单测覆盖，换一个入口（种子、未来的管理接口）就要复制一遍；
题目明确把"规则是否真的落在模型里"作为评分点。
**Do this instead:** 不变式放进 `Book`（副本级）与 `LoanService`（跨聚合、锁内）。

### 静默钳制越界分页参数

**What happens:** `size=1000` 时悄悄改成 100 并返回 200。
**Why it's wrong:** 客户端无法发现自己传错了，spec 的用户故事 24 明确要求"拒绝而不是静默钳制"。
**Do this instead:** `@Max(100)` 之类约束 → `VALIDATION_FAILED` → 400。

### 为空层而建目录

**What happens:** 建 `book/application/` 却没有任何类，或为"以后可能"加 `book/api/`、`book/spi/`。
**Why it's wrong:** 空目录让包结构说谎，读者会以为有实现；AGENTS.md 明确"不要为空目录而分层"。
**Do this instead:** 只在实际放入第一个类时创建该层目录。

## Error Handling

**Strategy:** 领域抛异常携带 `ErrorCode`，web 层集中翻译为 RFC 9457 `ProblemDetail`。一条链路，一个出口。

**Patterns:**
- 领域异常（`BookNotAvailableException`、`LoanLimitReachedException`、`DuplicateActiveLoanException`、
  `LoanAlreadyReturnedException`、`LoanNotOwnedException`、`BookNotFoundException`、`LoanNotFoundException`）
  继承 `common/error` 下的基类，只携带 `ErrorCode`。
- `GlobalExceptionHandler` 内一张私有 `Map<ErrorCode, HttpStatus>` 完成映射；这是唯一的映射位置。
- 请求校验失败（`@Valid`）→ `VALIDATION_FAILED` → 400；缺/空 `X-Member-Id` → `INVALID_MEMBER_ID` → 400。
- 堆栈与内部异常消息**绝不**进入响应体；未预期异常返回 500 且不暴露细节。
- 错误码全表（README 已对外承诺，共 9 个）：

| code | 状态码 | 含义 |
|---|---|---|
| `BOOK_NOT_FOUND` | 404 | 书目不存在 |
| `LOAN_NOT_FOUND` | 404 | 借阅记录不存在 |
| `BOOK_NOT_AVAILABLE` | 409 | 该书所有副本均已借出 |
| `LOAN_LIMIT_REACHED` | 409 | 达到在借上限（默认 5 本） |
| `DUPLICATE_ACTIVE_LOAN` | 409 | 同一书目已有未归还的借阅 |
| `LOAN_ALREADY_RETURNED` | 409 | 该借阅已归还 |
| `LOAN_NOT_OWNED` | 403 | 该借阅不属于当前会员 |
| `INVALID_MEMBER_ID` | 400 | 缺少或为空的 `X-Member-Id` |
| `VALIDATION_FAILED` | 400 | 请求参数校验失败 |

## Cross-Cutting Concerns

**Logging:** 未定制。使用 Spring Boot 默认的 Logback 配置（`application.properties` 中无 logging 项）。
不引入结构化日志或 MDC——本题无此评估点。

**Validation:** 计划用 `spring-boot-starter-validation` + DTO 上的 `@Valid` 约束（分页范围、`q` 长度），
失败统一由 `GlobalExceptionHandler` 映射为 `VALIDATION_FAILED`。
**注意：该依赖尚未加入 `pom.xml`**（README/spec 已声明要加），见下方偏离清单。

**Authentication:** 无。`X-Member-Id` 请求头即身份，非空即有效；无 Spring Security、无会话、无 token。

## 文档与实现的偏离清单（供下游规划使用）

下表是「契约说了、代码没有」或「AGENTS.md 说了、契约改了」的全部已知差异。**左列是权威**，
因为 spec/README/ADR 是比 AGENTS.md 更新、更细的决策记录。

| 项 | 契约（spec/README/ADR） | 实际代码 / AGENTS.md | 处置 |
|---|---|---|---|
| 业务实现 | 五个端点 + 两个聚合 + 统一错误处理 | 零业务代码，仅 `ELibraryApplication` | 待实现，是本里程碑主体 |
| `spring-boot-starter-validation` | README/spec 声明为唯一新增依赖 | `pom.xml` 中**没有** | 实现前需加入 `pom.xml` |
| 配置项 | `library.loan.max-active`、`library.loan.period` | `application.properties` 只有 `spring.application.name` | 实现时补两项 |
| 种子数据 | 8–10 本书、每本 1–3 副本、含一本期刊分类、无预置借阅 | 无 seeder 类 | 待实现 |
| 测试 | 领域单测 / 服务单测 / `@WebMvcTest` / `@SpringBootTest` 端到端 / 并发测试 | 只有 `contextLoads()` | 待实现 |
| `common` 内部结构 | 切分为 `common.error`（无 Spring）与 `common.web`（含映射表） | AGENTS.md 只写了扁平的 `common/` | 以 spec 的两半结构为准 |
| 跨包访问 | `LoanService` 直接依赖 `BookRepository`（ADR-0003） | AGENTS.md 要求"跨包只通过 Service 接口" | **有意偏离**，以 ADR-0003 为准，不要"修正" |
| 身份传递 | 请求头 `X-Member-Id` | AGENTS.md 只说"请求中的 `memberId`" | 以 README 的 header 方案为准 |
| 领域词汇 | `GLOSSARY.md` 明确禁止 "inventory"/"stock"/"checkout" | AGENTS.md 把 `BookCopy / Inventory` 并列为同义词 | 以 `GLOSSARY.md` 为准，代码与注释只用 `BookCopy` |
| 版本控制 | 交付物应可评审 | 无任何 commit（全部 staged 未提交） | 提交前需建首个 commit |
| `HELP.md` | — | Spring Initializr 生成物，且已在 `.gitignore` 中 | 可忽略/删除 |

---

*Architecture analysis: 2026-12-10*
