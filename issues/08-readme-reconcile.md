# 08 — 按真实代码校正 README

Status: done
Blocked by: 07

## 目标

README 已按契约先写好了，但它是"计划中的契约"。这一条是把文档与代码对齐，消除任何偏差。

## 交付物

- 逐条核对 `README.md`：
  - 8 步 curl 示例在本地真实跑通（含最后一步的 409），响应字段名与代码一致
  - 错误码表与 `ErrorCode` 枚举逐项一致，状态码一致
  - 配置项名称与取值与 `application.properties`（及 `LibraryProperties` 的绑定字段）一致
  - 种子书目的数量、"至少一本单副本"与"至少一本期刊"的说法与实际 seeder 一致
  - 领域模型图与实际的类关系一致
  - 补齐 spec 要求的「扩展点」一节：新增借阅规则、新增状态、新增错误码、更换存储、新增书目写接口
    各改哪里，以及 ArchUnit 如何强制边界
  - 借阅规则链（`BorrowRule`）与 ADR-0004 在 README 里有对应说明
- 修正不一致处：优先改 README；若发现代码偏离了 `spec/` 与 ADR 的决策，改代码并说明。
- 检查交付清单：无遗留 TODO、无死代码、`target/` 与 IDE 文件未被提交。

## 验收标准

- [x] 从空库启动，按 README 从第 1 步走到第 8 步，全部结果与文档描述一致
- [x] README 中不存在已实现但未记录的接口，也不存在记录了但未实现的接口
- [x] `./mvnw test` 全绿

## 备注

这一步不是形式主义：文档与代码不一致，比没有文档更伤害可维护性评分。

## 完成记录

对照真实运行结果逐项校正，同时补掉三处代码与 spec 的偏差：

- 错误体示例去掉实际不存在的 `type` 字段；补一句 `detail`/`instance` 与需求中 `message`/`path` 的对应关系。
- `GET /api/v1/loans` 改为 `{"loans": [...]}`，与「响应一律包对象」一致。
- 分页窗口改为配置驱动（`library.page.default-size`、`library.page.max-size`），去掉 `BookQueryService` 里的常量。
- 撤销未使用的 `spring-boot-starter-validation` 及其异常分支：没有请求体，且分页上限来自配置，注解无法表达；理由写进 README「设计取舍」。
- 修正 README 中 `return` → `returnCopy`、`@WebMvcTest` → standalone `MockMvc`、不存在的「关键字长度校验」等描述。
- 本地验证：默认配置与 `--library.page.*` 覆盖两种启动方式下，列表、详情、借还、409/403/400/404 与在借列表均与文档一致。
