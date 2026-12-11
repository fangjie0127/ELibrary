# 02 — 领域模型：Book / BookCopy / Loan

Status: done
Blocked by: 01
Commit: d2c0a8c

## 目标

纯 Java 的领域层，无 Spring 注解，只依赖 `java.time`。借阅规则落在模型里。

## 已交付

- `book/domain/Book`：聚合根，持有副本集合；`totalCopies()` / `availableCopies()` 每次派生；
  `lendCopy()` 取 `copyNo` 最小的可借副本并翻转状态，无可借抛 `BOOK_NOT_AVAILABLE`；
  `returnCopy(copyId)` 翻回 `AVAILABLE`，未知副本抛 `IllegalArgumentException`（编程错误而非业务冲突）。
- `book/domain/BookCopy`、`book/domain/CopyStatus`。
- `loan/domain/Loan`：`create(book, copy, memberId, clock, loanPeriod)` 在构造处由注入的 `Clock` 计算
  `dueAt`；`returnCopy(Instant)` 同时置状态与 `returnedAt`，二次归还抛 `LOAN_ALREADY_RETURNED`。
- `loan/domain/LoanStatus`。
- 测试：`BookTest`、`LoanTest`。

## 验收标准

- [x] 领域包无 `org.springframework` 导入
- [x] 副本集合对外只读（`List.copyOf`），状态变更只能经由聚合
- [x] `availableCopies` 是方法而非字段

## 备注

不预置 `BorrowRule` 相关的任何内容——按会员的规则跨书目，属于 `loan/application`（见 05）。
