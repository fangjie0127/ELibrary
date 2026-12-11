## Conflict Detection Report

> **后续处置（2026-12-11，按真实代码校正）**
>
> | 项 | 状态 | 证据 |
> |---|---|---|
> | WARNING 1 · 错误码映射 `Map` vs `switch` | **已解决** | `spec` 第 108 行已改为"穷尽 `switch`，不是 `Map`"；实现是 `GlobalExceptionHandler.statusOf`，无 `default` |
> | WARNING 2 · ADR 无 `Status` | **未解决** | `docs/adr/0001`–`0005` 仍无 `Status` 行；五条决策均已按 ADR 实现 |
> | WARNING 3 · `GLOSSARY.md` 未 ingest | **部分解决** | 术语与禁用词已写进 `AGENTS.md` 的「领域词汇」，`README.md` 引用 `GLOSSARY.md`；ingest 未重跑 |
>
> 原文保留在下方，作为当时的检测记录。

### BLOCKERS (0)

（无。未发现 LOCKED 决策互相矛盾、无环引用、无 UNKNOWN 或低置信度文档——5 份文档全部以 high confidence 分类。）

### WARNINGS (3)

[WARNING] SPEC 内部矛盾：错误码 → HTTP 映射的实现方式
  Found: spec/电子图书馆服务-20261210-1955.md「错误处理」段（第 107–108 行）规定映射由 `GlobalExceptionHandler` 内一张私有映射表（`Map<ErrorCode, HttpStatus>`）完成；同一文档「扩展点 · 新增错误码」（第 139–140 行）则规定用穷尽 `switch` 把错误码映射为状态，"漏写映射编译失败，不会在运行时退化成 500"。
  Impact: 两种机制不能同时成立——`Map` 查表漏项在运行期返回 null 并退化为 500，恰好是后者承诺要避免的结果；实现者按哪一段写，评审都会认为另一段被违反。这是同一文档内的自相矛盾，优先级规则无法裁决。
  → 二选一并改写另一处：若保留"编译期穷尽"保证，映射表段落应改为 `switch`；若保留 `Map`，则须删掉"漏写映射编译失败、不会退化成 500"的承诺。建议取 `switch`（与「扩展点」的承诺一致，且枚举穷尽可由编译器强制）。

[WARNING] 4 个 ADR 均无 Status，本次 ingest 无任何锁定决策
  Found: docs/adr/0001-book-copies-as-entities.md、0002-global-lock-for-borrow-and-return.md、0003-loan-service-uses-book-repository.md、0004-borrow-rules-as-composable-units.md 四个文件都没有 YAML frontmatter、没有 `Status` 行，docs/adr/ 下也没有索引文件。分类器据此把四条全部记为 `locked: false`。
  Impact: `.planning/intel/decisions.md` 中四条决策全部标记为 `proposed`。下游若把它当作待议选项，可能重新评估甚至推翻已落地的架构决策（副本建模、全局锁、跨包直接依赖仓储、规则可组合），或在与其他来源冲突时让它们被自动覆盖。
  → 在四个 ADR 各补一行 `Status: Accepted`（或新增 docs/adr/README.md 索引），然后重跑 `/gsd-ingest-docs`；届时这四条按锁定决策处理，任何与之矛盾的来源都会升级为 BLOCKER 而不是被静默覆盖。

[WARNING] GLOSSARY.md 未被 ingest，术语契约缺失
  Found: spec/电子图书馆服务-20261210-1955.md「补充说明」段明确声明 `GLOSSARY.md` 是术语契约（Book、BookCopy、Availability、Loan、Active Loan、Member，并逐条列出禁用词），分类结果的 `cross_refs` 也指向它；但 CLASSIFICATIONS_DIR 中没有该文件的分类结果，因此它没有进入任何 intel 文件。
  Impact: 下游不知道 "inventory""stock""checkout""库存量""借书记录""读者""用户" 是被契约排除的词，也不知道 Member 不是实体而只是请求携带的标识符，容易在代码、文档与 README 中引入契约排除的术语。
  → 把 `GLOSSARY.md` 加入 ingest 输入重跑（或经 `--manifest` 显式声明其类型）。本次已在 `intel/context.md` 的「术语契约」主题下记录了它的存在与要点，但未逐条抽取术语定义。

### INFO (4)

[INFO] ADR-0003 有意偏离包边界约定，非冲突
  Found: docs/adr/0003-loan-service-uses-book-repository.md 与 spec「代码组织」段一致声明 `LoanService` 直接依赖 `BookRepository`，偏离"包之间只通过 Service 交互"的约定。
  Note: 两处文档表述一致、理由完整（`Book.lendCopy()` 属于聚合而非 `BookService`；两个功能包引入端口是仪式感），ADR-0003 还写明"出现第三个使用方才是引入端口的时机"。下游不应把它当作违规去"修正"。

[INFO] SPEC 在 ADR 之上做的细化，无矛盾
  Found: spec 补充了三处 ADR 未覆盖的细节——副本选取确定性（`copyNo` 最小的可借副本）、规则的具体清单（`LoanLimitRule`、`DuplicateBookRule`）、`ErrorCode` → HTTP 状态对照表；ADR-0001 与 ADR-0004 只规定了原则。
  Note: 属 SPEC 对 ADR 的细化而非冲突，`ADR > SPEC` 的优先级不触发任何覆盖动作；实现以 SPEC 的细化为准。

[INFO] SPEC 头部 provenance 陈旧
  Found: spec 第 5 行「来源」只列 `GLOSSARY.md` 与 `docs/adr/0001-0003`，但正文第 195 行与「代码组织」段引用 ADR-0004；`0004` 文件的修改时间也晚于其余三份 ADR。
  Note: 正文已完整吸收 ADR-0004（`BorrowRule`、规则只读、顺序即短路顺序），只有头部清单未更新；不影响合成结果，重跑前顺手补齐即可。

[INFO] SPEC 有意补充 403，超出题目建议状态码清单
  Found: spec「错误处理」段新增 `LOAN_NOT_OWNED` (403)，并自述是对题目建议状态码清单的有意补充；缺少会员头返回 400 而非 401。
  Note: 两处选择都已在文档内写明理由（"借阅存在但不属于你"与"借阅不存在"是两种不同失败；这里没有可"未授权"的认证方案）。属有意设计而非漂移，下游不应"修正"为 401 或 404。
