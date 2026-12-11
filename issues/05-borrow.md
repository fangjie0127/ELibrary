# 05 — 借阅：规则链 + 一把锁

Status: done
Blocked by: 04

## 目标

`POST /api/v1/books/{bookId}/loans`：按会员的规则以可组合的 `BorrowRule` 实现，在锁内按固定顺序执行，
全部通过后才写状态。

## 交付物

- `loan/application/BorrowRule`（接口）：`void check(BorrowContext ctx)`，不通过时抛
  `LibraryException(ErrorCode)`；**只读、无副作用**。
- `loan/application/LoanLimitRule`：在借数 ≥ `library.loan.max-active` → `LOAN_LIMIT_REACHED`。
- `loan/application/DuplicateBookRule`：同会员同书目已有 ACTIVE → `DUPLICATE_ACTIVE_LOAN`。
- `loan/application/BorrowContext`：`bookId`、`memberId`、在借数、是否已借该书目（由 `LoanService`
  在锁内一次性查好再交给规则，避免规则自己去访问仓储）。
- `loan/application/LoanService.borrow(UUID bookId, String memberId)`：
  1. 取书目，不存在 → `BOOK_NOT_FOUND`
  2. 在 `ReentrantLock` 内：组装 `BorrowContext` → 按顺序执行规则列表 → `book.lendCopy()` →
     保存 `Loan` → 释放
  - 直接依赖 `BookRepository`（ADR-0003）
- `loan/web/LoanController`：`POST /api/v1/books/{bookId}/loans`
  - 会员标识取自 `X-Member-Id`；缺失或空白 → 400 `INVALID_MEMBER_ID`
  - 201 + `Location: /api/v1/loans/{loanId}`
- `loan/web/BorrowResponse`：`loanId, bookId, copyId, copyNo, borrowedAt, dueAt`

## 验收标准

- [x] `LoanServiceTest`：第 6 本被拒；同一书目第二次借被拒；书不存在；书全部借出
- [x] `BorrowRuleTest`：每条规则单独测，不启 Spring、不依赖服务
- [x] `LoanControllerTest`：201 且带 `Location`；缺头 400；409 错误体含 `code`
- [x] 规则抛异常时，副本状态与借阅集合都没有被改动（先校验后写入）
- [x] 锁在 `try/finally` 中释放，临界区内无阻塞调用

## 备注

- 副本是否可借**不是** `BorrowRule`：它是 `Book` 聚合自身的不变式，由 `lendCopy()` 保证。规则只管
  "这个会员能不能再借"。
- 规则列表顺序即短路顺序；新增规则时想清楚插在哪，这是 ADR-0004 的已知代价。
- 不要按书加锁：按会员的规则跨书。
