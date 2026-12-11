# E-Library Service

一个内存实现的电子图书馆借阅服务：浏览书目、查看详情、借书、还书、查看当前借阅。

## 运行

需要 JDK 25（`pom.xml` 中 `java.version=25`）。

```bash
./mvnw spring-boot:run      # 启动，http://localhost:8080
./mvnw test                 # 全部测试
```

端口写在 `src/main/resources/application.properties` 的 `server.port=8080`，不依赖框架默认值；改端口就改这一行。临时换端口可以覆盖：

```bash
./mvnw spring-boot:run -Dspring-boot.run.arguments=--server.port=9090
```

启动时会自动载入 8–10 本种子书目，因此第一个请求就有数据可看。

## 技术栈

| 项 | 选择 | 说明 |
|---|---|---|
| 语言 / 框架 | Java 25 + Spring Boot 4.2（Spring MVC） | 题目给定的骨架，未改动 |
| 存储 | 进程内存（`ConcurrentHashMap`） | 题目允许自行假设；无数据库意味着重启即丢，见「业务假设」。MySQL 的表结构与切换清单已提前备好，但当前未接入，见「扩展性」 |
| 校验 | 无额外依赖 | 没有请求体，入参只有查询参数与请求头；分页上限来自配置，注解无法绑定配置值，因此校验集中在应用服务一处，见「设计取舍」 |
| 结构测试 | `archunit-junit5`（test scope） | 只用于一条断言包依赖方向的测试，不进入运行时；见「扩展性」 |

## API

所有路径以 `/api/v1` 为前缀。需要身份的接口从请求头 `X-Member-Id` 读取会员标识（模拟认证，见「设计取舍」）。

| 方法 | 路径 | 说明 | 成功 |
|---|---|---|---|
| GET | `/api/v1/books?page=0&size=20&q=` | 书目列表，分页 + 关键字过滤（书名/作者/ISBN，忽略大小写） | 200 |
| GET | `/api/v1/books/{bookId}` | 书目详情，含简介与每本副本的状态 | 200 |
| POST | `/api/v1/books/{bookId}/loans` | 借出一本副本，需 `X-Member-Id`，无请求体 | 201 + `Location` |
| POST | `/api/v1/loans/{loanId}/return` | 归还，需 `X-Member-Id`，仅本人可还 | 200 |
| GET | `/api/v1/loans` | 我当前的借阅（仅未归还），需 `X-Member-Id`，按借出时间倒序，包在 `loans` 字段里 | 200 |

分页响应结构：

```json
{
  "content": [ { "id": "...", "title": "...", "author": "...", "isbn": "...",
                 "category": "...", "publishedYear": 2008,
                 "totalCopies": 3, "availableCopies": 2 } ],
  "page": 0, "size": 20, "totalElements": 9, "totalPages": 1
}
```

在借列表同样包在对象里，便于日后加分页或计数字段而不破坏客户端：

```json
{
  "loans": [
    { "loanId": "...", "bookId": "...", "title": "Clean Code", "author": "Robert C. Martin",
      "copyNo": 1, "borrowedAt": "...", "dueAt": "..." }
  ]
}
```

错误响应统一为 RFC 9457 `ProblemDetail`，并额外携带 `code` 与 `timestamp`：

```json
{
  "title": "Conflict",
  "status": 409,
  "detail": "All copies of this book are currently on loan",
  "instance": "/api/v1/books/6f1c.../loans",
  "code": "BOOK_NOT_AVAILABLE",
  "timestamp": "2026-12-10T11:20:31.442Z"
}
```

RFC 9457 用 `detail` 承载错误消息、`instance` 承载请求路径，对应需求里说的 `message` 与 `path`。

| code | 状态码 | 含义 |
|---|---|---|
| `BOOK_NOT_FOUND` | 404 | 书目不存在 |
| `LOAN_NOT_FOUND` | 404 | 借阅记录不存在 |
| `BOOK_NOT_AVAILABLE` | 409 | 该书所有副本均已借出 |
| `LOAN_LIMIT_REACHED` | 409 | 达到在借上限（默认 5 本） |
| `DUPLICATE_ACTIVE_LOAN` | 409 | 同一书目已有未归还的借阅 |
| `LOAN_ALREADY_RETURNED` | 409 | 该借阅已归还 |
| `LOAN_NOT_OWNED` | 403 | 该借阅不属于当前会员 |
| `INVALID_MEMBER_ID` | 400 | 缺少或为空的 `X-Member-Id` |
| `VALIDATION_FAILED` | 400 | 请求参数校验失败 |

## 快速上手

下面的示例用 `curl`，把上一步返回的 id 填进下一步即可。

**1. 浏览书目**

```bash
curl -s 'http://localhost:8080/api/v1/books?page=0&size=5'
```

**2. 关键字过滤**

```bash
curl -s 'http://localhost:8080/api/v1/books?q=clean'
```

**3. 查看详情**（`copies` 里能看到哪几本已借出）

```bash
curl -s 'http://localhost:8080/api/v1/books/<bookId>'
```

**4. 借书**

```bash
curl -i -X POST 'http://localhost:8080/api/v1/books/<bookId>/loans' \
  -H 'X-Member-Id: member-alice'
```

响应 `201 Created`，`Location` 指向新借阅；响应体：

```json
{
  "loanId": "...", "bookId": "...", "copyId": "...", "copyNo": 1,
  "borrowedAt": "2026-12-10T11:20:31Z", "dueAt": "2026-12-24T11:20:31Z"
}
```

**5. 查看我的在借**

```bash
curl -s 'http://localhost:8080/api/v1/loans' -H 'X-Member-Id: member-alice'
```

**6. 还书**

```bash
curl -s -X POST 'http://localhost:8080/api/v1/loans/<loanId>/return' \
  -H 'X-Member-Id: member-alice'
```

**7. 再借一次**（归还后副本立即可借，同一书目可以再借）

```bash
curl -s -X POST 'http://localhost:8080/api/v1/books/<bookId>/loans' \
  -H 'X-Member-Id: member-alice'
```

**8. 看到冲突路径**：找一本 `totalCopies=1` 的书，借走后用另一个会员再借

```bash
curl -s -X POST 'http://localhost:8080/api/v1/books/<bookId>/loans' \
  -H 'X-Member-Id: member-bob'
# 409 BOOK_NOT_AVAILABLE
```

## 领域模型

```
Book (聚合根)
 ├─ title, author, isbn, category, publishedYear, description
 └─ BookCopy[]  (实体)
      ├─ copyId, copyNo
      └─ status: AVAILABLE | ON_LOAN

Loan (聚合根)
 ├─ loanId, bookId, copyId, copyNo, memberId
 ├─ borrowedAt, dueAt, returnedAt
 └─ status: ACTIVE | RETURNED
```

- **Book** 拥有它的副本，`totalCopies` / `availableCopies` 每次由副本集合**推导**，不存字段——避免出现与借阅记录不一致的冗余计数。
- **BookCopy** 是真正被借出的东西，自带状态；`Book.lendCopy()` 负责挑出 `copyNo` 最小的可借副本并翻转状态，`Book.returnCopy(copyId)` 负责翻回。
- **Loan** 是借阅的事实记录，与副本状态在同一把锁内一起变更；状态只能通过 `returnCopy` 方法从 `ACTIVE` 变为 `RETURNED`。
- **Member** 不是实体，只是请求头里的一个字符串。
- **BorrowRule** 是借阅前置条件的可组合单元（在借上限、同书目去重），在锁内按顺序只读地执行；新增一条规则就是新增一个实现。

为什么副本要建成实体而不是一个计数，见 [`docs/adr/0001-book-copies-as-entities.md`](docs/adr/0001-book-copies-as-entities.md)。术语定义见 [`GLOSSARY.md`](GLOSSARY.md)。

## 业务假设

题目未明确的部分，按下列假设实现：

1. **身份**：没有认证体系。会员身份由请求头 `X-Member-Id` 提供，非空即视为有效会员；不校验其存在性，因为不存在 Member 实体。
2. **在借上限**：每位会员最多 5 条未归还借阅。配置项 `library.loan.max-active`。
3. **借期**：14 天，`dueAt = borrowedAt + 14d`。配置项 `library.loan.period`。
4. **分页窗口**：`page` 从 0 开始；`size` 默认 20、上限 100，越界返回 400 而不是被钳制。配置项 `library.page.default-size` 与 `library.page.max-size`。

上述配置项的取值写在 `src/main/resources/application.properties`，代码里不再有默认值：改策略只改配置，缺配置则在启动装配时立即暴露。可用 profile 文件、环境变量或命令行参数覆盖。
5. **逾期**：`dueAt` 只用于展示，**不参与任何判定**。没有逾期状态、罚金、提醒或续借；逾期的书仍在借阅人手上，因此本来就不计入可借数。
6. **同一书目**：一位会员对同一书目同时只能有一条未归还借阅；再次借同一书目返回 `DUPLICATE_ACTIVE_LOAN`。归还后可以再借。
7. **副本选取**：借阅总是选取 `copyNo` 最小的可借副本，结果确定、便于断言。
8. **并发**：单进程内存实现，借阅/归还由一把全局锁串行化，保证不超借。
9. **持久化**：数据只在内存，重启后恢复为种子数据。这是有意的范围控制。
10. **种子数据**：启动时载入若干真实书目（其中至少一本 `category` 为期刊，说明期刊只是分类取值，不是另一种资源类型），副本数 1–3 不等，**不预置任何借阅**，所以每个会员初始书架都是空的。

## 设计取舍

**副本作为实体，而不是一个可借数量。** 另一种写法是 `Book` 上只放一个 `availableCopies` 计数，代码更少，但它会成为与 Loan 记录并存的第二份真相。副本作为实体让"不超借"这条不变式留在 `Book` 内部，代价是多一个类。详见 ADR-0001。

**借阅/归还用一把全局锁。** 按书加锁挡不住"每人上限 5 本"这类跨书规则；无锁的 `ConcurrentHashMap.compute` 只能原子化单个 key，而一次借阅同时要动副本状态、借阅集合和会员规则。在单 JVM、无真实流量的作业场景里，一把锁换来正确性与可读性，并且结构上不可能死锁。详见 ADR-0002。

**借阅服务直接依赖书目仓储。** 这偏离了"包之间只通过 Service 交互"的约定：借阅需要的 `Book.lendCopy()` 属于聚合本身，走 `BookService` 会让它长出只为别的包存在的方法；引入端口 + 适配器在只有两个功能包时是多余的仪式。详见 ADR-0003。

**仓储交出独立副本，保存才生效。** 两个内存仓储存的是 `Book.copy()` / `Loan.copy()`，读也返回副本，而不是调用方手里那个对象。引用共享会让"改了对象"看起来等于"存了对象"——`LoanService` 曾因此漏掉对书目的保存（借阅和归还各一处），而全部测试依然通过；换成副本语义后，并发测试立刻暴露出第二个问题：书目是在锁外读的，十个线程抢最后一本副本会全部借成功。数据库本来就给不了活对象，所以内存实现先按同样的规则来。代价是每次读写一次对象拷贝（一本书的副本只有几本），收益是切库时应用层行为不变。详见 ADR-0005。

**UUID 作为标识。** 雪花 ID 能带来时间有序性，但它解决的问题（多节点、无中心协调）在这个单 JVM 应用里并不存在，却要额外承担 workerId 配置与时钟回拨处理。借阅列表的排序用 `borrowedAt` 字段，不依赖 ID 顺序。

**偏移分页而非游标分页。** 内存实现下数据量可控，游标分页是为大数据集准备的复杂度，这里没有收益。响应包一层对象而不是裸数组，是为了将来增加分页字段时不破坏客户端。

**`ProblemDetail` 而非自定义错误体。** RFC 9457 是 Spring 原生支持的标准，`code` 与 `timestamp` 作为扩展字段附加；标准里的 `detail` 与 `instance` 就是需求中说的错误消息与请求路径。`ErrorCode` 是纯枚举——只有错误码与默认消息，不引用 `HttpStatus`、不依赖 Spring；领域异常只携带它，所以领域包在编译期就无法表达状态码。"错误码 → HTTP 状态"的映射表只存在于 `GlobalExceptionHandler` 内部，`common.error` 与 `common.web` 的依赖方向单向。

**403 是对题目建议状态码清单的补充。** 题目列了 400/404/409，但"借阅存在但不属于你"既不是参数错误也不是资源不存在，用 403 表达更准确；缺 `X-Member-Id` 则返回 400 而不是 401，因为这里没有可"未授权"的认证方案。

**不引入 Bean Validation。** 计划里原本要加 `spring-boot-starter-validation` 并在 DTO 上声明约束，落地时撤掉了，原因有两条：这个 API 没有任何请求体，入参只有查询参数和 `X-Member-Id`；而分页上限来自配置（`library.page.max-size`），注解参数必须是编译期常量，绑不上配置值。要满足"上限可配"，校验就只能留在 `BookQueryService` 一处。代价是约束不能靠注解声明，收益是不存在第二份规则，也没有永远走不到的异常分支——分页越界仍然统一返回 400 `VALIDATION_FAILED`。

## 扩展性

只对"已知会增长的一维"付抽象成本，其余不预埋。下表是加东西时的落点，也是这个设计对"以后怎么办"的回答。

| 想加什么 | 改哪里 | 为什么便宜 |
|---|---|---|
| 一条借阅规则（如"每分类最多 2 本"） | 实现一个 `BorrowRule` 并加入 `LoanService` 的规则列表 | 规则是唯一预先抽象的一维：一个接口 + 两个小类，换"每次扩展只加一个文件"，流程与错误处理都不动。为什么两条规则也值得抽象，见 [`docs/adr/0004`](docs/adr/0004-borrow-rules-as-composable-units.md) |
| 一个新状态（如 `LOST`） | `Book.lendCopy()/returnCopy()` 与 `Loan.returnCopy()` 里的迁移分支 + 一个 `ErrorCode` | 状态只能由聚合改，迁移集中在一处，不存在散落的 `if` |
| 一个新错误码 | `ErrorCode` 加一项，`GlobalExceptionHandler` 的穷尽 `switch` 加一支 | 漏写映射编译失败，不会运行时退化成 500 |
| 一个新参数（上限、借期、页大小） | `@ConfigurationProperties` | 改配置不改代码 |
| 换存储（数据库） | 替换仓储实现；全局锁下沉为行锁 | 仓储是接口且只声明用到的查询；保存整个聚合、读取返回独立副本（ADR-0005），所以内存实现可以被直接顶替。表结构与切换清单已经准备好，见 [`docs/db/mysql-migration.md`](docs/db/mysql-migration.md) |
| 书目写接口（新增/修改） | 新增 `BookCommandService` + Controller | 借阅只依赖 `Book` 的借还行为，不依赖书目如何创建，借阅侧零改动 |
| 通知 / 审计 / 到期提醒 | 在借阅、归还成功处发出事件 | 那是唯一的状态收敛点；本版本不引入事件总线，也不发布没有监听者的事件 |
| 破坏性 API 变更 | `/api/v2` | 响应包对象、DTO 加字段是安全的，只有删字段或改语义才需要新版本 |

**边界由测试强制。** 一个 ArchUnit 测试断言：`domain` 不依赖 Spring 与 web 包、`common.error` 不依赖 `common.web`、Controller 不直接使用 Repository。约定被违反时构建失败——没有这条，"只通过 Service 交互""领域不知道 HTTP"就只是注释。

**没有预埋的抽象**：事件总线、状态机框架、通用 CRUD 仓储、规则注册表、六边形端口。它们要解决的复杂度在这个规模里不存在，写下来只会让评审多一个"为什么这里有层壳"的问题。

## 未做的部分

| 没做 | 原因 |
|---|---|
| 正文阅读、内容渲染、下载接口 | 题目提到"閱讀數位內容"，但本服务止于借阅：`Book` 只有元数据，不持有文件。内容分发需要存储、鉴权与流式传输，与借阅建模无关 |
| 期刊等其它资源类型 | `Book` 是唯一资源类型，期刊只作为 `category` 的一个取值。借阅流程对两类资源完全相同，拆出 `Periodical` 会复制一份借还逻辑，而评估维度里没有"资源类型建模" |
| 认证 / 授权 / Member 实体 | 题目没有要求，且会把范围拖进安全与用户管理 |
| 数据库接入 | 当前跑内存实现。表结构（`src/main/resources/db/migration/V1__init.sql`）、切换清单（[`docs/db/mysql-migration.md`](docs/db/mysql-migration.md)）和可替换的仓储形状都已备好，只是没有接：题目允许内存实现，接入本身不增加对架构与建模的评估价值 |
| 逾期罚金、提醒、续借、预约排队 | 都需要定时任务或后台状态机，超出范围；`dueAt` 仅作展示 |
| 书目的增删改接口 | 五个必需功能里没有"新增书目"；加上它就要处理重复 ISBN、副本调整等一整套问题，属于范围膨胀 |
| 游标分页、排序参数、按分类/年份过滤 | 题目只要求"可分页、可按关键字过滤" |
| 压测与性能优化 | 并发正确性由一个专门的测试证明，吞吐不是本题的评估点 |

## 测试

```bash
./mvnw test
```

| 层次 | 内容 |
|---|---|
| 领域单测 | 副本选取顺序、无可借时拒绝、归还后恢复可借、拒绝二次归还 |
| 应用服务单测 | 在借上限、重复借同一书目、书目不存在、归还非本人借阅、重复归还 |
| Controller 测试 | `MockMvc`（standalone，接真实 service 与内存仓储）：201 与 `Location`、409 错误体结构、缺 `X-Member-Id` 返回 400、分页参数越界返回 400 |
| 端到端 | `@SpringBootTest`：浏览 → 借 → 查在借 → 还 → 再借，全程走 HTTP |
| 并发 | 10 个线程同时借最后一本副本，断言恰好 1 个成功 |
| 结构 | ArchUnit：`domain` 不依赖 Spring 与 web 包、`common.error` 不依赖 `common.web`、Controller 不直接用 Repository |

测试只断言外部可观察行为（HTTP 状态码与响应体、聚合操作的返回值），不读私有字段、不验证方法调用次数。唯一例外是那条 ArchUnit 测试：它断言依赖方向，因为"边界靠约定"在代码增长后一定会失效。
