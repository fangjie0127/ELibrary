# 06 — 归还与我的在借

Status: done
Blocked by: 05

## 目标

`POST /api/v1/loans/{loanId}/return` 与 `GET /api/v1/loans`。

## 交付物

- `LoanService.returnLoan(UUID loanId, String memberId)`：锁内执行
  - 借阅不存在 → `LOAN_NOT_FOUND`
  - `loan.memberId` 与请求头不一致 → `LOAN_NOT_OWNED`
  - 已归还 → `LOAN_ALREADY_RETURNED`
  - 通过后：`loan.returnCopy(clock.instant())` + `book.returnCopy(loan.copyId())` + 保存
- `LoanService.findActiveLoans(String memberId)`：返回该会员的 `ACTIVE` 借阅，按 `borrowedAt` 倒序，**读取时**从 `BookRepository` 补书名与作者。
- `LoanController` 两个新端点，返回：
  - 归还：200 + `LoanResponse{loanId, bookId, copyId, copyNo, memberId, borrowedAt, dueAt, returnedAt, status}`
  - 在借：200 + `List<ActiveLoanResponse{loanId, bookId, title, author, copyNo, borrowedAt, dueAt}>`

## 验收标准

- [x] `LoanServiceTest`：非本人归还抛 `LOAN_NOT_OWNED`；二次归还抛 `LOAN_ALREADY_RETURNED`；归还后 `availableCopies` 恢复且该书可再借
- [x] `LoanControllerTest`：200 且 `status=RETURNED`；403 错误码为 `LOAN_NOT_OWNED`
- [x] 在借列表不含已归还记录，且按借出时间倒序
- [x] 在借列表包含 `title`/`author`，且 `Loan` 实体上没有冗余存书名

## 备注

归还必须同时改两个聚合（Loan 与 Book），这就是它们在同一个临界区内的原因。
