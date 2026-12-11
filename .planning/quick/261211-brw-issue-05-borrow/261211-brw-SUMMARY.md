---
phase: 261211-brw-issue-05-borrow
plan: 01
subsystem: lending
tags: [borrow, domain-rules, concurrency, reentrant-lock, rest]
status: complete
dependency_graph:
  requires:
    - Book / BookCopy aggregate (issue 02)
    - BookRepository + InMemoryBookRepository (issue 03)
    - LoanRepository + InMemoryLoanRepository (issue 03)
    - LibraryProperties / Clock (issue 01)
  provides:
    - POST /api/v1/books/{bookId}/loans
    - BorrowRule chain (LoanLimitRule, DuplicateBookRule)
    - LoanService.borrow with the process-wide lock (reused by issue 06's return)
  affects:
    - issue 06 (return must take the same lock instance, ADR-0002)
    - issue 07 (concurrency test targets this lock)
tech_stack:
  added: []
  patterns:
    - composable read-only precondition rules over a pre-fetched context
    - single ReentrantLock around check-then-write, released in finally
    - header-carried member identity, validated in the application layer
key_files:
  created:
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
  modified:
    - issues/05-borrow.md
decisions:
  - D-brw-1: rules receive a pre-fetched BorrowContext and never touch repositories, so each is testable with a plain constructor
  - D-brw-2: rule order is limit-then-duplicate; it is also the short-circuit order, per ADR-0004
  - D-brw-3: all state changes happen after the last rule, so a rejection leaves copy and loan collection untouched
  - D-brw-4: member id is validated in LoanService rather than the controller, so a missing header yields INVALID_MEMBER_ID in the same ProblemDetail shape as every other failure
  - D-brw-5: member id is trimmed before use, so " m1 " and "m1" are the same member
  - D-brw-6: the configured Period is converted to a Duration of days and months/years are rejected at startup, because dueAt is computed on an Instant
metrics:
  duration: "~30 min"
  completed: 2026-12-11
  tasks: 2
  files: 11
  commits: 0
requirements: [REQ-borrow-book]
---

# Quick Task 261211-brw: 借阅（规则链 + 一把锁）

`POST /api/v1/books/{bookId}/loans` 落地。三条不变式——不超借、会员上限、同书目唯一在借——在同一个
`ReentrantLock` 临界区内检查并落实，规则全部通过后才改副本状态、写借阅记录。

## 交付物

| 文件 | 作用 |
|---|---|
| `loan/application/BorrowRule` | 只读前置条件接口：`void check(BorrowContext)` |
| `loan/application/BorrowContext` | 锁内一次性查好的四个事实：bookId、memberId、在借数、是否已借该书目 |
| `loan/application/LoanLimitRule` | `activeLoanCount >= maxActive` → `LOAN_LIMIT_REACHED`；上限是构造参数，无 Spring 依赖 |
| `loan/application/DuplicateBookRule` | `alreadyBorrowedThisBook` → `DUPLICATE_ACTIVE_LOAN`；无状态 |
| `loan/application/LoanService` | 取书 → `lock()` → 组装上下文 → 规则链 → `lendCopy()` → `save` → `finally unlock()` |
| `loan/web/LoanController` | `POST /api/v1/books/{bookId}/loans`，201 + `Location: /api/v1/loans/{id}` |
| `loan/web/BorrowResponse` | `loanId, bookId, copyId, copyNo, borrowedAt, dueAt` |

## 测试

新增 20 个测试，全部 `shouldXxxWhenYyy` 命名：

| 测试类 | 数量 | 覆盖 |
|---|---|---|
| `BorrowRuleTest` | 4 | 上限规则在 4/5 的边界、重复规则的有/无；纯构造器，不启 Spring |
| `LoanServiceTest` | 10 | 最小可借副本、`dueAt = borrowedAt + 14d`、第 6 本被拒、同书目二次借被拒、书不存在、副本借光、缺/空白会员 id、trim 后同会员、拒绝后副本仍 `AVAILABLE`、拒绝后借阅数不变、归还后可再借 |
| `LoanControllerTest` | 6 | 201 + `Location` + body 字段、缺头 400、空白头 400、借光 409 `BOOK_NOT_AVAILABLE`、未知书 404、非 UUID 400 |

`./mvnw test`：**96 tests, 0 failures, 0 errors**（此前 76，新增 20）。

## 真实 HTTP 冒烟

| 请求 | 结果 |
|---|---|
| `POST /books/{id}/loans` + `X-Member-Id: m1` | 201，`Location: /api/v1/loans/e883391a-...`，body 含 `copyNo=1` 与 14 天后的 `dueAt` |
| 同会员再借同一本 | 409 `DUPLICATE_ACTIVE_LOAN` |
| 另一会员借已借光的单副本书 | 409 `BOOK_NOT_AVAILABLE` |
| 不带 `X-Member-Id` | 400 `INVALID_MEMBER_ID` |
| 详情复查 | 该书 `copies[0].status = ON_LOAN` |

## 关键设计取舍

**1. 规则吃上下文，不碰仓储。** `BorrowContext` 由服务在锁内一次查好，规则只读四个值。代价是多一次
参数对象，换来的是每条规则都能用 `new LoanLimitRule(5).check(ctx)` 测，不需要 Spring、不需要仓储桩。

**2. 顺序即短路顺序：先上限、后重复。** 两者同时成立时返回 `LOAN_LIMIT_REACHED`。ADR-0004 已承认这是
已知代价——新增规则必须想清楚插在哪。

**3. 先校验后写入。** `lendCopy()` 与 `save()` 在规则链之后，所以任何拒绝都不会留下半改的状态。
测试对"拒绝后副本仍可借""拒绝后借阅数不变"都做了断言，而不是只断言异常类型。

**4. 会员 id 在服务层校验。** 控制器把 header 原样传下去，缺失/空白由 `LoanService` 抛 `INVALID_MEMBER_ID`。
这样错误体与其他失败同形（`ProblemDetail` + `code`），而不是框架自己的 400 页面。

**5. 会员 id 先 trim。** `" m1 "` 与 `"m1"` 是同一个会员，否则上限与重复规则都能被前导空格绕过。

**6. `Period` → `Duration` 的显式转换。** 配置是 `Period`，而 `dueAt` 在 `Instant` 上计算，只能接受固定时长。
转换时拒绝含月/年的周期（`P1M` 没有固定天数），在启动期失败而不是静默变成 0 天。

## 偏差

- 计划未列但必要：`LoanService` 内新增私有 `toLoanDuration(Period)`，因为 `LibraryProperties` 暴露的是
  `Period` 而 `Loan.create` 接受 `Duration`（见取舍 6）。未改 `LibraryProperties` 本身。
- 未改 `Book`、`BookCopy`、`Loan`、两个仓储、`GlobalExceptionHandler`、`pom.xml`、`README.md`。
- **未提交代码**：按 `AGENTS.md` 的约束，AI 不执行 `git commit` / `git push`。

## 遗留

- 归还（issue 06）必须复用**同一个**锁实例，否则 ADR-0002 的原子性只覆盖借阅一半。目前锁是
  `LoanService` 的私有字段，issue 06 要么在同一服务里加 `returnLoan`，要么把锁提出来共享——这是 06 的
  第一个决策点。
- 并发借最后一本的实测留给 issue 07。
- README 未更新（08 收口）。

## Self-Check: PASSED

- `BorrowRule.java` / `BorrowContext.java` / `LoanLimitRule.java` / `DuplicateBookRule.java` / `LoanService.java` /
  `LoanController.java` / `BorrowResponse.java` — FOUND
- `BorrowRuleTest`(4) / `LoanServiceTest`(10) / `LoanControllerTest`(6) — FOUND，全绿
- `issues/05-borrow.md` — `Status: done`，五条验收标准已勾选
