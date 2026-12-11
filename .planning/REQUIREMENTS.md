# Requirements: E-Library Service

**Defined:** 2026-12-10
**Core Value:** 三条借阅不变式（不超借、每位会员上限、同书目唯一在借）在领域模型内、同一把锁内原子成立

## v1 Requirements

需求来源：本次 ingest 集合中没有 PRD，5 条需求由 `spec/电子图书馆服务-20261210-1955.md` 的功能范围与
API 段派生，验收标准逐条对应其端点定义、借阅规则与错误码映射。ID 沿用 intel 中的 `REQ-*` 命名，以便与
`.planning/intel/requirements.md` 逐条对照。

### Book 查询

- [x] **REQ-browse-books**: 读者可以列出馆内书目并分页浏览，按关键字在书名、作者、ISBN 中做不区分大小写的
  搜索；每条书目展示总副本数与可借副本数，以便一眼判断能不能借
- [x] **REQ-book-detail**: 读者可以打开某本书的详情，读到简介，并看到每本副本及其状态，以便在决定前看清
  到底有几本在外面

### Loan 写入

- [x] **REQ-borrow-book**: 读者可以在一次请求中借出某书目的一本副本，响应告知拿到的是哪一本副本、什么时候
  到期；所有副本借出、达到上限、重复借同一书目时都被明确告知原因
- [x] **REQ-return-loan**: 读者通过引用借阅记录来归还，以便"还的是哪一本"没有歧义；归还后该副本立刻恢复
  可借，且归还别人的借阅记录或重复归还会被拒绝

### Loan 查询

- [x] **REQ-my-loans**: 读者一次请求看到自己当前持有的全部借阅，含书名与到期日，以便决定先还哪本；已归还
  的借阅从该列表中消失，以便它反映真正持有的东西

## v2 Requirements

Deferred to future release. Tracked but not in current roadmap. 这些是 spec「扩展点」段声明的已知增长维度，
本次不实现，但设计必须让它们只需局部改动。

### Loan 规则扩展

- **RULE-01**: 新增一条借阅前置条件时，只需实现一个 `BorrowRule` 并加入规则列表（流程、Controller、错误处理不动）

### Catalog 扩展

- **CATL-01**: 书目写接口（新增/修改/删除书目、调整副本数），加一个 `BookCommandService` 与对应 Controller 方法
- **CATL-02**: 新增副本或借阅状态（如 `LOST`），迁移只发生在 `Book` 与 `Loan` 聚合内部

### 通知与审计

- **NOTF-01**: 到期提醒 / 审计事件，从借阅与归还成功处（唯一的状态收敛点）发出

## Out of Scope

Explicitly excluded. Documented to prevent scope creep.

| Feature | Reason |
|---------|--------|
| 认证、授权方案、token、会话、Member 实体、管理接口 | 题目禁止引入 Spring Security 或登录体系；身份只是可伪造的 `X-Member-Id` 头，没有可"未授权"的主体 |
| 持久化（数据库、JPA、Redis、消息队列） | 内存实现是题目明确的范围控制，重启即丢；替换存储靠"仓储是接口"预留，不提前实现 |
| 逾期处理（罚金、提醒、续借、预约排队） | `dueAt` 只记录与展示，不参与任何规则；逾期副本也不会被视为已归还 |
| 正文阅读（渲染、下载、流式传输） | `Book` 只描述书目元数据，不持有文件 |
| 期刊等其它资源类型的建模（`Periodical`、期号/卷号） | `Book` 是唯一资源类型，期刊只是 `category` 的一个取值 |
| 游标分页、排序参数、按分类或年份过滤 | 偏移分页 + `size` 上限 100 已满足需求；加参数会稀释"越界参数被拒绝"的清晰契约 |
| 事件溯源、CQRS、六边形端口适配器、微服务拆分、压测 | 超出题目范围的过度设计；本版本也不发布没有监听者的事件 |
| 覆盖率目标 | 测试只覆盖外部可观察行为，不为 getter、record 或框架装配写测试 |

## Traceability

Which phases cover which requirements. Updated during roadmap creation.

| Requirement | Phase | Status |
|-------------|-------|--------|
| REQ-browse-books | Phase 2 | Complete |
| REQ-book-detail | Phase 2 | Complete |
| REQ-borrow-book | Phase 3 | Complete |
| REQ-return-loan | Phase 4 | Complete |
| REQ-my-loans | Phase 4 | Complete |

**Coverage:**
- v1 requirements: 5 total
- Mapped to phases: 5
- Unmapped: 0 ✓

---
*Requirements defined: 2026-12-10*
*Last updated: 2026-12-11 after v1 delivery（5 条需求全部验证）*
