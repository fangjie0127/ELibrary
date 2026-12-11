# E-Library Service

## What This Is

一个内存实现的电子图书馆借阅服务：读者浏览书目、按关键字搜索、打开详情看清每本副本的状态、借出某本
书的一本副本、再归还它。没有数据库、没有认证，数据重启即丢——这是有意的范围控制。

它同时是一份**后端 take-home 作业的交付物**：评审看的不是功能数量，而是应用架构、领域建模、API 设计、
代码组织、错误处理与可维护性。因此每个非显然的取舍都必须写进 README 与 ADR，让评审能评判取舍而不是靠猜。

## Core Value

三条借阅不变式（不超借某一本副本、每位会员最多 5 条在借、同一书目不得有两条在借）在领域模型内部、并在
同一把锁内原子地成立——规则落在模型里，而不是散落在 Controller 里。这是评审唯一无法用"多写几个功能"
替代的东西。

## Requirements

### Validated

- [x] **REQ-browse-books** — 书目列表：分页 + 关键字过滤（书名/作者/ISBN，不区分大小写），每条带总副本数与可借副本数
- [x] **REQ-book-detail** — 书目详情：简介 + 带状态的副本列表，不存在时 404 `BOOK_NOT_FOUND`
- [x] **REQ-borrow-book** — 借阅：`X-Member-Id` 头、201 + `Location`、确定性副本选取、三条不变式与对应 409
- [x] **REQ-return-loan** — 归还：仅本人可还（403）、拒绝二次归还（409）、归还后副本立刻可借
- [x] **REQ-my-loans** — 我的在借：仅调用者、最新在前、读取时补书名作者、已归还的不出现

### Active

(None — v1 已交付；后续扩展见 `REQUIREMENTS.md` 的 v2 与 `README.md` 的「扩展性」)

### Out of Scope

- **认证与授权方案** — 身份只是 `X-Member-Id` 头，可被伪造；题目禁止引入 Spring Security 或任何登录体系，
  因此没有可"未授权"的主体，缺少头返回 400 而非 401
- **持久化（数据库 / JPA / Redis）** — 内存实现是题目明确的范围控制；重启即回到种子数据
- **逾期处理（罚金、提醒、续借、预约排队）** — `dueAt` 只记录与展示，不参与任何规则
- **正文阅读（渲染 / 下载 / 流式传输）** — `Book` 只描述书目元数据，不持有文件
- **期刊等其它资源类型建模** — `Book` 是唯一资源类型，期刊只是 `category` 的一个取值
- **书目管理写接口（增删改、调整副本数）** — 目录只来自种子数据；加它需要一个新的 `BookCommandService`，
  属于扩展点而非本次范围
- **游标分页、排序参数、按分类或年份过滤** — 偏移分页 + `size` 上限 100 足够，加参数会稀释"越界即拒绝"的清晰度
- **事件溯源、CQRS、六边形全套、微服务拆分、压测** — 超出题目范围的过度设计

## Context

**仓库真实状态：v1 已交付。** 五个功能全部实现并通过 HTTP 调通，`./mvnw test` 全绿（19 个测试类、
119 个用例：116 个 `@Test` + 3 条 ArchUnit 规则）。`main` 分支已有 11 个 commit；`issues/01`–`08` 全部
`Status: done`。工作区仍有 issue 04–08 的未提交改动，提交由用户手动完成。

`README.md` 现在描述的就是实际行为；`spec/` 与 `docs/adr/0001`–`0005` 是设计与决策记录，其中 ADR-0005
（仓储交出独立副本）是实现过程中新增的。规划阶段的"已知陷阱"全部已消化，处置方式见
`.planning/codebase/CONCERNS.md` 的「已解决」一节。

**遗留待办**（不阻塞交付）：

- `docs/adr/0001`–`0005` 仍无 `Status` 行，ingest 因此把决策记为 `proposed`（`INGEST-CONFLICTS.md` WARNING 2）
- `.planning/` 的其余文件已按 2026-12-11 的真实代码校正；`quick/` 下的历史任务记录保持原样

**术语契约**：`GLOSSARY.md` 定义 Book、BookCopy、Availability、Loan、Active Loan、Member，并排除
"inventory""stock""checkout""库存量""借书记录""读者""用户"。代码与文档统一用契约里的词；Member 不是实体。

**交付物**：源码 + `README.md`（运行方式、API 表格、一段最终触发 409 的 curl 演示、业务假设、设计取舍、
扩展点、有意未做的部分）+ 五个 ADR（`docs/adr/0001`–`0005`）+ `GLOSSARY.md`。

## Constraints

- **Timeline**: 硬预算 4–6 小时 — 只做五个必需功能；任何"顺手多做一点"都在消耗交付时间，不做
- **Tech stack**: Java 25 + Spring Boot 4.2.0（MVC，非 WebFlux）+ Maven Wrapper — `pom.xml` 已定，
  版本由 parent BOM 管理，不逐个钉版本
- **Storage**: 进程内存（`ConcurrentHashMap` 或加锁集合），重启即丢 — 无数据库、无 JPA、无 Redis、无消息队列
- **Dependencies**: 实际只新增了 `archunit-junit5`（test scope）。`spring-boot-starter-validation` 规划过但
  **最终未引入**：没有请求体，分页上限来自配置，注解绑不上配置值；校验集中在 `BookQueryService`。理由已写进
  README 的「设计取舍」
- **API contract**: 前缀 `/api/v1`，资源名复数；所有失败经同一处理器输出 RFC 9457 `ProblemDetail`，
  带稳定 `code`；9 个错误码的状态映射固定（404/404/409×4/403/400×2）
- **Domain rules**: 借阅上限 5 与借期 14 天都是 `@ConfigurationProperties` 配置项，不是常量；副本选取确定性
  （`copyNo` 最小的可借副本）；规则只读、无副作用，状态变更发生在全部规则通过之后
- **Code organization**: 按功能分包（`book` / `loan` / `common`）；`common.error` 不依赖 Spring 与 HTTP 类型，
  依赖只允许 `common.web` → `common.error`；构造器注入、依赖 `final`、DTO 用 record、全程 `Instant`
- **Conventions**: 代码标识符、注释、测试名用英文，测试名 `shouldXxxWhenYyy`；文档（README、spec、ADR、
  GLOSSARY）用中文
- **Delivery**: `./mvnw test` 必须全绿，README 必须能让评审不写客户端就跑通五个功能

## Key Decisions

| Decision | Rationale | Outcome |
|----------|-----------|---------|
| D-01 副本作为 `Book` 聚合内的实体（ADR-0001） | 副本状态是唯一真相；`availableCopies` 派生而非存储，不可能与 Loan 记录不一致 | 已实现：`book/domain/Book.java`、`BookCopy.java` |
| D-02 借阅与归还共用一把进程级 `ReentrantLock`（ADR-0002） | 三条不变式跨 Book 与 Loan 两个集合，没有任何单个 key 能覆盖；全局锁从结构上不可能死锁 | 已实现：`loan/application/LoanService.java`；并发测试证明恰好 1 个成功 |
| D-03 `LoanService` 直接依赖 `BookRepository`（ADR-0003） | `Book.lendCopy()` 属于聚合而不属于 `BookService`；两个功能包就引入端口是仪式感 | 已实现；`ArchitectureTest` 只禁止 Controller 直连仓储 |
| D-04 借阅前置条件实现为可组合的 `BorrowRule`（ADR-0004） | 新增一条规则是新增一个类，借阅流程、Controller、错误处理都不动 | 已实现：`LoanLimitRule`、`DuplicateBookRule`，顺序即短路顺序 |
| D-05 错误码 → HTTP 映射用穷尽 `switch`，不用 `Map` | `Map` 漏项运行期退化成 500，恰是「扩展点」段落承诺要避免的 | 已实现：`GlobalExceptionHandler.statusOf`，无 `default` 分支 |
| D-06 校验失败返回 400 `VALIDATION_FAILED`，越界分页参数被拒绝而非钳制 | 评审要看得出客户端错误；静默钳制会让调用方长期不知道自己越界 | 已实现：`BookQueryService.resolvePage/resolveSize`，无 Bean Validation |
| D-07 仓储保存与返回独立副本，改动必须显式 `save`（ADR-0005） | 内存实现要与未来的 SQL 行为一致；否则"忘记 save"在此隐形、切库才暴露 | 已实现：两个 `InMemory*Repository` 与 `LoanService` 的保存路径 |

<decisions>

## 已记录的设计决策（来自 ADR）

> **状态说明**：`docs/adr/0001`–`0005` 五个源文件都没有 `Status` 行，`docs/adr/` 下也没有索引文件，
> 因此 ingest 把它们记为 `proposed`。实现已完成并遵循这五条决策（见 Key Decisions 表），但**源文件仍缺
> `Status`**——补 `Status: Accepted` 后重跑 ingest 可升级为锁定决策（`INGEST-CONFLICTS.md` WARNING 2）。

### 领域建模

- **D-01:** 每个 `Book` 持有一组 `BookCopy`，副本自身携带 `AVAILABLE` / `ON_LOAN` 状态；`totalCopies` 与
  `availableCopies` 每次读取时从这组副本中数出来，永不作为字段存储。副本作为实体把借阅不变式留在聚合内部
  ——`Book.lendCopy()` 不可能把已经借出的副本再发一次。
  — 来源：`docs/adr/0001-book-copies-as-entities.md`（status: proposed，源无 Status 字段）
  — 被否掉的方案：只在 Book 上放一个 `availableCopies` 计数（会成为与 Loan 不一致的第二份真相）；
  副本无状态、完全从 Loan 存储推导（真相唯一，但 Book 聚合就得依赖 Loan 仓储才能回答"能不能借出"）

### 并发

- **D-02:** 借阅与归还都在借阅应用服务持有的同一个 `ReentrantLock` 内执行，尽管底层集合本身是并发的。
  三条必须原子成立的不变式都在这一个临界区内检查并落实。临界区内只做校验与写入；DTO 组装、时间格式化、
  书名拼接在锁外做。
  — 来源：`docs/adr/0002-global-lock-for-borrow-and-return.md`（status: proposed）
  — 被否掉的方案：按书加锁（按会员的规则跨书，需要第二把锁与加锁顺序约定）；无锁 `compute`
  （只对单个 key 原子，而一次借阅同时动 Book、Loan 存储和会员规则）
  — 后果：借阅与归还全局串行；真实系统会把不变式下沉到数据库行锁或乐观锁并去掉这把锁

### 包边界

- **D-03:** `LoanService` 直接依赖 `BookRepository`（及其后的 `Book` 聚合）翻转副本状态，不经过
  `BookService`，也不引入借阅包自有的端口接口。这是对"包之间只通过 Service 交互"约定的**有意偏离**。
  — 来源：`docs/adr/0003-loan-service-uses-book-repository.md`（status: proposed）
  — 被否掉的方案：走 `BookService`（会让它长出只为别的包存在的方法）；`BookLender` 端口 + 适配器
  （在只有两个功能包的代码库里是仪式感）
  — 后果：`book` 包的仓储接口成为其公开接口的一部分；出现第三个使用方时才是引入端口的时机

### 借阅规则

- **D-04:** 按会员的规则——在借上限、同一书目不得重复在借——各自实现为一个 `BorrowRule`，由 `LoanService`
  持有一个按顺序执行的列表。每条规则只读，通过则返回、不通过则抛携带 `ErrorCode` 的领域异常；所有状态变更
  发生在全部规则通过之后。副本是否可借**不属于** `BorrowRule`——它是 `Book` 聚合自身的不变式。
  — 来源：`docs/adr/0004-borrow-rules-as-composable-units.md`（status: proposed）
  — 被否掉的方案：三条判断内联在服务方法里（每加一条都要改同一段临界区，且无法单独测试）；通用规则引擎
  + SPI（对两个规则的规模是仪式感）；下沉进 `Book` 聚合（按会员的规则跨书目，`Book` 看不到会员的全部借阅）
  — 后果：列表顺序即短路顺序，新增规则必须想清楚排在哪；规则不得有副作用

</decisions>

## Evolution

每个 phase 转换后：

1. 需求被推翻？→ 移入 Out of Scope 并写原因
2. 需求被验证？→ 移入 Validated 并标注 phase
3. 出现新需求？→ 加入 Active（但先问它是否在 4–6 小时预算内）
4. 有新决策？→ 补进 Key Decisions 表与 `<decisions>` 块
5. "What This Is" 是否仍然准确？→ 漂移就改

---
*Last updated: 2026-12-11 after v1 delivery（按真实代码校正）*
