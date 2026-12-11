---
phase: 261211-bq4-issue-04-book-query-api
plan: 01
subsystem: api
tags: [rest, paging, dto, validation, problem-detail]
status: complete
dependency_graph:
  requires:
    - Book / BookCopy aggregate (issue 02)
    - BookRepository + InMemoryBookRepository (issue 03)
    - PageResponse / ErrorCode / LibraryException / GlobalExceptionHandler (issue 01)
  provides:
    - GET /api/v1/books (paged, keyword-filtered)
    - GET /api/v1/books/{bookId} (with per-copy status)
    - BookQueryService (paging policy + DTO assembly)
  affects:
    - issue 07 (integration tests will exercise these endpoints end to end)
    - issue 08 (README needs the curl examples for both endpoints)
tech_stack:
  added: []
  patterns:
    - package-by-feature with application service owning query policy
    - record DTOs with static from(...) factories; domain never serialized
    - LibraryException(VALIDATION_FAILED) instead of silent clamping
key_files:
  created:
    - src/main/java/com/example/elibrary/book/application/BookQueryService.java
    - src/main/java/com/example/elibrary/book/web/BookController.java
    - src/main/java/com/example/elibrary/book/web/BookSummaryResponse.java
    - src/main/java/com/example/elibrary/book/web/BookDetailResponse.java
    - src/main/java/com/example/elibrary/book/web/CopyResponse.java
    - src/test/java/com/example/elibrary/book/application/BookQueryServiceTest.java
    - src/test/java/com/example/elibrary/book/web/BookControllerTest.java
  modified:
    - src/main/java/com/example/elibrary/common/web/GlobalExceptionHandler.java
    - issues/04-book-query-api.md
decisions:
  - D-bq4-1: paging defaults (0/20) and the 100 cap live in BookQueryService, not the controller, so the rules hold for any caller
  - D-bq4-2: out-of-range page/size throws LibraryException(VALIDATION_FAILED); never clamped, because a shortened page looks like a correct answer to a wrong question
  - D-bq4-3: summary and detail are separate records with repeated fields rather than a nested summary, keeping the JSON flat and the two shapes genuinely different
  - D-bq4-4: CopyResponse.status is a String, not the CopyStatus enum, so the JSON contract does not follow an enum rename
  - D-bq4-5: added MethodArgumentTypeMismatchException -> 400 mapping, because the new endpoints accept typed path/query values and a malformed one would otherwise surface as 500
metrics:
  duration: "~25 min"
  completed: 2026-12-11
  tasks: 2
  files: 9
  commits: 0
requirements: [REQ-browse-books, REQ-book-detail]
---

# Quick Task 261211-bq4: 书目查询 API（列表与详情）

两个只读端点落地：分页 + 关键字过滤的书目列表，以及带每本副本状态的详情。
分页策略（默认 20、上限 100、`page` 不得为负）与 DTO 组装都在应用服务里，控制器只做转发。

## 交付物

| 文件 | 作用 |
|---|---|
| `book/application/BookQueryService` | `search(keyword, page, size)` 规整分页并组装 `PageResponse`；`findById` 未知 id 抛 `BOOK_NOT_FOUND` |
| `book/web/BookController` | `GET /api/v1/books`、`GET /api/v1/books/{bookId}`，两个方法各一行委托 |
| `book/web/BookSummaryResponse` | 列表行：8 个字段，不含 `description` / `copies` |
| `book/web/BookDetailResponse` | 详情：summary 字段 + `description` + `copies`（字段平铺，不嵌套 summary） |
| `book/web/CopyResponse` | `copyId` / `copyNo` / `status`，`status` 为字符串 |
| `common/web/GlobalExceptionHandler` | 新增 `MethodArgumentTypeMismatchException` → 400 `VALIDATION_FAILED` |

## 测试

新增 18 个测试，全部 `shouldXxxWhenYyy` 命名：

| 测试类 | 数量 | 覆盖 |
|---|---|---|
| `BookQueryServiceTest` | 8 | 缺省分页 = 第 0 页 / 20 条；`page<0`、`size<1`、`size>100` 抛 `VALIDATION_FAILED`；跨页 `totalElements`/`totalPages`；summary 字段映射；detail 副本状态（`ON_LOAN`/`AVAILABLE`）；未知 id 抛 `BOOK_NOT_FOUND` |
| `BookControllerTest` | 10 | 分页元数据；`q` 命中书名与作者；`size=101` 与 `page=-1` 返回 400；`page=abc` 返回 400（类型转换）；列表无 `description`/`copies`；详情副本状态；未知 id 404 + `code=BOOK_NOT_FOUND`；非 UUID 路径段 400 |

`./mvnw test`：**76 tests, 0 failures, 0 errors**（此前 58，新增 18）。

## 真实 HTTP 冒烟

启动应用后实测（`BookSeeder` 生效，9 本书目）：

| 请求 | 结果 |
|---|---|
| `GET /api/v1/books?size=2` | 200，`page=0,size=2,totalElements=9,totalPages=5`，首条 Clean Code |
| `GET /api/v1/books?q=Clean` → 详情 | 200，含 `description` 与 3 条 `copies`（`copyNo` 1..3，均 `AVAILABLE`） |
| `GET /api/v1/books?size=101` | 400，`code=VALIDATION_FAILED` |
| `GET /api/v1/books/{随机 UUID}` | 404 |
| `GET /api/v1/books/abc` | 400 |

## 关键设计取舍

**1. 分页策略在服务里，不在控制器里。** 默认值与上限是业务规则，任何调用方都该拿到同一套行为；
放在控制器里意味着换一个入口就要复制一遍。

**2. 越界参数抛异常，不钳制。** 钳制会让 `size=101` 静默变成 100，客户端以为自己拿到了请求的东西。
spec 用户故事 24 明确要求"被拒绝而不是被静默钳制"。

**3. 列表与详情是两个独立 record，字段平铺重复。** 用嵌套 `summary` 会让 JSON 多一层，
客户端也无法用同一套字段名处理两种响应。重复 8 个字段的代价换来扁平契约。

**4. `CopyResponse.status` 用 `String`。** 直接把 `CopyStatus` 枚举放进 DTO 会让 JSON 契约随枚举重命名而变，
而 `status` 是客户端要分支判断的字段。

**5. 新增类型转换错误的 400 映射。** 新端点接受 `Integer page/size` 与 `UUID bookId`，`?page=abc` 或
`/books/abc` 原本会落到通用 `Exception` 分支变成 500 —— 那是错误的语义，也会掩盖客户端错误。
这是本任务范围内唯一改动 `common/` 的地方。

## 偏差

- 计划里没有的改动：`GlobalExceptionHandler` 新增一个 `@ExceptionHandler`（理由见取舍 5）。
- 未改 `pom.xml`、`Book`、`BookCopy`、`BookRepository`、`InMemoryBookRepository`、`PageResponse`、`README.md`。
- **未提交代码**：按 `AGENTS.md` 新增的约束，AI 不执行 `git commit` / `git push`，改动留待用户审阅后手动提交。

## 遗留

- README 的 curl 示例与业务假设章节未更新，按 issue 08 收口。
- 未加 `@WebMvcTest` 版本：本任务用 `standaloneSetup` + 真实服务 + 真实仓储，覆盖了同样的状态码与错误体，
  且能同时验证服务层校验；端到端流程测试留给 issue 07。

## Self-Check: PASSED

- `BookQueryService.java` / `BookController.java` / `BookSummaryResponse.java` / `BookDetailResponse.java` / `CopyResponse.java` — FOUND
- `BookQueryServiceTest.java` / `BookControllerTest.java` — FOUND，8 + 10 全绿
- `issues/04-book-query-api.md` — `Status: done`，三条验收标准已勾选
