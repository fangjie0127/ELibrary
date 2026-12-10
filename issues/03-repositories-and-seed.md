# 03 — 仓储与种子数据

Status: done
Blocked by: 02
Commit: 8f8a41f

## 目标

为两个聚合各提供一个接口 + 内存实现，并让应用启动时就有可浏览的书目。

## 交付物

- `book/domain/BookRepository`（接口）+ `book/infrastructure/InMemoryBookRepository`：
  - `Optional<Book> findById(UUID id)`
  - `List<Book> search(String keyword, int page, int size)` 与 `long countMatching(String keyword)`
  - `void save(Book book)`
  - `ConcurrentHashMap<UUID, Book>` 存储；关键字匹配对 title/author/isbn 做不区分大小写的 contains，
    `null`/空白视为不过滤。
- `loan/domain/LoanRepository`（接口）+ `loan/infrastructure/InMemoryLoanRepository`：
  - `Optional<Loan> findById(UUID id)`
  - `List<Loan> findActiveByMemberId(String memberId)`（按 `borrowedAt` 倒序）
  - `long countActiveByMemberId(String memberId)`
  - `boolean existsActiveByMemberIdAndBookId(String memberId, UUID bookId)`
  - `void save(Loan loan)`
- `book/infrastructure/BookSeeder`：`@Profile("!test")`，插入 8–10 本真实书目，每本 1–3 个副本，
  **不插入任何借阅**。两个刻意的样本：
  - 至少一本 `totalCopies=1`，用于演示借光后的 409
  - 至少一本 `category` 为期刊，用来证明"期刊只是分类取值"这条简化不是空话

## 验收标准

- [x] 启动后 `GET /api/v1/books`（04 完成后）能看到种子书目
- [x] 测试环境下 seeder 不运行
- [x] `search` 大小写不敏感，能命中作者与 ISBN
- [x] 仓储接口只声明上述业务查询，不出现通用 CRUD 方法

## 备注

内存仓储本身就是"存储是临时的"这一事实的载体；接口存在的意义是让应用服务能在无 Spring 的情况下被单测。
