# 04 — 书目查询 API：列表与详情

Status: done
Blocked by: 03

## 目标

两个只读接口：分页 + 关键字过滤的列表，以及带副本状态的详情。

## 交付物

- `book/application/BookQueryService`：负责分页参数规整（`size` 默认 20、上限 100、`page` 不得为负）与 DTO 组装。
- `book/web/BookController`：
  - `GET /api/v1/books?page&size&q` → 200 `PageResponse<BookSummaryResponse>`
  - `GET /api/v1/books/{bookId}` → 200 `BookDetailResponse`，404 `BOOK_NOT_FOUND`
- DTO（record，放在 `book/web`）：
  - `BookSummaryResponse`：`id, title, author, isbn, category, publishedYear, totalCopies, availableCopies`
  - `BookDetailResponse`：以上字段 + `description` + `copies: List<CopyResponse{copyId, copyNo, status}>`
- 参数校验：`size` 越界（<1 或 >100）与 `page<0` 返回 400 `VALIDATION_FAILED`，**不静默钳制**。

## 验收标准

- [x] `BookControllerTest`：列表返回分页元数据且 `totalElements` 正确；`q` 命中书名与作者；`size=101` 返回 400；详情返回副本列表且状态正确；不存在的 id 返回 404 且 body 含 `code=BOOK_NOT_FOUND`
- [x] 列表响应中不出现 `description` 与 `copies`（与详情形成真实差异）
- [x] 响应是 DTO，不是领域对象

## 备注

分页元数据包一层对象而不是裸数组，是为了日后增加字段不构成破坏性变更。
