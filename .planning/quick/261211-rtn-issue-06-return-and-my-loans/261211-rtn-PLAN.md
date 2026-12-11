---
phase: 261211-rtn-issue-06-return-and-my-loans
plan: 01
type: execute
wave: 1
depends_on: []
files_modified:
  - src/main/java/com/example/elibrary/loan/application/LoanService.java
  - src/main/java/com/example/elibrary/loan/web/LoanController.java
  - src/main/java/com/example/elibrary/loan/web/LoanResponse.java
  - src/main/java/com/example/elibrary/loan/web/ActiveLoanResponse.java
  - src/test/java/com/example/elibrary/loan/application/LoanServiceTest.java
  - src/test/java/com/example/elibrary/loan/web/LoanControllerTest.java
  - issues/06-return-and-my-loans.md
autonomous: true
requirements: [REQ-return-loan, REQ-my-loans]
estimate:
  tokens: 30000
  raw_tokens: 15000
  tasks: 2
  confidence: high
---

<objective>
落地 issue 06：`POST /api/v1/loans/{loanId}/return` 与 `GET /api/v1/loans`。

Purpose: 归还同时改两个聚合（`Loan` 的状态与 `Book` 的副本状态），必须与借阅共用**同一把**锁，
否则 ADR-0002 只覆盖一半。在借列表则验证一个建模决定：书名与作者不冗余存在 `Loan` 上，而是读取时补。

Output:
- `LoanService.returnLoan(...)` 与 `LoanService.findActiveLoans(...)`（复用 issue 05 的那个锁实例）
- `LoanController` 两个新端点
- `LoanResponse` / `ActiveLoanResponse` 两个 record
- 在既有 `LoanServiceTest` / `LoanControllerTest` 上追加用例
</objective>

<context>
# 已存在（不要重写、不要改签名）
- `LoanService`（issue 05）：`borrow(UUID, String)`、私有 `lock = new ReentrantLock()`、`requireMemberId(String)`
  （trim，空白抛 `INVALID_MEMBER_ID`）、`toLoanDuration(Period)`。**本任务必须复用这个 lock 字段**，
  不得新建第二把锁，也不得把锁暴露成公共 API。
- `Loan`：`returnCopy(Instant)` 在已归还时抛 `LOAN_ALREADY_RETURNED`；`id() bookId() copyId() copyNo()
  memberId() borrowedAt() dueAt() returnedAt() status()`。**没有** `title` / `author` 字段，也不要加。
- `Book`：`returnCopy(UUID copyId)`；`id() title() author() availableCopies() copies()`。
- `LoanRepository`：`findById`、`findActiveByMemberId`（已按 `borrowedAt` 倒序、同刻以 id 兜底）、
  `countActiveByMemberId`、`existsActiveByMemberIdAndBookId`、`save`。
- `LoanController`（issue 05）：`@RequestMapping("/api/v1")`，已有 `POST /books/{bookId}/loans`。
- `GlobalExceptionHandler`：`LOAN_NOT_FOUND`(404)、`LOAN_NOT_OWNED`(403)、`LOAN_ALREADY_RETURNED`(409)、
  `INVALID_MEMBER_ID`(400) 均已映射，**不要改**。
- 既有测试类 `LoanServiceTest`（10 个用例）与 `LoanControllerTest`（6 个用例）——本任务在它们上面追加，
  不要新建平行的测试类。

# 技术栈事实
- 不新增依赖、不改 `pom.xml`。
- 控制器测试沿用 `standaloneSetup` + 真实服务 + 真实内存仓储。

# 有意不做
- 不加逾期、罚金、续借、借阅历史分页。
- 不给 `GET /api/v1/loans` 加分页（spec 未要求；在借数受 `max-active` 约束，最多 5 条）。
- 不把锁提成独立 bean：归还与借阅都在 `LoanService` 内，共用字段即已满足 ADR-0002，提出来只是多一个
  可被误用的公共类型。
- 不更新 README（08 收口）。

# 术语（GLOSSARY.md）
book / copy / loan / member / availability。禁用 inventory、stock、checkout、库存量、借书记录、读者、用户。
</context>

<tasks>

<task type="tracer">
  <name>Task 1: 归还与在借列表的完整一条路径</name>
  <files>
    src/main/java/com/example/elibrary/loan/application/LoanService.java,
    src/main/java/com/example/elibrary/loan/web/LoanController.java,
    src/main/java/com/example/elibrary/loan/web/LoanResponse.java,
    src/main/java/com/example/elibrary/loan/web/ActiveLoanResponse.java
  </files>
  <behavior>
    - 归还不存在的借阅 → `LOAN_NOT_FOUND`；非本人 → `LOAN_NOT_OWNED`；已归还 → `LOAN_ALREADY_RETURNED`。
    - 归还成功：`returnedAt` 取自注入的 `Clock`，`status=RETURNED`，副本恢复 `AVAILABLE`，该书可再借。
    - 在借列表只含 `ACTIVE`，按 `borrowedAt` 倒序，每项带 `title` / `author`（读取时从 `BookRepository` 补）。
  </behavior>
  <action>
    一、`LoanService` 追加两个公共方法，**复用现有 `lock` 字段**。

    `public Loan returnLoan(UUID loanId, String memberId)`：
    - `String borrower = requireMemberId(memberId);`
    - `lock.lock(); try { ... } finally { lock.unlock(); }`
    - 临界区内按此顺序，且**全部校验在任何写入之前**：
      `Loan loan = loans.findById(loanId).orElseThrow(() -> new LibraryException(ErrorCode.LOAN_NOT_FOUND));`
      `if (!loan.memberId().equals(borrower)) throw new LibraryException(ErrorCode.LOAN_NOT_OWNED);`
      `Book book = books.findById(loan.bookId()).orElseThrow(() -> new LibraryException(ErrorCode.BOOK_NOT_FOUND));`
      `loan.returnCopy(clock.instant());`（已归还时由 `Loan` 自己抛 `LOAN_ALREADY_RETURNED`，
      **不要**在服务里再写一遍状态判断 —— 规则属于聚合）
      `book.returnCopy(loan.copyId());`
      `loans.save(loan);` 然后 `return loan;`
    - 顺序说明写进 javadoc：所有权先于"已归还"，与 issue 06 的错误优先级一致；取书在两次 `returnCopy`
      之前，保证任何异常都不会留下"借阅已关闭、副本仍占用"的半状态。

    `public List<ActiveLoanResponse> findActiveLoans(String memberId)`：
    - `String borrower = requireMemberId(memberId);`
    - `return loans.findActiveByMemberId(borrower).stream().map(this::toActiveLoan).toList();`
    - 私有 `ActiveLoanResponse toActiveLoan(Loan loan)`：`books.findById(loan.bookId())`
      `.orElseThrow(() -> new IllegalStateException("Active loan " + loan.id() + " references missing book " + loan.bookId()))`
      取 `title` / `author`。书目不可删除，所以这里用 `IllegalStateException` 表示数据不变式被破坏，
      而不是编一个客户端错误码。
    - 读取**不加锁**：它不改变状态，最坏情况是读到一笔正在归还的借阅，且该借阅随后立刻从列表消失。

    二、新建 `loan/web/LoanResponse.java`：`public record LoanResponse(UUID loanId, UUID bookId, UUID copyId,
    int copyNo, String memberId, Instant borrowedAt, Instant dueAt, Instant returnedAt, String status)`，
    工厂 `from(Loan loan)`（`status` 用 `loan.status().name()`）。

    三、新建 `loan/web/ActiveLoanResponse.java`：`public record ActiveLoanResponse(UUID loanId, UUID bookId,
    String title, String author, int copyNo, Instant borrowedAt, Instant dueAt)`，工厂
    `of(Loan loan, Book book)`。**不要**给它加 `memberId`：调用者只能看到自己的借阅，回显会员 id 是噪音。

    四、`LoanController` 追加两个方法，保持"一行委托"：
    - `@PostMapping("/loans/{loanId}/return")` → `ResponseEntity<LoanResponse>`，参数
      `@PathVariable UUID loanId` + `@RequestHeader(name = "X-Member-Id", required = false) String memberId`，
      返回 `ResponseEntity.ok(LoanResponse.from(loanService.returnLoan(loanId, memberId)))`。
    - `@GetMapping("/loans")` → `List<ActiveLoanResponse>`，参数同上（只有 header），
      返回 `loanService.findActiveLoans(memberId)`。
  </action>
  <verify>
    <automated>./mvnw -q -DskipTests compile</automated>
  </verify>
  <done>
    编译通过；归还与借阅共用同一个 `lock` 实例（`grep -c 'new ReentrantLock()'` 仍为 1）；
    两个端点可用；`Loan` 上仍然没有书名/作者字段。
  </done>
</task>

<task type="auto">
  <name>Task 2: 在既有两个测试类上追加用例</name>
  <files>
    src/test/java/com/example/elibrary/loan/application/LoanServiceTest.java,
    src/test/java/com/example/elibrary/loan/web/LoanControllerTest.java,
    issues/06-return-and-my-loans.md
  </files>
  <behavior>
    - 服务层：所有权、二次归还、归还后库存恢复且可再借、未知借阅、在借列表过滤与排序、列表带 title/author。
    - 控制器层：200 且 `status=RETURNED`；403 `LOAN_NOT_OWNED`；409 二次归还；404 未知借阅；
      在借列表含 `title`/`author`；空列表；缺头 400。
  </behavior>
  <action>
    一、`LoanServiceTest` 追加（保持既有字段与 `book(...)` 工具方法不变）：
    `shouldStampReturnedAtWhenReturningLoan`（`returnedAt` 等于固定时钟的时刻、`status=RETURNED`）、
    `shouldRejectReturnWhenLoanBelongsToAnotherMember`（`LOAN_NOT_OWNED`，且副本仍 `ON_LOAN`）、
    `shouldRejectSecondReturnWhenLoanAlreadyReturned`（`LOAN_ALREADY_RETURNED`）、
    `shouldThrowLoanNotFoundWhenReturningUnknownLoan`、
    `shouldRestoreAvailabilityWhenReturning`（借出后 `availableCopies` 减 1，归还后恢复且副本 `AVAILABLE`）、
    `shouldAllowBorrowingAgainAfterReturn`（归还后同一会员可再借同一本书）、
    `shouldListOnlyActiveLoansWhenFindingActiveLoans`（借两本、还一本，列表只剩一本）、
    `shouldOrderActiveLoansByBorrowedAtDescendingWhenListing`（用两个不同 `Clock.fixed` 直接
    `Loan.create(...)` + `loans.save(...)` 造两条在借，较新的在前）、
    `shouldIncludeTitleAndAuthorWhenListingActiveLoans`。

    二、`LoanControllerTest` 追加：
    `shouldReturnOkWithReturnedStatusWhenReturningLoan`（200、`$.status=RETURNED`、`$.returnedAt` 存在、
    `$.memberId` 存在）、`shouldReturnForbiddenWhenReturningAnotherMembersLoan`（403、`$.code=LOAN_NOT_OWNED`）、
    `shouldReturnConflictWhenReturningLoanTwice`（409、`$.code=LOAN_ALREADY_RETURNED`）、
    `shouldReturnLoanNotFoundWhenReturningUnknownLoan`（404）、
    `shouldListActiveLoansWithTitleAndAuthorWhenRequestingMyLoans`（200、`$[0].title` / `$[0].author` 存在）、
    `shouldReturnEmptyListWhenMemberHasNoActiveLoans`（200、空数组）、
    `shouldRejectMissingMemberHeaderWhenListingLoans`（400 `INVALID_MEMBER_ID`）。
    归还流程用 `POST /books/{id}/loans` 先借一本，再从响应的 `loanId` 发起归还，不要直接操纵仓储。

    三、把 `issues/06-return-and-my-loans.md` 的 `Status:` 改为 `done` 并勾选四条验收标准。
  </action>
  <verify>
    <automated>./mvnw -q -Dtest='LoanServiceTest,LoanControllerTest' test</automated>
  </verify>
  <done>
    两个测试类全绿；`./mvnw test` 全绿；归还后库存恢复、列表过滤与排序均有断言。
  </done>
</task>

</tasks>

<threat_model>
## Trust Boundaries

| Boundary | Description |
|----------|-------------|
| client → `LoanController` | `loanId` 与 `X-Member-Id` 不可信；会员 id 决定能否操作某条借阅 |
| 归还路径 → 两个聚合 | `Loan` 与 `Book` 必须同时改，任何异常都不能留下半状态 |

## STRIDE Threat Register

| Threat ID | Category | Component | Severity | Disposition | Mitigation Plan |
|-----------|----------|-----------|----------|-------------|-----------------|
| T-rtn-01 | Elevation of Privilege | 归还他人借阅 | high | mitigate | 锁内先比对 `loan.memberId()` 与请求头，不等即 403 `LOAN_NOT_OWNED`；测试同时断言副本未被释放 |
| T-rtn-02 | Tampering | 二次归还导致库存虚增 | high | mitigate | `Loan.returnCopy` 拒绝重复归还；测试断言第二次抛 `LOAN_ALREADY_RETURNED` |
| T-rtn-03 | Tampering | 归还半途失败留下不一致状态 | medium | mitigate | 取书、所有权、状态校验全部在两次 `returnCopy` 之前完成 |
| T-rtn-04 | Denial of Service | 锁未释放 | high | mitigate | `try/finally { unlock(); }`；临界区内无阻塞调用 |
| T-rtn-SC | Tampering | 依赖安装 | high | mitigate | 不新增依赖、不改 `pom.xml` |
</threat_model>

<verification>
1. `./mvnw -q -Dtest='LoanServiceTest,LoanControllerTest' test`
2. `./mvnw test` —— 全绿
3. 单锁门：`grep -rc 'new ReentrantLock()' src/main/java` 合计为 1
4. 无冗余书名门：`Loan.java` 不含 `title` / `author` 字段
5. 控制器无业务逻辑门：`LoanController` 不含 `countActive` / `returnCopy` / `isBlank`
6. `git status --short` —— 改动只落在 `files_modified`
</verification>

<success_criteria>
- 归还与借阅共用同一把锁；归还同时关闭借阅并释放副本
- 非本人 403、二次归还 409、未知借阅 404、缺头 400
- 在借列表只含 ACTIVE、按借出时间倒序、带 title/author，且 `Loan` 上没有冗余书名
- `./mvnw test` 全绿
</success_criteria>

<output>
在 `.planning/quick/261211-rtn-issue-06-return-and-my-loans/` 下写 `261211-rtn-SUMMARY.md`，
并把 `issues/06-return-and-my-loans.md` 的 `Status:` 改为 `done`、勾选验收标准。
**不执行任何 git commit / push**（AGENTS.md 禁止 AI 自动提交）。
</output>
