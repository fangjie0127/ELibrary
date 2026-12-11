# Decisions

> 状态说明：ingest 时 4 个 ADR 源文件均无 YAML frontmatter、无 `Status` 行，`docs/adr/` 下也没有索引文件，
> 因此 `status` 一律记为 `proposed`（源缺失即标记缺失，未臆造 `Accepted`）。若这些决策实际已采纳，
> 请补 `Status` 后重跑 ingest —— 届时它们应按锁定决策处理。
>
> **2026-12-11 校正**：实现期新增了 ADR-0005（仓储交出独立副本），已补在文末；五个 ADR 至今仍无
> `Status` 行。五条决策均已在代码中落地（见 `../../PROJECT.md` 的 Key Decisions 表）。

## ADR-0001: 把副本建模为 Book 聚合内的实体
- source: docs/adr/0001-book-copies-as-entities.md
- status: proposed (源无 Status 字段)
- decision: 每个 Book 持有一组 BookCopy，副本自身携带 `AVAILABLE` / `ON_LOAN` 状态；`availableCopies` 每次读取时从这组副本中数出来，永不作为字段存储。副本作为实体把借阅不变式留在聚合内部——`Book.lendCopy()` 不可能把已经借出的副本再发一次。
- scope: Book 聚合、BookCopy、availableCopies、Loan 仓储、借阅不变式、对外 API 的副本身份

## ADR-0002: 借阅与归还用一把全局锁保护
- source: docs/adr/0002-global-lock-for-borrow-and-return.md
- status: proposed (源无 Status 字段)
- decision: 借阅与归还都在借阅应用服务持有的同一个 `ReentrantLock` 内执行，尽管底层集合本身是并发的。所有必须原子成立的不变式——不超借某一本副本、会员不超上限、同一书目不存在两条在借记录——都在这一个临界区内检查并落实。
- scope: 借阅 (borrow)、归还 (return)、ReentrantLock 全局锁、不变式（不超借、会员上限、同一书目唯一在借记录）、并发控制策略

## ADR-0003: 借阅服务直接使用书目仓储
- source: docs/adr/0003-loan-service-uses-book-repository.md
- status: proposed (源无 Status 字段)
- decision: `LoanService` 直接依赖 `BookRepository`（以及其后的 `Book` 聚合）来翻转副本状态，而不经过 `BookService`，也不引入借阅包自有的端口接口。这是对"包之间只通过 Service 交互"约定的有意偏离：借阅是编排两个聚合的应用服务，它需要的聚合行为 `Book.lendCopy()` 属于 `Book` 而不属于 `BookService`。
- scope: LoanService、BookRepository、Book 聚合、Book.lendCopy()、包边界、借阅

## ADR-0004: 借阅前置条件建模为可组合的规则
- source: docs/adr/0004-borrow-rules-as-composable-units.md
- status: proposed (源无 Status 字段)
- decision: 按会员的规则——在借上限、同一书目不得重复在借——各自实现为 `BorrowRule`，由 `LoanService` 持有一个按顺序执行的列表。每条规则只读，通过则返回、不通过则抛携带 `ErrorCode` 的领域异常；所有状态变更发生在全部规则通过之后。
- scope: BorrowRule、LoanService、借阅前置条件、在借上限、重复在借、领域异常 ErrorCode

## ADR-0005: 仓储交出独立副本，保存才生效
- source: docs/adr/0005-repositories-hand-out-copies.md
- status: proposed (源无 Status 字段)
- decision: 两个内存仓储的 `save` 存一份 `Book.copy()` / `Loan.copy()`，查询返回另一份副本；"改了对象"不等于"存了对象"，只有显式 `save` 才生效。这条规则是为未来的 SQL 实现挑的，不是内存实现的技术细节。
- scope: InMemoryBookRepository、InMemoryLoanRepository、Book.copy()、Loan.copy()、LoanService 的保存路径、切库行为
