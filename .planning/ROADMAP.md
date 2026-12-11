# Roadmap: E-Library Service

## Overview

五个功能、无数据库、无认证——但顺序不是任意的。先把"失败长什么样"和借阅参数定下来（Phase 1），因为
四个功能端点里三个的验收标准都写在错误码上；再交付只读的书目目录与详情（Phase 2），它给了借阅所需的
副本与聚合；然后是写入侧的两半——借阅（Phase 3，不变式与锁都在这里）与归还 + 在借查询（Phase 4）；
最后把 README 与实现对齐并做一次干净环境自检（Phase 5），因为 README 本身就是评分项。

## Phases

**Phase Numbering:**
- Integer phases (1, 2, 3): Planned milestone work
- Decimal phases (2.1, 2.2): Urgent insertions (marked with INSERTED)

Decimal phases appear between their surrounding integers in numeric order.

> **执行说明（2026-12-11）**：五个 phase 均已完成，但执行方式是逐条 quick task
> （`261210-sm4` → `261211-tst` + `issues/08`），没有为每个 phase 单独产出 PLAN 文件。
> 各 phase 的 Success Criteria 已由测试与 README 的 curl 走查满足。

- [x] **Phase 1: 基座与错误契约** - 统一错误响应、借阅参数配置、包结构与依赖护栏
- [x] **Phase 2: 书目目录与详情** - `Book`/`BookCopy` 聚合、种子数据、列表搜索分页与详情
- [x] **Phase 3: 借阅** - `Loan` 聚合、全局锁、可组合借阅规则、确定性副本选取
- [x] **Phase 4: 归还与在借查询** - 归还的所有权与幂等、我的在借列表、端到端流程
- [x] **Phase 5: 交付收口** - README 与实现对齐、curl 走查、干净环境自检

## Phase Details

### Phase 1: 基座与错误契约
**Goal**: 后续每个功能的失败都长同一个样子，并且借阅参数可以改配置而不改代码
**Depends on**: Nothing (first phase)
**Requirements**: 无独立需求 — 横切基座（统一错误契约、借阅参数配置、包结构与依赖护栏），四个功能端点的错误路径都建立在它之上
**Success Criteria** (what must be TRUE):
  1. 未知路径（404）、错误的 HTTP 方法（405）、坏 JSON（400）三类框架自己抛出的异常，返回的都是同一结构的
     `ProblemDetail`（含 `title`、`detail`、`instance` 与稳定 `code`），不会出现"同一个 API 两种错误体"
  2. 若某个 `ErrorCode` 漏了状态码映射，**编译失败**（穷尽 `switch`，无 `default`），而不是等那条路径被访问才 500
  3. 改 `application.properties` 里的借阅上限与借期即生效；业务代码里没有 `5` 与 `14` 这两个借阅参数的字面量
  4. `./mvnw test` 全绿，且包含一个断言包依赖方向的架构测试（`domain` 不依赖 Spring/web、`common.error`
     不依赖 `common.web`、Controller 不直接使用 Repository）——约定被违反时构建失败，而不是等评审发现
**Plans**: 已交付（经 quick task 执行，见 `.planning/quick/` 与 `STATE.md`）

### Phase 2: 书目目录与详情
**Goal**: 读者能浏览、搜索、翻页，并打开某本书看清每本副本现在是在馆还是在外
**Depends on**: Phase 1
**Requirements**: REQ-browse-books, REQ-book-detail
**Success Criteria** (what must be TRUE):
  1. `GET /api/v1/books` 返回对象而不是裸数组（含 `page`、`size`、`totalElements`、`totalPages` 与内容），
     每条书目带总副本数与可借副本数
  2. `q` 对书名、作者、ISBN 做不区分大小写的匹配（"clean code" 能搜到 "Clean Code"），不带 `q` 时返回全部
  3. `page=-1`、`size=0`、`size=101` 都被拒绝为 400 `VALIDATION_FAILED`，而不是被静默钳制
  4. `GET /api/v1/books/{id}` 额外返回简介与带状态的副本列表（`AVAILABLE` / `ON_LOAN`）；不存在的 id 返回
     404 且错误码为 `BOOK_NOT_FOUND`
  5. 服务启动即有 8–10 本种子书目（每本 1–3 个副本，至少一本 `category` 为期刊），无需手工造数据；
     没有任何预置借阅，因此每位会员初始书架为空
**Plans**: 已交付（经 quick task 执行，见 `.planning/quick/` 与 `STATE.md`）

### Phase 3: 借阅
**Goal**: 读者一次请求借出一本副本，而图书馆永远不会借出它没有的副本
**Depends on**: Phase 2
**Requirements**: REQ-borrow-book
**Success Criteria** (what must be TRUE):
  1. `POST /api/v1/books/{bookId}/loans` 无请求体、身份取自 `X-Member-Id`，成功返回 201 与指向新借阅的
     `Location` 头，响应里有副本序号与到期时间
  2. 借出的是 `copyNo` 最小的可借副本——同一状态下重复观察结果确定，不会随机挑一本
  3. 三种拒绝各有独立错误码、可被区分：全部副本借出 → 409 `BOOK_NOT_AVAILABLE`；已达在借上限 →
     409 `LOAN_LIMIT_REACHED`；同一书目已有在借记录 → 409 `DUPLICATE_ACTIVE_LOAN`
  4. 十个线程同时借最后一本副本时，恰好一个成功、其余全部 409，且该书可借数最终为 0
  5. `dueAt` 恰好等于 `borrowedAt` + 借期天数，且时间来自注入的 `Clock`——固定时钟的断言稳定，不随运行时刻 flaky
**Plans**: 已交付（经 quick task 执行，见 `.planning/quick/` 与 `STATE.md`）

### Phase 4: 归还与在借查询
**Goal**: 读者能凭借阅记录还书、并看到自己手上真正还有什么
**Depends on**: Phase 3
**Requirements**: REQ-return-loan, REQ-my-loans
**Success Criteria** (what must be TRUE):
  1. `POST /api/v1/loans/{loanId}/return` 返回 200 与更新后的借阅（状态 `RETURNED`、归还时间非空），
     该副本立刻回到 `AVAILABLE`，可被下一位读者成功借走
  2. 三种失败可被区分：归还别人的借阅 → 403 `LOAN_NOT_OWNED`；同一借阅二次归还 → 409 `LOAN_ALREADY_RETURNED`；
     借阅不存在 → 404 `LOAN_NOT_FOUND`
  3. `GET /api/v1/loans` 只返回调用者自己的在借记录、最新的在前，每条带书名与作者（借阅上不冗余存储），
     已归还的记录不再出现
  4. 端到端流程（浏览 → 借 → 查在借 → 还 → 再借）在 `@SpringBootTest` 里跑通；同一 JVM 内多个测试类
     共享内存仓储时互不污染（单独跑与一起跑结果一致）
**Plans**: 已交付（经 quick task 执行，见 `.planning/quick/` 与 `STATE.md`）

### Phase 5: 交付收口
**Goal**: 评审者从干净克隆到看见一次 409 冲突，只需要 README 里的几条命令
**Depends on**: Phase 4
**Requirements**: 无独立需求 — 覆盖全部 5 条的可运行性与可评审性（README 是交付物之一）
**Success Criteria** (what must be TRUE):
  1. 照 README 的 curl 脚本从零走一遍：浏览 → 借 → 查在借 → 还 → 再借，并最终触发一次 409（借光或超上限），
     全程不需要修改数据或手工插入
  2. README 与实现一致：5 个端点表、9 个错误码表、业务假设（身份来自请求头且可被伪造、上限 5、借期 14 天、
     重启丢数据、单实例）、设计取舍（5 个 ADR + 1 个新增测试依赖 `archunit-junit5` 的理由）、扩展点、有意未做的部分
  3. 干净工作区下 `./mvnw test` 全绿、`./mvnw -DskipTests package` 成功
  4. `AGENTS.md` 的「当前状态」已校正（不再声称"业务代码与 README 均未开始"）；**五个 ADR 的 `Status` 行
     仍待补**（`INGEST-CONFLICTS.md` WARNING 2），这是本 phase 唯一未收口的条目
**Plans**: 已交付（经 quick task 执行，见 `.planning/quick/` 与 `STATE.md`）

## Progress

**Execution Order:**
Phases execute in numeric order: 1 → 2 → 3 → 4 → 5

| Phase | Plans Complete | Status | Completed |
|-------|----------------|--------|-----------|
| 1. 基座与错误契约 | 1/1 | Complete | 2026-12-10 |
| 2. 书目目录与详情 | 1/1 | Complete | 2026-12-11 |
| 3. 借阅 | 1/1 | Complete | 2026-12-11 |
| 4. 归还与在借查询 | 1/1 | Complete | 2026-12-11 |
| 5. 交付收口 | 1/1 | Complete | 2026-12-11 |
