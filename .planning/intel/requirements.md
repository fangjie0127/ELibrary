# Requirements

> 来源说明：本次 ingest 集合中没有 PRD。以下 5 条需求由 SPEC
> （`spec/电子图书馆服务-20261210-1955.md`）的功能范围与 API 段派生，验收标准逐条对应该文档的
> 端点定义、借阅规则与错误码映射，未添加文档中不存在的要求。30 条用户故事原文另见 `context.md`。

## REQ-browse-books
- source: spec/电子图书馆服务-20261210-1955.md（用户故事 1–5、24；API 段 `GET /api/v1/books`）
- description: 读者可以列出馆内书目并分页浏览，按关键字在书名、作者、ISBN 中做不区分大小写的搜索；每条书目展示总副本数与可借副本数，以便一眼判断能不能借。
- acceptance: `GET /api/v1/books` 接受 `page`/`size`（默认 20，上限 100）与可选 `q`；`q` 对书名、作者、ISBN 做不区分大小写的匹配；响应包含内容以及 `page`、`size`、`totalElements`、`totalPages`（不返回裸数组）；越界的分页参数被拒绝而非被静默钳制；每条书目可见总副本数与可借副本数。
- scope: book 查询

## REQ-book-detail
- source: spec/电子图书馆服务-20261210-1955.md（用户故事 6–7；API 段 `GET /api/v1/books/{id}`）
- description: 读者可以打开某本书的详情，读到简介，并看到每本副本及其状态，以便在决定前看清到底有几本在外面。
- acceptance: `GET /api/v1/books/{id}` 额外返回简介以及带状态的副本列表（`AVAILABLE` / `ON_LOAN`）；书目不存在时返回 404 且错误码为 `BOOK_NOT_FOUND`。
- scope: book 查询

## REQ-borrow-book
- source: spec/电子图书馆服务-20261210-1955.md（用户故事 8–12、22、30；API 段 `POST /api/v1/books/{bookId}/loans`；「借阅规则」段）
- description: 读者可以在一次请求中借出某书目的一本副本，响应告知拿到的是哪一本副本、什么时候到期；所有副本借出、达到上限、重复借同一书目时都被明确告知原因。
- acceptance: `POST /api/v1/books/{bookId}/loans`，无请求体，会员身份取自 `X-Member-Id` 头；成功返回 201 并带指向新借阅的 `Location` 头；副本选取确定性（`copyNo` 最小的可借副本）；全部副本已借出 → 409 `BOOK_NOT_AVAILABLE`；达到每位会员 5 条在借上限 → 409 `LOAN_LIMIT_REACHED`；同一会员对同一书目已有在借记录 → 409 `DUPLICATE_ACTIVE_LOAN`；缺少会员头 → 400 `INVALID_MEMBER_ID`；并发借最后一本副本时恰好一个成功、一个冲突。
- scope: loan 写入、借阅不变式

## REQ-return-loan
- source: spec/电子图书馆服务-20261210-1955.md（用户故事 15–18；API 段 `POST /api/v1/loans/{loanId}/return`）
- description: 读者通过引用借阅记录来归还，以便"还的是哪一本"没有歧义；归还后该副本立刻恢复可借，且归还别人的借阅记录或重复归还会被拒绝。
- acceptance: `POST /api/v1/loans/{loanId}/return`，会员身份取自请求头，返回 200 与更新后的借阅；只有借阅人本人可归还，否则 403 `LOAN_NOT_OWNED`；同一借阅记录二次归还 → 409 `LOAN_ALREADY_RETURNED`；借阅不存在 → 404 `LOAN_NOT_FOUND`；归还后该副本状态回到 `AVAILABLE`。
- scope: loan 写入、副本状态迁移

## REQ-my-loans
- source: spec/电子图书馆服务-20261210-1955.md（用户故事 13–14；API 段 `GET /api/v1/loans`）
- description: 读者一次请求看到自己当前持有的全部借阅，含书名与到期日，以便决定先还哪本；已归还的借阅从该列表中消失，以便它反映真正持有的东西。
- acceptance: `GET /api/v1/loans` 仅返回调用者（`X-Member-Id`）的在借记录，最新的在前；读取时补上书名与作者（不在借阅上冗余存储）；已归还的记录不出现在结果中。
- scope: loan 查询
