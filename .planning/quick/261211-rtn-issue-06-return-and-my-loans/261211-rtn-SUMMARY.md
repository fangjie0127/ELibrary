---
phase: 261211-rtn-issue-06-return-and-my-loans
plan: 01
subsystem: lending
tags: [return, my-loans, reentrant-lock, read-model, rest]
status: complete
dependency_graph:
  requires:
    - LoanService + BorrowRule chain + the single ReentrantLock (issue 05)
    - Loan / Book aggregates (issue 02)
    - LoanRepository / BookRepository (issue 03)
  provides:
    - POST /api/v1/loans/{loanId}/return
    - GET /api/v1/loans
    - LoanService.findActiveLoans read model
  affects:
    - issue 07 (the borrow-return-borrow end-to-end flow now exists)
    - issue 08 (README needs the two new curl examples)
tech_stack:
  added: []
  patterns:
    - return reuses the same lock instance as borrow (ADR-0002)
    - read-time enrichment of loans with book title/author (no duplication)
key_files:
  created:
    - src/main/java/com/example/elibrary/loan/web/LoanResponse.java
    - src/main/java/com/example/elibrary/loan/web/ActiveLoanResponse.java
  modified:
    - src/main/java/com/example/elibrary/loan/application/LoanService.java
    - src/main/java/com/example/elibrary/loan/web/LoanController.java
    - src/test/java/com/example/elibrary/loan/application/LoanServiceTest.java
    - src/test/java/com/example/elibrary/loan/web/LoanControllerTest.java
    - issues/06-return-and-my-loans.md
decisions:
  - D-rtn-1: returnLoan lives on LoanService so it shares the very same ReentrantLock instance as borrow; no second lock, no extracted lock bean
  - D-rtn-2: ownership is checked before the loan's own "already returned" guard, matching the error priority in issue 06
  - D-rtn-3: the book is resolved before either aggregate mutates, so a missing book cannot leave a closed loan behind
  - D-rtn-4: "already returned" is enforced by Loan.returnCopy, not re-implemented in the service
  - D-rtn-5: findActiveLoans takes no lock — it only reads; worst case a loan returned mid-request still shows once
  - D-rtn-6: title/author are joined at read time; Loan keeps no redundant copy of them
metrics:
  duration: "~20 min"
  completed: 2026-12-11
  tasks: 2
  files: 7
  commits: 0
requirements: [REQ-return-loan, REQ-my-loans]
---

# Quick Task 261211-rtn: 归还与我的在借

`POST /api/v1/loans/{loanId}/return` 与 `GET /api/v1/loans` 落地。归还与借阅共用 `LoanService` 里
同一个 `ReentrantLock` 实例，ADR-0002 的临界区因此覆盖两个方向。

## 交付物

| 文件 | 作用 |
|---|---|
| `LoanService.returnLoan` | 锁内：找借阅 → 校验所有权 → 取书 → `loan.returnCopy` + `book.returnCopy` → 保存 |
| `LoanService.findActiveLoans` | 取该会员 ACTIVE 借阅（仓储已按 `borrowedAt` 倒序），读取时补 `title` / `author` |
| `LoanController` | `POST /api/v1/loans/{loanId}/return`、`GET /api/v1/loans` |
| `LoanResponse` | 归还响应：9 个字段，含 `memberId` / `returnedAt` / `status` |
| `ActiveLoanResponse` | 在借行：`loanId, bookId, title, author, copyNo, borrowedAt, dueAt` |

## 测试

在既有两个测试类上追加 16 个用例（不新建平行测试类）：

| 测试类 | 之前 | 现在 | 新增覆盖 |
|---|---|---|---|
| `LoanServiceTest` | 10 | 19 | 归还时间戳、非本人 403 且副本仍占用、二次归还、未知借阅、库存恢复、归还后可再借、列表只含 ACTIVE、按借出时间倒序、列表带 title/author |
| `LoanControllerTest` | 6 | 13 | 200 + `status=RETURNED`、403 `LOAN_NOT_OWNED`、409 `LOAN_ALREADY_RETURNED`、404 `LOAN_NOT_FOUND`、列表含 title/author、空列表、缺头 400 |

`./mvnw test`：**112 tests, 0 failures, 0 errors**（此前 96，新增 16）。

## 真实 HTTP 冒烟

| 请求 | 结果 |
|---|---|
| 借 Clean Code（m1）→ `GET /api/v1/loans` | 200，一条，含 `title` / `author` / `copyNo` / `dueAt` |
| m2 归还 m1 的借阅 | 403 `LOAN_NOT_OWNED` |
| m1 本人归还 | 200，`status=RETURNED`，`returnedAt` 已写入 |
| 再次归还 | 409 `LOAN_ALREADY_RETURNED` |
| 归还后 `GET /api/v1/loans` | `[]` |
| 归还后同一会员再借同一本 | 201（副本确实回到了货架） |

## 关键设计取舍

**1. 归还放在 `LoanService` 里，共用同一把锁。** 提成独立 bean 或第二个锁都会让 ADR-0002 只覆盖一半；
锁是服务内部实现细节，不该成为公共类型。

**2. 校验全部先于写入。** 所有权 → 取书 → `loan.returnCopy` → `book.returnCopy`。取书放在两次变更之前，
因为"借阅已关闭、书却找不到"是无法回滚的半状态。

**3. "已归还"由 `Loan` 自己判断。** 服务里不再写一遍 `status == RETURNED`，避免同一条规则两处维护。

**4. 在借列表不加锁。** 它是读路径，最坏情况是读到一笔正在归还的借阅并在下一次请求消失；为此让所有列表
请求与借阅串行不划算。

**5. `title` / `author` 读取时补。** `Loan` 上不存书名，避免同一事实有两个来源；会员在借数受 `max-active`
约束（最多 5 条），逐条查书目的成本可以忽略。

## 偏差

无。未改 `Book`、`Loan`、两个仓储、`GlobalExceptionHandler`、`pom.xml`、`README.md`。
**未提交代码**：按 `AGENTS.md` 的约束，AI 不执行 `git commit` / `git push`。

## 遗留

- 并发借最后一本、以及"借 → 还 → 再借"的端到端测试留给 issue 07。
- README 未更新（08 收口）。

## Self-Check: PASSED

- `LoanResponse.java` / `ActiveLoanResponse.java` — FOUND
- `LoanService.returnLoan` / `findActiveLoans` — FOUND，与 `borrow` 共用 `lock` 字段（全仓 `new ReentrantLock()` 仍为 1）
- `Loan.java` 无 `title` / `author` 字段 — 确认
- `LoanServiceTest`(19) / `LoanControllerTest`(13) — 全绿
- `issues/06-return-and-my-loans.md` — `Status: done`，四条验收标准已勾选
