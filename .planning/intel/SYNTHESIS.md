# Synthesis

本次 ingest 的单一入口。下游（`gsd-roadmapper`）从这里读摘要，再按需打开各 intel 文件。

- 生成时间范围：以 CLASSIFICATIONS_DIR 中 5 份分类结果为准，MODE = `new`（无既有 `.planning/` 上下文参与校验）
- 冲突报告：`../INGEST-CONFLICTS.md`（0 BLOCKERS / 3 WARNINGS / 4 INFO）

## 文档统计

| 类型 | 数量 | 来源 |
|---|---|---|
| ADR | 4 | `docs/adr/0001`–`0004` |
| SPEC | 1 | `spec/电子图书馆服务-20261210-1955.md` |
| PRD | 0 | — |
| DOC | 0 | — |
| 合计 | 5 | 全部 high confidence，无 UNKNOWN、无低置信度 |

交叉引用图：`SPEC → {GLOSSARY.md, docs/adr/0001-0004}`，四个 ADR 无出边。DFS 三色标记未发现环，
最大遍历深度 2（远低于 50 的上限），无环相关 blocker。`GLOSSARY.md` 是被引用但未纳入 ingest 的外部节点，
已在冲突报告中标为 WARNING。

## 决策（5 条，0 条锁定）

全部写入 `decisions.md`。**四条 ADR 源文件都没有 `Status` 行**，因此状态一律为 `proposed`——这是
"源缺失即标记缺失"的结果，不是判定它们未被采纳。若确认已采纳，补 `Status: Accepted` 后重跑即可让它们
升级为锁定决策。

- ADR-0001 把副本建模为 Book 聚合内的实体 — `docs/adr/0001-book-copies-as-entities.md`
- ADR-0002 借阅与归还用一把全局锁保护 — `docs/adr/0002-global-lock-for-borrow-and-return.md`
- ADR-0003 借阅服务直接使用书目仓储 — `docs/adr/0003-loan-service-uses-book-repository.md`
- ADR-0004 借阅前置条件建模为可组合的规则 — `docs/adr/0004-borrow-rules-as-composable-units.md`
- ADR-0005 仓储交出独立副本，保存才生效 — `docs/adr/0005-repositories-hand-out-copies.md`（实现期新增）

## 需求（5 条）

写入 `requirements.md`。**本次 ingest 集合中没有 PRD**，5 条需求由 SPEC 的功能范围与 API 段派生，
验收标准逐条对应 SPEC 的端点定义、借阅规则与错误码映射，未添加文档中不存在的要求。

- REQ-browse-books — 书目列表：分页 + 关键字过滤（书名/作者/ISBN，不区分大小写）
- REQ-book-detail — 书目详情：简介 + 带状态的副本列表
- REQ-borrow-book — 借阅：`X-Member-Id` 头、201 + `Location`、三条不变式与对应 409
- REQ-return-loan — 归还：仅本人可还（403）、拒绝二次归还（409）、归还后副本立刻可借
- REQ-my-loans — 我的在借：仅调用者、最新在前、读取时补书名作者

SPEC 的 30 条用户故事原文逐字保留在 `context.md`，作为需求意图的完整依据（含评审者/运维者视角的条目）。

## 约束（9 组）

写入 `constraints.md`，按类型分布：`api-contract` 2 组、`schema` 2 组、`nfr` 5 组。

- api-contract — REST API 契约（`/api/v1`，5 个端点）；错误响应与 ErrorCode → HTTP 映射（9 个错误码）
- schema — 领域模型与不变式（Book / BookCopy / Loan / Member）；种子数据（8–10 本书目）
- nfr — 借阅规则与配置（5 条上限、14 天借期，均为配置项）；并发（进程级单锁）；包结构与依赖方向
  （`common.error` / `common.web` 单向依赖）；新增依赖（validation、archunit-junit5）；测试策略；
  明确不在范围内

## 上下文主题（6 个）

写入 `context.md`：问题陈述与评估意图、用户故事 30 条（逐字）、ADR 中被否掉的替代方案与后果、
扩展点（已知会增长的一维）、术语契约（`GLOSSARY.md`，未纳入 ingest）、交付物要求。

## 需要人处理的三件事

1. **SPEC 内部矛盾**（WARNING）：错误码 → HTTP 映射到底是 `Map` 还是穷尽 `switch`，两处规定不能同时成立。
   建议取 `switch`，因为「扩展点」段落已承诺"漏写映射编译失败"。
2. **ADR 补 Status**（WARNING）：四个 ADR 补 `Status: Accepted` 后重跑，否则本次没有任何锁定决策。
3. **`GLOSSARY.md` 未 ingest**（WARNING）：术语契约与禁用词表未进入 intel，下游可能引入被排除的术语。

三项都不阻断路由，但第 1 项会影响实现，第 2 项会影响下游对决策强度的判断。

> **2026-12-11 校正**：第 1 项已解决（spec 改为穷尽 `switch`，实现一致）；第 2 项仍未解决
> （五个 ADR 都没有 `Status` 行）；第 3 项部分解决（`GLOSSARY.md` 的术语与禁用词已进入 `AGENTS.md`，
> 但 ingest 未重跑）。v1 五个需求均已实现，见 `../REQUIREMENTS.md` 与 `../PROJECT.md`。

## 文件索引

- `decisions.md` — 5 条 ADR 决策（ingest 时 4 条，ADR-0005 为实现期新增）
- `requirements.md` — 5 条需求及验收标准
- `constraints.md` — 9 组硬约束
- `context.md` — 6 个背景主题（含 30 条用户故事原文）
- `../INGEST-CONFLICTS.md` — 冲突检测报告
- `classifications/` — 原始分类结果（5 份 JSON）
