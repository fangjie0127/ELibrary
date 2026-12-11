# Codebase Concerns

**Analysis Date:** 2026-12-10
**Corrected:** 2026-12-11（原文针对"文档已完成、代码未开始"；本文改为交付后的关注点清单）

## 阅读前提

v1 已交付：五个功能全部实现，`./mvnw test` 全绿（19 个测试类、119 个用例）。原文列出的
"交付风险 / 实现陷阱 / 缺失功能"绝大部分已消除，保留在下方「已解决」一节作为处置记录。
本文现在的用途是：**列出仍然存在、或有意接受的问题**，避免把已声明的取舍当成技术债。

## 已解决（2026-12-11 核对）

| 原问题 | 处置 | 证据 |
|---|---|---|
| README 描述的五个功能不存在，端点全 404 | 五个功能全部实现 | `book/web`、`loan/web`；`LibraryFlowIntegrationTest` |
| `AGENTS.md` 与 README 对"当前状态"说法相反 | 两份文档均按真实代码重写 | `AGENTS.md`「当前状态」 |
| README 声明的 `spring-boot-starter-validation` 不在 `pom.xml` | **决定不引入**：无请求体、上限来自配置；`VALIDATION_FAILED` 由 `BookQueryService` 与类型转换处理器产生 | README「设计取舍」 |
| `library.loan.*` 配置项不存在 | 已写入 `application.properties`，`LibraryProperties` 只绑定 | `CommonConfigTest`、`ELibraryApplicationTests` |
| 零提交历史 | `main` 上 11 个 commit（issue 04–08 仍待用户提交） | `git log` |
| 只有 `contextLoads` 一个测试 | 119 个用例，覆盖领域/服务/HTTP/端到端/并发/结构 | `target/surefire-reports` |
| 错误码映射用 `Map`，漏项运行期 500 | 改为穷尽 `switch`，无 `default` | `GlobalExceptionHandler.statusOf` |
| `Book` 的可变副本被读写线程共享 | 仓储交出深拷贝，`Book.copies` 是 `List.copyOf`；计数由不可变快照派生 | ADR-0005、`InMemoryBookRepository` |
| 内存仓储跨测试污染 | test profile 关闭 seeder；写数据的测试自造唯一数据 | `BookSeederProfileTest`、`LibraryFlowIntegrationTest` |
| `Instant.now()` 散落 | 业务代码只用注入的 `Clock` | `ClockConfig`、`LoanService` |
| spec/issue 目录与 `.scratch/` 不一致 | 统一到 `spec/` 与 `issues/` | `AGENTS.md`、`docs/agents/issue-tracker.md` |
| Lombok 与领域建模冲突 | 生产代码零 Lombok 使用，DTO 全为 record | `grep lombok src/` |

## 仍存在的关注点

**ADR 缺 `Status` 行**

- Issue: `docs/adr/0001`–`0005` 都没有 `Status`，ingest 因此把五条决策记为 `proposed`
- Impact: 下游可能把已实现的决策当成待议选项；`INGEST-CONFLICTS.md` WARNING 2 仍未关闭
- Fix: 每个 ADR 补一行 `Status: Accepted`（或建 `docs/adr/README.md` 索引），再重跑 ingest

**工作区未提交**

- Issue: issue 04–08 的实现与文档仍在工作区（`git status` 约 50 项改动）
- Impact: 交付依赖工作区状态，无法 diff 评审、误删不可恢复
- Fix: 由**用户**审阅后手动提交；AI 不得自行 `git commit` / `push`

**读写并发没有测试**

- Issue: `BorrowConcurrencyTest` 只覆盖写-写（10 线程抢最后一本）。浏览/详情在读的同时借还，
  没有测试断言"不撕裂、不抛异常"
- Impact: 风险已被"仓储交出深拷贝 + 不可变副本列表"大幅降低，但缺证据
- Fix: 一个线程循环 `GET /books`，另一个循环借/还，断言 `availableCopies ∈ [0, totalCopies]`

**框架级错误路径未验证**

- Issue: 未知路径（404）、错误方法（405）等由框架抛出的异常是否也输出 `ProblemDetail` + `code`，
  没有测试锁定
- Impact: 可能出现"同一个 API 两种错误体"
- Fix: 加两条 MockMvc 断言；若确实走默认 error body，补对应的 `@ExceptionHandler`

**Lombok 依赖保留但零使用**

- Issue: `pom.xml` 仍有 Lombok 与两段 annotation processor 配置，生产与测试代码都不使用
- Impact: 多一个无用依赖，且是最容易被误改的一段构建配置
- Fix: 确认不再需要后删除依赖与两段 `annotationProcessorPaths`（属于独立小改动，不在本次范围）

## 有意接受的取舍（不是技术债）

**进程内存存储**
- 重启即回到种子数据；多实例各持一份、互不可见。表结构（`db/migration/V1__init.sql`）与切库清单
  （`docs/db/mysql-migration.md`）已备好，接入时只替换仓储实现。

**借阅/归还全局串行**
- 单把 `ReentrantLock`（ADR-0002）。临界区内只做校验、状态变更与保存；DTO 组装在锁外。
  提升吞吐的正确方向是把不变式下沉到数据库行锁，而不是拆锁。

**身份可伪造**
- `X-Member-Id` 非空即有效，没有 Member 实体。`LOAN_NOT_OWNED`(403) 防误操作、不防冒用。
  这是题目范围（禁止引入 Security/登录）内的有意设计，README「业务假设」已写明。

**校验不依赖 Bean Validation**
- 校验集中在 `BookQueryService`（分页）与 `LoanService.requireMemberId`（身份）。
  代价是不能用注解声明约束；收益是不存在第二份规则。

**偏移分页 + `size` 上限 100**
- 数据量小，游标分页没有收益；越界返回 400 而不是钳制。

**没有事件/通知/逾期处理**
- `dueAt` 只展示；不发布没有监听者的事件。

## 依赖与运行环境风险

**Java 25**
- `pom.xml` 的 `java.version=25`。评审机器若只有 JDK 21/17，`./mvnw test` 会直接失败。
  README 已把"需要 JDK 25"写在运行一节；不要为了兼容旧 JDK 擅自降版本。

**Spring Boot 4.2 / Jackson 3**
- 包名是 `tools.jackson.*`，与网上 Boot 3 示例不同。优先让框架自动序列化 `record` 与 `ProblemDetail`，
  不要手写 mapper。

**无 CI / 无 lint / 无覆盖率工具**
- 质量门禁只有 `./mvnw test` 与 README 的 curl 走查。`AGENTS.md` 禁止为此引入新工具。

## 缺失但有意不做

| 项 | 原因 |
|---|---|
| 正文阅读 / 下载 | `Book` 只持有元数据 |
| 期刊独立建模 | 只是 `category` 的一个取值 |
| 书目增删改接口 | 五个必需功能之外 |
| 认证 / Member 实体 | 题目禁止 |
| 数据库接入 | 表与清单已备，未接入 |
| 压测 | 并发正确性有专门测试，吞吐不是评估点 |

---

*Concerns audit: 2026-12-10 · corrected: 2026-12-11*
