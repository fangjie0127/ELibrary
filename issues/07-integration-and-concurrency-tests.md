# 07 — 端到端、并发与结构测试

Status: done
Blocked by: 06

## 目标

证明五个必需功能能串起来跑通，证明锁真的防住了超借，并用一个结构测试把包依赖方向钉死。

## 交付物

- `LibraryFlowIntegrationTest`（`@SpringBootTest` + `MockMvc`，`@ActiveProfiles("test")`）：
  浏览 → 借 → 查在借 → 还 → 再借，全程走 HTTP，逐步断言状态码与关键字段。
- `BorrowConcurrencyTest`：选一本 `totalCopies=1` 的书，10 个线程（`CountDownLatch` 同时起跑）各用
  不同 `memberId` 借同一本；断言成功恰好 1 个、其余 409，且详情里 `availableCopies=0`。
- `BorrowRuleOrderTest`：构造"既达到上限、又重复借同一书目"的会员，断言返回的是规则列表中靠前那条的
  错误码——顺序是契约的一部分（ADR-0004）。
- `ArchitectureTest`（ArchUnit）：
  - `domain` 包不依赖 Spring 与 web 包
  - `common.error` 不依赖 `common.web`
  - Controller 不直接依赖 Repository
- `pom.xml` 新增测试依赖 `archunit-junit5`。
- 测试资源：`application-test.properties` 关闭 seeder，并固定上限与借期。

## 验收标准

- [x] `./mvnw test` 全绿且可重复运行（无顺序依赖、无残留状态）
- [x] 并发测试连续跑 5 次稳定通过
- [x] 端到端测试不依赖具体种子书目内容，只依赖"至少有一本 `totalCopies=1`"这一前提，或在测试内自建数据
- [x] 故意把某个 Controller 改成直接注入 Repository，ArchUnit 测试失败

## 备注

- 并发测试是全局锁存在意义的唯一证据，不允许为了跑得快删掉。
- ArchUnit 是唯一不遵循"只测外部可观察行为"的测试；边界约定没有别的强制手段，所以值得这个例外。
- 若测试需要自建数据，通过仓储接口注入，不要为此新增写接口。
