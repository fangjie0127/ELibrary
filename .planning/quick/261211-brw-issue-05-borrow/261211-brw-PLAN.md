---
phase: 261211-brw-issue-05-borrow
plan: 01
type: execute
wave: 1
depends_on: []
files_modified:
  - src/main/java/com/example/elibrary/loan/application/BorrowRule.java
  - src/main/java/com/example/elibrary/loan/application/BorrowContext.java
  - src/main/java/com/example/elibrary/loan/application/LoanLimitRule.java
  - src/main/java/com/example/elibrary/loan/application/DuplicateBookRule.java
  - src/main/java/com/example/elibrary/loan/application/LoanService.java
  - src/main/java/com/example/elibrary/loan/web/LoanController.java
  - src/main/java/com/example/elibrary/loan/web/BorrowResponse.java
  - src/test/java/com/example/elibrary/loan/application/BorrowRuleTest.java
  - src/test/java/com/example/elibrary/loan/application/LoanServiceTest.java
  - src/test/java/com/example/elibrary/loan/web/LoanControllerTest.java
  - issues/05-borrow.md
autonomous: true
requirements: [REQ-borrow-book]
estimate:
  tokens: 42000
  raw_tokens: 21000
  tasks: 2
  confidence: medium
---

<objective>
落地 issue 05：`POST /api/v1/books/{bookId}/loans` —— 按会员的规则以可组合的 `BorrowRule` 实现，
在**一把** `ReentrantLock` 内按固定顺序执行，全部通过后才写状态。

Purpose: 这是整个作业的核心不变式所在。三条规则（不超借、会员上限、同书目唯一在借）必须在同一临界区内
原子成立（ADR-0002），且"先校验后写入"要能被测试观察到 —— 任何一条规则拒绝时，副本状态与借阅集合都必须
原封不动。

Output:
- `loan/application/BorrowRule`（接口）+ `BorrowContext` + `LoanLimitRule` + `DuplicateBookRule`
- `loan/application/LoanService.borrow(...)`：取书 → 锁内组装上下文 → 规则链 → `lendCopy()` → 保存 → 释放
- `loan/web/LoanController` + `loan/web/BorrowResponse`：201 + `Location`
- 三个测试类：规则单测、服务单测（含原子性）、控制器测试
</objective>

<context>
# 已存在（不要重写、不要改签名）
- `book/domain/Book`：`lendCopy()` 返回 `copyNo` 最小的可借副本，无可用时抛
  `LibraryException(BOOK_NOT_AVAILABLE)`；`copies()` / `availableCopies()` / `id()`。
- `book/domain/BookCopy`：`id() copyNo() status() isAvailable()`。
- `book/domain/BookRepository`：`findById(UUID)`、`search`、`countMatching`、`save`。
- `loan/domain/Loan`：`Loan.create(Book, BookCopy, String memberId, Clock, Duration)`；`status()` / `id()` /
  `bookId()` / `copyId()` / `copyNo()` / `memberId()` / `borrowedAt()` / `dueAt()`。
- `loan/domain/LoanRepository`：`findById`、`findActiveByMemberId`、`countActiveByMemberId`、
  `existsActiveByMemberIdAndBookId`、`save`。
- `loan/domain/LoanStatus`：`ACTIVE` / `RETURNED`。
- `common/LibraryProperties`：`loan().maxActive()`（默认 5）、`loan().period()`（默认 `P14D`）。
- `common/ClockConfig`：UTC `Clock` bean。
- `common/error/ErrorCode`：`BOOK_NOT_FOUND`(404)、`BOOK_NOT_AVAILABLE`(409)、`LOAN_LIMIT_REACHED`(409)、
  `DUPLICATE_ACTIVE_LOAN`(409)、`INVALID_MEMBER_ID`(400) 均已存在并有状态映射。
- `common/web/GlobalExceptionHandler`：已处理 `LibraryException`、参数校验失败、类型转换失败与兜底异常。

# 技术栈事实（已核对本仓库）
- `pom.xml` 不新增任何依赖。锁用 `java.util.concurrent.locks.ReentrantLock`。
- 测试 profile 已激活，`BookSeeder` 在测试里不运行。
- 控制器测试沿用 `MockMvcBuilders.standaloneSetup(...)` + 真实服务 + 真实内存仓储的写法（见
  `BookControllerTest`），这样 400/404/409 走真实规则与真实异常映射。

# 有意不做（不要顺手加）
- 不写归还（`POST /api/v1/loans/{id}/return`）与我的借阅列表 —— issue 06。
- 不加借阅历史、逾期、罚金、预约、续借。
- 不改 `Book` / `BookCopy` / `Loan` / 两个仓储 / `LibraryProperties` / `GlobalExceptionHandler`。
- 不加第二个锁，不按书加锁（ADR-0002 明确否掉了按书加锁）。
- 不更新 README（08 收口）。

# 术语（GLOSSARY.md）
用 book / copy / loan / member / availability。禁用 inventory、stock、checkout、库存量、借书记录、读者、用户。
</context>

<tasks>

<task type="tracer">
  <name>Task 1: 借阅的完整一条路径 —— 规则链 + 锁 + 服务 + 控制器</name>
  <files>
    src/main/java/com/example/elibrary/loan/application/BorrowRule.java,
    src/main/java/com/example/elibrary/loan/application/BorrowContext.java,
    src/main/java/com/example/elibrary/loan/application/LoanLimitRule.java,
    src/main/java/com/example/elibrary/loan/application/DuplicateBookRule.java,
    src/main/java/com/example/elibrary/loan/application/LoanService.java,
    src/main/java/com/example/elibrary/loan/web/LoanController.java,
    src/main/java/com/example/elibrary/loan/web/BorrowResponse.java
  </files>
  <behavior>
    - 会员在借数已达 `max-active`（默认 5）时借第 6 本 → `LOAN_LIMIT_REACHED`（409）。
    - 同会员对同一书目已有 ACTIVE 借阅时再借 → `DUPLICATE_ACTIVE_LOAN`（409）。
    - 书目不存在 → `BOOK_NOT_FOUND`（404）；所有副本都在外面 → `BOOK_NOT_AVAILABLE`（409）。
    - 成功时：副本变 `ON_LOAN`、`Loan` 落库为 `ACTIVE`、`dueAt = borrowedAt + period`、`copyNo` 取最小可借。
    - 任何规则拒绝时：副本状态与借阅集合都不变（先校验后写入）。
    - `X-Member-Id` 缺失或空白 → `INVALID_MEMBER_ID`（400）。
    - 成功响应 201，`Location: /api/v1/loans/{loanId}`。
  </behavior>
  <action>
    一、新建 `loan/application/BorrowRule.java`：`public interface BorrowRule`，唯一方法
    `void check(BorrowContext context)`。javadoc 写清三条契约：只读、无副作用、不通过时抛
    `LibraryException`；规则在写入之前执行，因此不得改动任何状态。

    二、新建 `loan/application/BorrowContext.java`：`public record BorrowContext(UUID bookId, String memberId,
    long activeLoanCount, boolean alreadyBorrowedThisBook)`。javadoc 说明它由 `LoanService` 在锁内一次性
    查好后交给规则，规则自己不访问仓储 —— 这样每条规则都能在锁外、不启 Spring 单独测试。

    三、新建 `loan/application/LoanLimitRule.java`：`public final class LoanLimitRule implements BorrowRule`，
    构造器接收 `int maxActive`（`private final`）。`check` 在 `context.activeLoanCount() >= maxActive` 时
    `throw new LibraryException(ErrorCode.LOAN_LIMIT_REACHED)`。**不要**在这里读 `LibraryProperties`：
    上限是构造参数，规则因此无需 Spring 即可测试。

    四、新建 `loan/application/DuplicateBookRule.java`：`public final class DuplicateBookRule implements BorrowRule`，
    无状态、无字段。`check` 在 `context.alreadyBorrowedThisBook()` 时抛
    `new LibraryException(ErrorCode.DUPLICATE_ACTIVE_LOAN)`。

    五、新建 `loan/application/LoanService.java`，包 `com.example.elibrary.loan.application`，
    `public final class`，标 `org.springframework.stereotype.Service`。字段：`BookRepository books`、
    `LoanRepository loans`、`List<BorrowRule> rules`、`Clock clock`、`Duration loanPeriod`、
    `private final ReentrantLock lock = new ReentrantLock();`。构造器注入前四个依赖与 `LibraryProperties`，
    在构造器里把 `properties.loan()` 展开成 `maxActive` 与 `period`，并建规则列表
    `List.of(new LoanLimitRule(maxActive), new DuplicateBookRule())` —— **顺序即短路顺序**，与 issue 05
    列出的一致（先上限、后重复）。`rules` 用 `List.copyOf(...)`。

    `public Loan borrow(UUID bookId, String memberId)`：
    - 先 `String borrower = requireMemberId(memberId)`（私有静态方法：`null` 或 `isBlank()` 抛
      `INVALID_MEMBER_ID`，否则返回 `memberId.strip()`；trim 是为了让 `" m1 "` 与 `"m1"` 是同一个会员）。
    - `Book book = books.findById(bookId).orElseThrow(() -> new LibraryException(ErrorCode.BOOK_NOT_FOUND));`
      —— 按 issue 05 的顺序，取书在锁外。
    - 然后 `lock.lock();` + `try { ... } finally { lock.unlock(); }`。临界区内依次：
      组装 `BorrowContext(bookId, borrower, loans.countActiveByMemberId(borrower),
      loans.existsActiveByMemberIdAndBookId(borrower, bookId))`；`rules.forEach(rule -> rule.check(context))`；
      `BookCopy copy = book.lendCopy();`；`Loan loan = Loan.create(book, copy, borrower, clock, loanPeriod);`；
      `loans.save(loan);`；`return loan;`。
    - 临界区内只做校验与写入，**不得**有任何 I/O、日志刷盘或阻塞调用。
    - 注意 `lendCopy()` 必须在规则之后：规则的异常要能在副本状态被改动之前抛出。

    六、新建 `loan/web/BorrowResponse.java`：`public record BorrowResponse(UUID loanId, UUID bookId, UUID copyId,
    int copyNo, Instant borrowedAt, Instant dueAt)`，加 `public static BorrowResponse from(Loan loan)`。

    七、新建 `loan/web/LoanController.java`，`@RestController` + `@RequestMapping("/api/v1")`，
    构造器注入 `LoanService`。唯一方法：
    `@PostMapping("/books/{bookId}/loans")` +
    `public ResponseEntity<BorrowResponse> borrow(@PathVariable UUID bookId,
    @RequestHeader(name = "X-Member-Id", required = false) String memberId)`。
    方法体只有三行：调用服务、`URI location = URI.create("/api/v1/loans/" + loan.id());`、
    `return ResponseEntity.created(location).body(BorrowResponse.from(loan));`。
    控制器**不得**校验会员头、不得组装 `BorrowContext`、不得碰仓储。
  </action>
  <verify>
    <automated>./mvnw -q -DskipTests compile</automated>
  </verify>
  <done>
    编译通过；借阅路径贯通；规则链在锁内、写入之前；控制器只做转发与 201 组装。
  </done>
</task>

<task type="auto">
  <name>Task 2: 三个测试类，覆盖规则、原子性与 HTTP 契约</name>
  <files>
    src/test/java/com/example/elibrary/loan/application/BorrowRuleTest.java,
    src/test/java/com/example/elibrary/loan/application/LoanServiceTest.java,
    src/test/java/com/example/elibrary/loan/web/LoanControllerTest.java,
    issues/05-borrow.md
  </files>
  <behavior>
    - 每条规则单独测，不启 Spring、不依赖服务。
    - 服务层：上限、重复、书不存在、副本借光、会员头空白、成功路径字段。
    - 原子性：规则拒绝后 `availableCopies()` 与 `findActiveByMemberId(...)` 均未变化。
    - 控制器：201 + `Location`；缺头 400；409 body 含 `code`；404；非 UUID 路径段 400。
  </behavior>
  <action>
    一、新建 `src/test/java/com/example/elibrary/loan/application/BorrowRuleTest.java`，包
    `com.example.elibrary.loan.application`，包私有 class，纯 JUnit 5 + AssertJ。测试名 `shouldXxxWhenYyy`，
    至少覆盖：`shouldAllowWhenActiveLoanCountIsBelowLimit`、`shouldRejectWhenActiveLoanCountReachesLimit`
    （恰好等于 5 也算达到）、`shouldAllowWhenMemberHasNoActiveLoanOfBook`、
    `shouldRejectWhenMemberAlreadyHasActiveLoanOfBook`。用 `assertThatCode(...).doesNotThrowAnyException()` 与
    `assertThatThrownBy(...).isInstanceOfSatisfying(LibraryException.class, ex -> assertThat(ex.code()).isEqualTo(...))`。

    二、新建 `src/test/java/com/example/elibrary/loan/application/LoanServiceTest.java`，包同上，包私有 class，
    纯 JUnit 5 + AssertJ，用真实的 `InMemoryBookRepository` / `InMemoryLoanRepository`，固定 `Clock`
    （`Clock.fixed(Instant.parse("2026-01-01T09:00:00Z"), ZoneOffset.UTC)`），
    `new LibraryProperties(new LibraryProperties.Loan(5, Period.ofDays(14)))`。
    工具方法 `private LoanService service()` 与 `private Book book(String title, int copies)`。
    至少覆盖：`shouldLendLowestAvailableCopyWhenBorrowing`（`copyNo=1`、`status=ON_LOAN`、`dueAt` 为
    `borrowedAt + 14 天`）、`shouldRejectSixthLoanWhenLimitReached`（先借满 5 本不同书目，第 6 本 →
    `LOAN_LIMIT_REACHED`）、`shouldRejectSecondLoanOfSameBookWhenMemberAlreadyHoldsIt`
    （→ `DUPLICATE_ACTIVE_LOAN`）、`shouldThrowBookNotFoundWhenBorrowingUnknownBook`、
    `shouldRejectWhenEveryCopyIsOnLoan`（1 副本、另一会员先借走 → `BOOK_NOT_AVAILABLE`）、
    `shouldRejectMissingMemberIdWhenBorrowing` 与 `shouldRejectBlankMemberIdWhenBorrowing`（→ `INVALID_MEMBER_ID`）、
    `shouldTrimMemberIdWhenBorrowing`（`" m1 "` 与 `"m1"` 被视为同一会员：第二次借同一本书应被判重复）、
    `shouldLeaveCopyAvailableWhenRuleRejects`（上限拒绝后该副本仍 `AVAILABLE` 且 `availableCopies()` 不变）、
    `shouldLeaveLoanCollectionUnchangedWhenRuleRejects`（拒绝后 `countActiveByMemberId` 不变）、
    `shouldAllowBorrowingAgainWhenPreviousLoanOfSameBookWasReturned`（先借、`loan.returnCopy(instant)`、
    `book.returnCopy(copyId)`，再借应成功）。

    三、新建 `src/test/java/com/example/elibrary/loan/web/LoanControllerTest.java`，包
    `com.example.elibrary.loan.web`，`MockMvcBuilders.standaloneSetup(new LoanController(service))`
    `.setControllerAdvice(new GlobalExceptionHandler(CLOCK))`，服务用真实仓储。至少覆盖：
    `shouldReturnCreatedWithLocationWhenBorrowing`（201、`Location` 以 `/api/v1/loans/` 开头且以返回的
    `loanId` 结尾、body 含 `bookId`/`copyId`/`copyNo`/`borrowedAt`/`dueAt`）、
    `shouldRejectMissingMemberHeaderWhenBorrowing`（400 `INVALID_MEMBER_ID`）、
    `shouldRejectBlankMemberHeaderWhenBorrowing`（400）、
    `shouldReturnConflictWithCodeWhenAllCopiesAreOnLoan`（409 且 `$.code=BOOK_NOT_AVAILABLE`）、
    `shouldReturnBookNotFoundWhenBorrowingUnknownBook`（404 `BOOK_NOT_FOUND`）、
    `shouldRejectMalformedBookIdWhenBorrowing`（`not-a-uuid` → 400 `VALIDATION_FAILED`）。

    四、把 `issues/05-borrow.md` 的 `Status:` 改为 `done` 并勾选五条验收标准（若某条无法满足，
    保持 `ready-for-agent` 并在 SUMMARY 写清原因）。
  </action>
  <verify>
    <automated>./mvnw -q -Dtest='BorrowRuleTest,LoanServiceTest,LoanControllerTest' test</automated>
  </verify>
  <done>
    三个新测试类全绿；`./mvnw test` 全绿；原子性与锁的释放路径均有断言覆盖。
  </done>
</task>

</tasks>

<threat_model>
## Trust Boundaries

| Boundary | Description |
|----------|-------------|
| client → `LoanController` | `bookId` 与 `X-Member-Id` 全部不可信；会员标识是唯一"身份"来源，必须显式拒绝缺失 |
| 规则链 → `Book` / `LoanRepository` | 规则只读；写入只发生在全部规则通过之后 |
| 并发请求 → `LoanService` | 同一本书的最后一个副本必须只能被一个请求借到 |

## STRIDE Threat Register

| Threat ID | Category | Component | Severity | Disposition | Mitigation Plan |
|-----------|----------|-----------|----------|-------------|-----------------|
| T-brw-01 | Tampering | 并发借最后一本副本 | high | mitigate | 校验 + `lendCopy()` + 保存全在同一 `ReentrantLock` 临界区（ADR-0002） |
| T-brw-02 | Tampering | 伪造 `X-Member-Id` | medium | accept | 无认证体系是题目范围；服务只保证空白/缺失被拒，并 trim 后作为标识 |
| T-brw-03 | Elevation of Privilege | 规则抛异常后仍有副作用 | high | mitigate | 规则只读、写入在规则之后；测试断言拒绝后副本与借阅集合均未变 |
| T-brw-04 | Denial of Service | 锁未释放导致全部借阅阻塞 | high | mitigate | `lock()` 后立即 `try/finally { unlock(); }`；临界区内无阻塞调用 |
| T-brw-SC | Tampering | 依赖安装 | high | mitigate | 不新增依赖、不改 `pom.xml` |
</threat_model>

<verification>
1. `./mvnw -q -Dtest='BorrowRuleTest,LoanServiceTest,LoanControllerTest' test`
2. `./mvnw test` —— 全绿
3. 单锁门：`grep -c 'new ReentrantLock()' LoanService.java` = 1，且仓库中不存在第二个锁
4. 控制器无校验门：`LoanController` 不含 `isBlank` / `countActive` / `lendCopy`
5. 规则只读门：`BorrowRule` 实现类不含 `save(` / `lendCopy` / `returnCopy`
6. `git status --short` —— 改动只落在 `files_modified`
</verification>

<success_criteria>
- 三条不变式在同一把锁内原子成立：不超借、会员上限、同书目唯一在借
- 规则链顺序固定、只读、可在不启 Spring 的情况下单独测试
- 规则拒绝时副本状态与借阅集合均无变化
- 201 带 `Location`，缺失/空白会员头 400 `INVALID_MEMBER_ID`，冲突 409 且 body 含 `code`
- `./mvnw test` 全绿
</success_criteria>

<output>
在 `.planning/quick/261211-brw-issue-05-borrow/` 下写 `261211-brw-SUMMARY.md`，
并把 `issues/05-borrow.md` 的 `Status:` 改为 `done`、勾选验收标准。
**不执行任何 git commit / push**（AGENTS.md 禁止 AI 自动提交）。
</output>
