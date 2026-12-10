# Codebase Concerns

**Analysis Date:** 2026-12-10

## 阅读前提：当前仓库的真实状态

本仓库处于"**文档已完成、代码未开始**"的状态，这个事实决定了本文档的性质：

- `src/` 下共 **2 个 Java 文件、26 行**：`src/main/java/com/example/elibrary/ELibraryApplication.java`（13 行）
  与 `src/test/java/com/example/elibrary/ELibraryApplicationTests.java`（13 行）。没有任何 `book` / `loan` /
  `common` 包，没有 Controller、Service、Repository、DTO、异常处理器。
- 但文档侧已经写了 **449 行**：`README.md`（220 行）、`spec/电子图书馆服务-20261210-1955.md`（165 行）、
  `GLOSSARY.md`（29 行）、`docs/adr/0001-0003`（35 行）。

因此本文档区分三类问题，避免把"有意不做"当成技术债：

1. **交付风险** —— 文档声称的东西与磁盘上的代码不一致（当前最严重）。
2. **实现阶段的必然陷阱** —— 设计已经定好，但按现有设计直接写下去会踩到的坑（并发、错误映射、测试隔离）。
3. **已声明为范围外的取舍** —— `AGENTS.md` 与 `spec/电子图书馆服务-20261210-1955.md` 的「不在范围内」明确
   排除的东西（数据库、认证、逾期、内容阅读、期刊建模）。这些**不算技术债**，本文档只在它们带来真实风险时
   标注"已声明"。

验证基线（本机实测，非推断）：

```bash
./mvnw -o test              # Tests run: 1, Failures: 0 → BUILD SUCCESS（JDK 25.0.1 + Spring Boot 4.2.0）
./mvnw -o -DskipTests package   # BUILD SUCCESS
curl -s http://localhost:18080/api/v1/books
# {"timestamp":"2026-12-10T12:07:34.579Z","status":404,"error":"Not Found","path":"/api/v1/books"}
```

## Tech Debt

**README 描述的服务不存在，且与 `AGENTS.md` 自相矛盾**

- Issue: `README.md` 用 220 行描述了五个已完成的功能、9 个错误码、可复制的 curl 走查脚本和测试分层表。
  实际代码只有 Spring Boot 骨架。`README.md:28-34` 的 API 表格里每一行都返回 404。
- Files: `README.md`、`src/main/java/com/example/elibrary/ELibraryApplication.java`
- Impact: 这是 take-home 交付物，评审者的第一条命令就会失败；README 作为"设计说明"和"使用说明"混在一份
  文档里，当前读起来是**功能已交付**的陈述。更糟的是 `AGENTS.md:20-23` 的「当前状态」仍写着"只有骨架、
  业务代码与 README 均未开始"，两份文档对同一事实给出相反描述，后续 agent 无法判断该信哪一份。
- Fix approach: 二选一，不要停在中间态 —— (a) 实现后 README 即为真；(b) 实现前在 `README.md` 顶部加一行
  状态横幅（如 `> 状态：设计已定稿，实现进行中。下方 API 与 curl 示例描述目标行为。`），并同步更新
  `AGENTS.md:20-23` 的「当前状态」。README 作为交付物的评分点，不能让评审者自己去猜哪段是真的。

**README 声明的依赖与配置项在构建文件里不存在**

- Issue: `README.md:22` 称 `spring-boot-starter-validation` 是"唯一新增依赖"，但 `pom.xml:32-54` 里没有它。
  `README.md:166-167` 把 `library.loan.max-active` 与 `library.loan.period` 描述为配置项，但
  `src/main/resources/application.properties` 只有一行 `spring.application.name=ELibrary`。
- Files: `pom.xml`、`src/main/resources/application.properties`、`README.md:22`、`README.md:166-167`
- Impact: 两个直接后果 —— (1) 没有 validation starter，DTO 上的 `@Valid` 不会生效，`VALIDATION_FAILED`(400)
  这个已写进 README 错误码表的错误码**不可能被产生**，`page=-1` / `size=0` 会以 500 或静默钳制的形式出现；
  (2) 借阅上限 5 与借期 14 天只能是硬编码常量，README 说的"配置项"名不副实。
- Fix approach: 在 `pom.xml` 加 `spring-boot-starter-validation`；用 `@ConfigurationProperties` 的 record
  （如 `LoanProperties(int maxActive, Duration period)`）配 `@DefaultValue`，并在 `application.properties`
  写出默认值，使 README 的两处声明同时成立。

**Lombok 与"领域不变式"存在结构性冲突**

- Issue: `pom.xml:44-48` 引入 Lombok，并为 `default-compile` / `default-testCompile` 各配了一份
  `annotationProcessorPaths`（`pom.xml:62-97`）。而 `AGENTS.md:99` 要求"优先 `record` 表示不可变值对象与 DTO"，
  `spec:68` 要求"领域类型不带任何框架注解"。
- Files: `pom.xml:44-48`、`pom.xml:62-97`
- Impact: 真正的风险不是编译，而是建模 —— 若给 `Book` 加 `@Data`/`@Setter`，外部就能绕过 `Book.lendCopy()`
  直接改 `BookCopy.status`，ADR-0001 用整个聚合换来的"不超借"不变式当场失效，而这在编译期完全看不出来。
  同时这份双 execution 的 annotation processor 配置是骨架里最容易被误改的一段。
- Fix approach: 领域类只用 `@Getter`（或干脆手写），绝不用 `@Data`/`@Setter`/`@Builder` 于 `Book`/`BookCopy`/
  `Loan`；`BookCopy` 的状态字段设为 private 且不暴露 setter。若实现完成后 Lombok 的实际用途只剩 DTO，考虑
  整体移除（record 已足够），并在 README 记一句取舍。

**文档工作流声明的目录与实际产物位置不一致**

- Issue: `AGENTS.md:140` 与 `docs/agents/issue-tracker.md:3-11` 都规定 issues 与 spec 放在
  `.scratch/<feature-slug>/`，但 `.scratch/` 不存在，spec 实际在 `spec/电子图书馆服务-20261210-1955.md`。
- Files: `AGENTS.md:140`、`docs/agents/issue-tracker.md`、`spec/电子图书馆服务-20261210-1955.md`
- Impact: 后续 agent 按 `AGENTS.md` 指引会去找 `.scratch/`、找不到 spec，或者把新 issue 写进一个没人读的
  目录，形成两套并行的文档位置。
- Fix approach: 把 `AGENTS.md` 与 `docs/agents/issue-tracker.md` 的路径改成 `spec/`（spec 与 issue 同目录，
  `<中文描述>-YYYYMMDD-HHMM.md` 命名），或建 `.scratch/` 并把 spec 移过去 —— 选一个，删掉另一个说法。

**零提交历史**

- Issue: `git log` 报 `your current branch 'main' does not have any commits yet`。`AGENTS.md`、`README.md`、
  `GLOSSARY.md`、`docs/`、`spec/`、需求 docx 全部是 untracked，`pom.xml` 与两个 Java 文件是 staged 但未提交。
- Files: 仓库根目录
- Impact: 交付完全依赖工作区当前状态，误删不可恢复、无法 diff 评审、无法回滚一次失败的实现尝试。作业要求
  交付源码，一个空仓库是硬伤。
- Fix approach: 立刻做一次初始提交（骨架 + 文档），之后按功能小步提交，让"设计 → 实现"的演进本身成为
  可评审的证据。

## Known Bugs

**所有文档化的 API 端点返回 404，且错误体不符合 README 承诺的结构**

- Symptoms: 实测三个端点全部 404，响应体是 Spring 默认 `DefaultErrorAttributes` 结构：
  `{"timestamp","status","error","path"}`。README 承诺的 `type` / `title` / `detail` / `instance` / `code`
  一个都不存在 —— 连 `code` 字段都没有，而 `README.md:61-71` 的错误码表把 `code` 当作客户端的稳定契约。
- Files: `README.md:28-71`、`src/main/resources/application.properties`
- Trigger: 启动应用后 `curl http://localhost:8080/api/v1/books`（或任一 `/api/v1/*` 路径）
- Workaround: 无。这不是实现 bug 而是实现缺失，但在"README 即交付文档"的前提下它表现为文档与行为不一致。
- 附带发现: `spring.mvc.problemdetails.enabled` 未设置，所以连框架级的 RFC 9457 输出都没有打开。若只写
  `@RestControllerAdvice` 而不继承 `ResponseEntityExceptionHandler`（或不开这个开关），404/405/415/
  格式错误 JSON 这几类**框架自己抛的异常**会继续走默认 error body，形成"同一个 API 两种错误结构"。

## Security Considerations

**会员身份完全由客户端自报，`LOAN_NOT_OWNED` 只防误操作不防冒用**

- Risk: 身份取自 `X-Member-Id` 请求头（`spec:89-92`、`README.md:26`），服务端不校验其真实性，也不存在
  Member 实体。任何客户端填入他人的 memberId 即可读取并归还他人的借阅记录。`LOAN_NOT_OWNED`(403) 拦住的
  是"我点错了借阅 id"，不是"我在攻击别人"。此外无速率限制、无请求体大小限制、无 CORS 配置。
- Files: `README.md:26`、`README.md:165`、`spec/电子图书馆服务-20261210-1955.md:89-92`
- Current mitigation: 无。这是**已声明**的范围外内容（`AGENTS.md:120` 禁止引入 Spring Security 或任何登录
  体系；`spec:146` 把认证/授权列入「不在范围内」），不算技术债。
- Recommendations: 三件低成本的事 —— (1) 把 header 解析集中到单一入口（如 `MemberIdResolver` 或
  `@RequestHeader` + 一处 `INVALID_MEMBER_ID` 校验），使将来替换为真实认证时只有一个改动点；(2) README 的
  「业务假设」已写明"非空即有效"，补一句"该 header 可被伪造，不构成认证"；(3) 日志里不要打印完整 memberId
  之外的敏感内容 —— 目前本来也没有。

**框架默认错误响应是"结构不一致"的入口，也是潜在信息泄漏点**

- Risk: 只要有一类异常没被 `GlobalExceptionHandler` 覆盖（`HttpMessageNotReadableException`、
  `MethodArgumentTypeMismatchException`、`NoResourceFoundException`、`HttpRequestMethodNotSupportedException`），
  响应就会退化成 `{"timestamp","status","error","path"}`，客户端的 `code` 分支全部落空。而一旦有人为了
  调试把 `server.error.include-message` 或 `include-stacktrace` 打开，默认 handler 会直接把内部异常信息
  吐给客户端 —— 这正是 `AGENTS.md:92` 明令禁止的"堆栈泄漏"。
- Files: `src/main/resources/application.properties`（当前无任何 `server.error.*` 设置）
- Current mitigation: 无。
- Recommendations: 显式设 `server.error.include-message=never` 与 `server.error.include-stacktrace=never`
  （写出来比依赖默认值更能表达意图）；异常处理器继承 `ResponseEntityExceptionHandler` 或开
  `spring.mvc.problemdetails.enabled=true`；测试里断言"未知路径 404""错误方法 405""坏 JSON 400"三种情况
  的响应体同样带 `code`。

## Performance Bottlenecks

**借阅/归还全局串行（ADR-0002，已声明的取舍）**

- Problem: `docs/adr/0002-global-lock-for-borrow-and-return.md` 规定借与还共用一把进程级
  `ReentrantLock`，所有借还请求排队。
- Files: `docs/adr/0002-global-lock-for-borrow-and-return.md`、未来的 `loan/application/LoanService.java`
- Cause: 三条不变式（不超借、每人 ≤5 条、同书目不得重复在借）跨 Book 与 Loan 两个集合，没有任何单个 key
  能覆盖，所以选择一把粗锁。ADR 已论证并接受。
- Improvement path: 不是拆锁（会引入死锁风险，ADR 已否掉），而是**控制临界区长度**：锁内只做"读聚合 →
  翻转副本状态 → 写 Loan"，出锁后再组装 DTO、格式化时间、拼书名。把 DTO 组装放进锁里会让串行区无谓放大
  数倍。这是实现时最容易写错的一点。

**列表与搜索每次请求全量扫描**

- Problem: `GET /api/v1/books` 的不区分大小写关键字匹配需要遍历全部书目并对 title/author/isbn 各做一次
  小写比较，且每次请求重新构建 DTO。
- Files: 未来的 `book/application/BookService.java`、`book/infrastructure/InMemoryBookRepository.java`
- Cause: 内存实现 + 无索引。8–10 本书的规模下无实际影响。
- Improvement path: 不需要优化。唯一的纪律是**不要**为它提前建倒排索引或缓存 —— 那会在种子数据之上多一份
  需要同步的真相。规模若真的变大，先换仓储实现，而不是在内存里加索引。

## Fragile Areas

**`Book` 聚合的可变状态被读写两类线程共享，ADR-0002 只覆盖了写-写**

- Files: 未来的 `book/domain/Book.java`、`book/domain/BookCopy.java`、
  `book/infrastructure/InMemoryBookRepository.java`
- Why fragile: `Book` 持有一组可变的 `BookCopy`。`POST /books/{id}/loans` 在锁内翻转某个副本的状态，而
  `GET /api/v1/books` 与 `GET /api/v1/books/{id}` **不在锁内**（ADR-0002 的临界区只声明覆盖借阅与归还）。
  如果副本集合是 `ArrayList`，读线程遍历时写线程改状态会抛 `ConcurrentModificationException`；即使集合
  本身并发安全，两次遍历分别数 `totalCopies` 与 `availableCopies` 也会读到"总数已更新、可借数未更新"的
  撕裂视图，直接违反 `README.md:154` 承诺的"由副本集合推导"。
- Safe modification: 副本集合用 `CopyOnWriteArrayList`，或在读取时 `List.copyOf` 取快照；`availableCopies`
  必须在**同一次遍历**里同时数总数与可借数；`BookCopy` 的状态变更只允许经 `Book.lendCopy()` /
  `Book.returnCopy(copyId)`，不暴露 setter（与上文 Lombok 一条联动）。
- Test coverage: 0。`spec:139` 只计划了"10 线程抢最后一本"，那验证的是写-写互斥，**不覆盖"借的同时读列表"**。
  建议补一个：一个线程循环 `GET /api/v1/books`，另一个线程循环借/还，断言读到的 `availableCopies` 永远
  在 `[0, totalCopies]` 且从不抛异常。

**错误码 → HTTP 状态的映射表没有编译期保护**

- Files: 未来的 `common/web/GlobalExceptionHandler.java`、`common/error/ErrorCode.java`
- Why fragile: `spec:102-103` 把映射表定为处理器内的一张私有 `Map<ErrorCode, HttpStatus>`。新增一个
  `ErrorCode` 而忘记加映射时，编译器不报错，运行到那条路径才 500（或 NPE）。README 的错误码表有 9 个码，
  漏一个就是一个未被测试覆盖的 500。
- Safe modification: 用 `EnumMap` 在构造时校验 `values().length == map.size()`，缺映射就让应用启动失败
  （fail fast 优于线上 500）；配一个遍历 `ErrorCode.values()` 的测试，断言每个码都能被映射且有非空 message。
- Test coverage: 0。

**包依赖方向（`common.web` → `common.error` 单向）只靠人自觉**

- Files: 未来的 `common/error/*`、`common/web/*`
- Why fragile: `spec:114-116` 把"领域不知道 HTTP"落成包结构约束，但没有任何机制阻止有人在
  `common/error/BookNotAvailableException.java` 里 `import org.springframework.http.HttpStatus`。一次手快的
  import 就静默摧毁了整个架构主张，而所有测试仍然全绿。
- Safe modification: 加一个 ArchUnit 测试（`noClasses().that().resideInAPackage("..common.error..")
  .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "..common.web..")`）。这是新增
  测试依赖，需在 README 取舍里记一句；若不愿加依赖，退而求其次写一个读源码文件做文本断言的 JUnit 测试。
- Test coverage: 0。

**内存仓储是单例可变状态，会跨测试泄漏**

- Files: 未来的 `book/infrastructure/InMemoryBookRepository.java`、
  `loan/infrastructure/InMemoryLoanRepository.java`、种子数据 seeder
- Why fragile: `@SpringBootTest` 端到端测试（浏览 → 借 → 查在借 → 还 → 再借）会真的写数据。Spring Test 会
  按配置缓存 context，同一 JVM 内多个测试类共享同一个 `@Component` 仓储 —— 结果是"单独跑绿、一起跑红"的
  顺序依赖。若 seeder 不做幂等，每次 context 刷新还会重复插入种子书目，`totalElements` 断言随机失败。
- Safe modification: 仓储提供 `reset()`（仅测试调用）或 seeder 按 id upsert；测试基类在 `@BeforeEach` 重置；
  **不要**用 `@DirtiesContext` 解决（每个类重启一次 context，端到端测试会明显变慢）。
- Test coverage: 0。

**`Instant.now()` 散落会毁掉 `dueAt` 断言**

- Files: 未来的 `loan/application/LoanService.java`、`book/application/*`
- Why fragile: `spec:120` 要求注入 `Clock` 以便借期规则可测，但没有任何测试能强制这一点。只要有一处直接
  写 `Instant.now()`，`dueAt == borrowedAt + 14d` 的断言就会在跨秒/跨日边界偶发失败，而这种 flaky 通常被
  归咎于"测试写得不好"而不是"实现没注入 Clock"。
- Safe modification: `Clock` 作为构造器依赖注入，禁止在 `book`/`loan` 包里出现 `Instant.now()` /
  `LocalDate.now()`；用一个 grep 型测试或 code review 检查项兜住。
- Test coverage: 0。

## Scaling Limits

**进程内存存储（已声明的取舍）**

- Current capacity: 单 JVM 堆内 `ConcurrentHashMap`，8–10 本书、每本 1–3 副本、0 条预置借阅。
- Limit: 重启即丢（`README.md:172` 已声明）；无法多实例部署 —— 两个实例各自持有一份数据，`Location` 头
  指向的借阅在另一个实例上 404；堆内数据无上限、无淘汰。
- Scaling path: `spec:119` 已计划"仓储是接口 + 内存实现"，这是正确的预留。替换为 JDBC/Redis 实现时不改
  领域与 web 层；同时 ADR-0002 的全局锁必须换成数据库行锁或乐观锁（ADR 已写明这一后果）。

**偏移分页 + size 上限 100**

- Current capacity: `page`/`size` 默认 20、上限 100（`spec:86`）。
- Limit: 数据量大时深分页需要全量扫描；无游标分页、无排序参数（`spec:155` 已声明不做）。
- Scaling path: 当前规模下无收益，不做。唯一要求是**越界参数返回 400 而不是静默钳制**（`spec:47`），这依赖
  上文的 validation 依赖真的被加上。

## Dependencies at Risk

**Java 25 运行时（最高交付风险）**

- Risk: `pom.xml:30` 设 `java.version=25`。评审机器若只有 JDK 21 或 17，`./mvnw test` 会以
  `invalid target release: 25` 直接失败，评审者连第一个测试都跑不起来。
- Impact: 交付无法被运行 = 无法被评分。本机已验证：JDK 25.0.1 + Spring Boot 4.2.0，`./mvnw -o test` 通过。
- Migration plan: 保持 25（骨架如此，`AGENTS.md` 说不改），但 `README.md:7` 必须把"需要 JDK 25"写成
  前置条件的第一行并给出 `java -version` 检查命令。若想扩大可运行范围，降到 21 是唯一需要改一行的动作。

**Spring Boot 4.2.0 上的 Mockito 动态 agent**

- Risk: 实测 `./mvnw test` 输出
  `Mockito is currently self-attaching to enable the inline-mock-maker. This will no longer work in future releases of the JDK`
  与 `Dynamic loading of agents will be disallowed by default in a future release`。
- Impact: 现在只是 warning；一旦 JDK 关闭动态 attach，所有 `@MockBean`/`mock()` 测试会失败。本作业几乎不
  需要 mock（`spec:131` 明确"不断言方法被调用过"），所以影响面小，但 warning 会出现在评审者的终端里。
- Migration plan: 在 `maven-surefire-plugin` 里配 `-javaagent:${settings.localRepository}/net/bytebuddy/
  byte-buddy-agent/.../byte-buddy-agent.jar`，或加 `-XX:+EnableDynamicAgentLoading`。更简单的路：不写 mock
  测试，warning 自然消失。

**Lombok 在 Java 25 上的注解处理器**

- Risk: `pom.xml:62-97` 为编译与测试编译各配了一份 `annotationProcessorPaths`。JDK 升级或 Lombok 版本
  由 parent 隐式管理时，这段配置是最先坏的地方（表现为"编译期找不到 getter"）。
- Impact: 本机实测编译通过；风险在于未来的 JDK/Lombok 组合。
- Migration plan: 按 `AGENTS.md:99` 用 record 承载 DTO，把 Lombok 的使用面压到最小；若实现后 Lombok 只剩
  一两个 `@Getter`，直接删掉依赖与那两段 annotation processor 配置。

## Missing Critical Features

**五个必需功能全部未实现**

- Problem: 浏览书籍、查询详情、借阅、归还、查看在借 —— 0 实现。`src/main/java` 下没有 `book` / `loan` /
  `common` 任何包。
- Blocks: `AGENTS.md:125-134` 的交付检查清单全部未达成：`./mvnw test` 虽绿但只跑一个 context 测试；五个
  功能无法通过 HTTP 调通；README 的 curl 走查第 1 步即 404。

**种子数据 seeder 不存在**

- Problem: `README.md:14` 与 `README.md:173` 承诺启动载入 8–10 本真实书目（其中至少一本 `category` 为期刊），
  但启动日志（实测）只有 Tomcat 与 DispatcherServlet 初始化，没有任何 seeder 输出。
- Blocks: 评审者"第一个请求就有数据"的体验；`README.md:131-137` 的"借光看 409"演示无法进行，因为没有任何
  书目可借。

**没有任何业务测试**

- Problem: `src/test/java` 下只有 `ELibraryApplicationTests.contextLoads()`。它是 `@SpringBootTest` 默认的
  MOCK web 环境 —— **不会启动 Tomcat、不会注册任何端点**，所以它能通过恰恰是因为没有端点可测。这个测试
  通过**不能**作为"服务可用"的证据，这是一个容易被误读的绿灯。
- Blocks: 重构安全网；ADR-0002 的正确性没有任何证据；`spec:129-142` 规划的 5 层测试全部缺失。

## Test Coverage Gaps

| 层次（按 `spec:129-142`） | 现状 | 风险 | 优先级 |
|---|---|---|---|
| 领域单测：副本选取顺序、无可借拒绝、归还恢复可借、拒绝二次归还 | 0 | ADR-0001 的聚合不变式无证据 | 高 |
| 应用服务单测：上限 5、重复书目、书目不存在、非本人归还、重复归还 | 0 | 三条借阅规则只在文档里存在 | 高 |
| Controller `@WebMvcTest`：201+`Location`、409 错误体、缺 header 400、分页越界 400 | 0 | 错误契约（README 的 9 个 code）完全未验证 | 高 |
| `@SpringBootTest` 端到端：浏览 → 借 → 查在借 → 还 → 再借 | 0（`contextLoads` 不算） | 唯一能证明"五功能串起来"的测试 | 高 |
| 并发：10 线程抢最后一本副本，恰好 1 成功 | 0 | 这是 ADR-0002 锁确实起作用的**唯一**证据，`spec:139` 明确"不可省" | 高 |
| 读写并发：借/还的同时 `GET /books` 不撕裂、不抛异常 | 0（**spec 未规划**） | 见「Fragile Areas」第一条，当前设计存在真实缺口 | 中 |
| `ErrorCode` 全覆盖映射测试 | 0 | 新增错误码漏映射 = 运行时 500 | 中 |
| 包依赖方向（`common.web` → `common.error` 单向） | 0 | 架构主张无自动校验 | 中 |
| 框架级错误路径：未知路径 404、错误方法 405、坏 JSON 400 的响应体一致性 | 0 | 两种错误结构并存 | 中 |
| 覆盖率门槛 | 未设（`spec:142` 明确不设） | —— | 不是缺口 |

## Suggested Fix Order

按"解除交付阻塞"排序，不是按严重度：

1. **做一次初始 commit**（骨架 + 文档），先让仓库有可回滚的基线。
2. **补 `pom.xml` 的 validation 依赖 + `application.properties` 的 `library.loan.*` 默认值与 `server.error.*`**，
   让 README 关于依赖与配置的陈述先变成真的。
3. **实现 `common/error` + `common/web`**（`ErrorCode`、领域异常基类、`GlobalExceptionHandler` 继承
   `ResponseEntityExceptionHandler`），并配 `ErrorCode` 全覆盖测试 —— 先有错误契约，后面每个功能都能复用。
4. **实现 `book` 包**（聚合 + 仓储 + seeder + 列表/详情），同时确定副本集合的并发策略（`CopyOnWriteArrayList`
   或读时快照），别等到写 `loan` 时再补。
5. **实现 `loan` 包**（全局锁 + 三条不变式 + 借/还/在借），锁内只做状态变更。
6. **补齐测试**：领域 → 应用服务 → Controller → 端到端 → 并发（含读写并发那条 spec 漏掉的）。
7. **最后改 README**：去掉/坐实状态横幅，更新「当前状态」，确认每个 curl 示例都真的跑过。

---

*Concerns audit: 2026-12-10*
