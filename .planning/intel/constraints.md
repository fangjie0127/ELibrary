# Constraints

## REST API 契约
- source: spec/电子图书馆服务-20261210-1955.md（「API」段）
- type: api-contract
- content:
  基础路径 `/api/v1`；资源名用复数；借阅与归还是子资源上的动作。
  `GET /api/v1/books` —— page/size（默认 20，上限 100），可选 `q`，对书名、作者、ISBN 做不区分大小写的匹配；响应包含内容以及 page、size、totalElements、totalPages。
  `GET /api/v1/books/{id}` —— 额外返回简介，以及带状态的副本列表。
  `POST /api/v1/books/{bookId}/loans` —— 无请求体；会员身份取自 `X-Member-Id` 头；201 并带指向新借阅的 `Location`。
  `POST /api/v1/loans/{loanId}/return` —— 会员身份取自请求头；只有借阅人本人可归还；200 并返回更新后的借阅。
  `GET /api/v1/loans` —— 仅返回调用者的在借记录，最新的在前，读取时补上书名与作者（不在借阅上冗余存储）。
  不提供书目的写接口；目录只来自种子数据。

## 错误响应与 ErrorCode → HTTP 映射
- source: spec/电子图书馆服务-20261210-1955.md（「错误处理」段）
- type: api-contract
- content:
  所有失败经由同一个异常处理器输出 RFC 9457 的 `ProblemDetail`；堆栈与内部异常信息绝不返回给客户端。
  `ErrorCode` 是纯枚举：只有错误码本身与默认消息，不引用任何 HTTP 类型、不依赖 Spring。领域异常只携带 `ErrorCode`，因此领域包在编译期就无法表达状态码。
  "错误码 → HTTP 状态"的映射只存在于 web 层，由 `GlobalExceptionHandler` 内的私有映射完成，不外泄成公共 API。
  映射表：BOOK_NOT_FOUND (404)、LOAN_NOT_FOUND (404)、BOOK_NOT_AVAILABLE (409)、LOAN_LIMIT_REACHED (409)、DUPLICATE_ACTIVE_LOAN (409)、LOAN_ALREADY_RETURNED (409)、LOAN_NOT_OWNED (403)、INVALID_MEMBER_ID (400)、VALIDATION_FAILED (400)。
  缺少会员头返回 400 而非 401（这里没有可"未授权"的认证方案）。403 是对题目建议状态码清单的有意补充。

## 领域模型与不变式
- source: spec/电子图书馆服务-20261210-1955.md（「实现决策 · 领域模型」段）；ADR-0001
- type: schema
- content:
  `Book` 是聚合根：id、书名、作者、ISBN、分类、出版年份、简介，以及它的 `BookCopy` 集合。`totalCopies` 与 `availableCopies` 在读取时派生，永不存储（ADR-0001）。
  `BookCopy` 是实体，自带 id、书内序号 `copyNo`，状态为 `AVAILABLE` 或 `ON_LOAN`。
  `Book` 提供 `lendCopy()`（返回 `copyNo` 最小的可借副本，无可借则抛"不可借"领域异常）与 `returnCopy(copyId)`。
  `Loan` 是独立聚合根：id、bookId、copyId、copyNo、memberId、borrowedAt、dueAt、returnedAt，以及 `LoanStatus`（`ACTIVE` / `RETURNED`）。状态与 `returnedAt` 只能通过一个 `return` 方法同时变更，该方法拒绝二次归还。
  `Member` 不是实体，仅作为请求携带的标识符存在。
  领域类型不带任何框架注解，只依赖 `java.time`。

## 借阅规则与配置
- source: spec/电子图书馆服务-20261210-1955.md（「实现决策 · 借阅规则」段）；ADR-0004
- type: nfr
- content:
  每位会员最多 5 条在借；借期 14 天。两者都是配置项，不是常量。
  `dueAt` 只记录与展示，不参与任何规则：没有逾期状态、没有罚金、没有定时任务，逾期的副本也不会被视为已归还。
  同一会员对同一书目不得同时持有两条在借记录。
  副本选取是确定性的（`copyNo` 最小的可借副本）。
  按会员的规则以独立的 `BorrowRule` 实现存在（`LoanLimitRule`、`DuplicateBookRule`），由 `LoanService` 在锁内按固定顺序依次执行；新增一条规则是新增一个类，借阅流程不动。
  规则只读、无副作用：所有状态变更发生在全部规则通过之后。副本是否可借不属于 `BorrowRule`——它是 `Book` 聚合自身的不变式，由 `lendCopy()` 保证。

## 并发
- source: spec/电子图书馆服务-20261210-1955.md（「实现决策 · 并发」段）；ADR-0002
- type: nfr
- content:
  借阅与归还都在一个进程级锁内执行，覆盖副本状态变更、借阅写入以及按会员的规则校验（ADR-0002）。并发借最后一本副本时，恰好一个成功、一个冲突。
  临界区内只做校验与写入，规则实现不读外部状态、不发事件，因此锁内不存在会阻塞的调用。
  ADR-0002 的后果：借阅与归还服务全局串行；真实系统会把这些不变式下沉到数据库（行锁或乐观锁）并去掉这把锁。

## 包结构与依赖方向
- source: spec/电子图书馆服务-20261210-1955.md（「实现决策 · 代码组织」段）；ADR-0003
- type: nfr
- content:
  按功能分包（`book`、`loan`）外加 `common`；每个功能包内部再分 web、application、domain、infrastructure，不留空层。
  `common` 内部按依赖方向切两半：`common.error` 只放 `ErrorCode` 与领域异常基类，不依赖 Spring、不引用 HTTP 类型；`common.web` 放 `@RestControllerAdvice` 与状态码映射表。依赖只能从 `common.web` 指向 `common.error`，反向不允许。
  跨包访问：借阅应用服务直接使用书目仓储与 `Book` 聚合，这是对"只通过 Service 交互"约定的有意偏离（ADR-0003）。
  仓储是接口 + 内存实现；接口只声明功能真正需要的查询，不做通用 CRUD 面。
  构造器注入、依赖 `final`、DTO 用 record、全程 `Instant`，并注入 `Clock` 以便借期规则可测。

## 新增依赖
- source: spec/电子图书馆服务-20261210-1955.md（「代码组织」末条、「测试决策」例外条）
- type: nfr
- content:
  新增 `spring-boot-starter-validation`；DTO 上加约束，校验失败由一个处理器统一映射。
  新增 `archunit-junit5` 测试依赖：一个 ArchUnit 测试断言依赖方向——`domain` 不依赖 Spring 与 web 包、`common.error` 不依赖 `common.web`、Controller 不直接使用 Repository。约定被违反时构建失败，而不是等评审发现。
  两项新增依赖的理由均为"约定要能被构建验证"，需在 README 的取舍部分说明。
  *2026-12-11 校正*：实际只引入了 `archunit-junit5`。validation 被撤销（无请求体、上限来自配置），
  校验留在 `BookQueryService` 与 `LoanService.requireMemberId`；理由见 README「设计取舍」。

## 测试策略
- source: spec/电子图书馆服务-20261210-1955.md（「测试决策」段）
- type: nfr
- content:
  只断言外部可观察行为：HTTP 上的状态码与响应体，或聚合操作的结果。不读私有字段，不断言"某个方法被调用过"。
  接缝 1（主接缝）—— HTTP：每个 Controller 用 `@WebMvcTest` + `MockMvc`，外加一个 `@SpringBootTest` 端到端流程（浏览 → 借 → 查在借 → 还 → 再借）。
  *2026-12-11 校正*：实际未用 `@WebMvcTest` 切片，改用 `MockMvcBuilders.standaloneSetup` 接真实
  service 与内存仓储（切片需要 mock，而项目不用 Mockito）；端到端用 `@SpringBootTest` +
  `webAppContextSetup`。分层与断言范围不变。
  接缝 2 —— 聚合 API（纯 JUnit）：副本选取顺序、归还后恢复可借、拒绝二次归还；借阅应用服务在接缝 2 上用内存仓储测试。
  一个并发测试：十个线程同时借最后一本副本，恰好一个成功。这是锁确实起作用的唯一证据，不可省。
  例外：一个 ArchUnit 测试断言包依赖方向（测结构而非行为）。
  不设覆盖率目标，不为 getter、record 或框架装配写测试。命名沿用 `shouldXxxWhenYyy`。

## 种子数据
- source: spec/电子图书馆服务-20261210-1955.md（「种子数据」段）
- type: schema
- content:
  一个非测试环境的 seeder 插入 8–10 本真实书目，每本 1–3 个副本；其中至少一本的 `category` 为期刊，用来证明"资源类型只是分类取值"这条简化不是空话。不预置借阅，因此每位会员初始书架为空，"借光"状态要靠借阅操作达成。

## 明确不在范围内
- source: spec/电子图书馆服务-20261210-1955.md（「不在范围内」段）
- type: nfr
- content:
  认证、授权方案、token、会话，以及任何 Member 实体或管理接口。
  持久化：无数据库、无 JPA、无 Redis、重启即丢。
  逾期处理：无罚金、无提醒、无续借、无预约排队。
  阅读本身：不提供正文阅读、内容渲染、下载或流式传输接口；`Book` 只描述书目元数据，不持有文件。
  期刊等其它资源类型：`Book` 是唯一资源类型，期刊只是 `category` 的一个取值，不建 `Periodical`、不建期号/卷号模型。
  书目的管理写接口（新增/修改/删除书目、调整副本数）。
  游标分页、排序参数、按分类或年份过滤。
  事件溯源、CQRS、六边形端口适配器、微服务拆分、压测。
