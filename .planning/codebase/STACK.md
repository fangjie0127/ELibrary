# Technology Stack

**Analysis Date:** 2026-12-10
**Corrected:** 2026-12-11

## 实现现状（先读这一段）

技术栈已定，**业务代码已全部落地**：五个功能实现完毕，`./mvnw test` 全绿（19 个测试类、119 个用例）。
本文中的版本号来自实际解析的依赖树（`./mvnw dependency:tree`），配置项来自
`src/main/resources/application.properties`。

与原文的两点差异：

- **`spring-boot-starter-validation` 最终没有引入**。原计划加它并在 DTO 上写 `@Valid`，落地时撤销：
  API 没有请求体，分页上限来自配置（注解参数必须是编译期常量），校验只能留在 `BookQueryService`。
  理由已写进 README「设计取舍」。因此 `VALIDATION_FAILED` 由应用服务与
  `GlobalExceptionHandler.handleTypeMismatch` 产生。
- 新增了 `archunit-junit5`（test scope），只用于 `ArchitectureTest` 的三条包依赖规则。

## Languages

**Primary:**
- Java 25 —— `pom.xml` 中 `<java.version>25</java.version>`；本机 JDK 为 `openjdk 25.0.1`
  （`./mvnw -v` 实测）。编译由 `spring-boot-starter-parent` 派生的 `maven-compiler-plugin` 以
  release 25 执行。

**Secondary:**
- XML —— `pom.xml`（Maven 构建描述）
- Properties —— `src/main/resources/application.properties`
- Markdown —— `README.md`、`AGENTS.md`、`GLOSSARY.md`、`spec/*.md`、`docs/adr/*.md`、`docs/agents/*.md`

代码标识符、注释、测试名用英文；文档（README、spec、ADR、GLOSSARY）用中文，这是 `AGENTS.md`
「编码约定」明确的分工。

## Runtime

**Environment:**
- JVM 25（JDK 25.0.1，`java.version=25`）
- 内嵌 **Tomcat 11.0.27**（`org.apache.tomcat.embed:tomcat-embed-core`，由
  `spring-boot-starter-tomcat` 引入），Servlet 栈而非 Reactive 栈
- 监听 `http://localhost:8080`，由 `application.properties` 的 `server.port=8080` 显式指定

**Package Manager:**
- Maven **3.10.2**，通过 Maven Wrapper 调用：`./mvnw` / `mvnw.cmd`
- Wrapper 配置：`.mvn/wrapper/maven-wrapper.properties`（`wrapperVersion=3.3.4`、
  `distributionType=only-script`、`distributionUrl` 指向 Maven 3.10.2 的 bin.zip）
- Lockfile：**无**。Maven 不使用 lockfile，所有传递依赖版本由 `spring-boot-starter-parent:4.2.0`
  的 BOM 统一管理——升级 Spring Boot 即整体升级，不要逐个依赖写死版本

## Frameworks

**Core:**
- **Spring Boot 4.2.0** —— `pom.xml` 的 `spring-boot-starter-parent`
- **Spring Framework 7.1.0** —— 传递依赖（`spring-web`、`spring-webmvc`、`spring-core`）
- `spring-boot-starter-web:4.2.0` —— Spring MVC + 内嵌 Tomcat，**不是 WebFlux**。写阻塞式
  Controller / `@RestControllerAdvice`，不要用 `Mono` / `Flux`
- `spring-boot-starter-jackson:4.2.0` —— JSON 序列化，内含 **Jackson 3.1.8**
  （`tools.jackson.core:jackson-databind`）

**Testing:**
- `spring-boot-starter-test:4.2.0`，实测解析出的版本：
  - JUnit Jupiter **6.1.3**（`org.junit.jupiter:junit-jupiter`，含 `-params`、`-engine`）
  - Mockito **5.24.0**（`mockito-core` + `mockito-junit-jupiter`）
  - AssertJ **3.27.7**
  - Hamcrest **3.0**
  - JsonPath **3.0.0**、JSONAssert **1.5.3**（MockMvc 的 `jsonPath` 断言依赖它们）
  - Awaitility **4.3.0**（异步/并发测试可用）
  - `spring-test:7.1.0`（`MockMvc`、`@WebMvcTest`、`@SpringBootTest`）

**Build/Dev:**
- `spring-boot-maven-plugin:4.2.0` —— 打可执行 jar（`repackage`），也提供 `spring-boot:run`
  与 `build-image`
- `maven-compiler-plugin` —— 版本由 parent 管理；`pom.xml` 中显式为 `default-compile` 与
  `default-testCompile` 两个 execution 配置了 `annotationProcessorPaths` 指向 Lombok
- `spring-boot-devtools:4.2.0` —— `runtime` + `optional`，仅本地热重启

## Key Dependencies

**Critical:**
- 无第三方业务依赖。整个应用的"关键依赖"就是四个 starter / 工具库，没有 HTTP 客户端、没有
  模板引擎、没有消息队列客户端。

**Infrastructure:**
- **Lombok 1.18.48** —— `optional`，`pom.xml` 已配置 annotation processor（compile 与
  test-compile 各一次）。注意：`AGENTS.md` 要求 DTO 与值对象优先用 `record`，Lombok 只在
  确实需要可变实体时使用
- **Logback 1.6.6** + `slf4j-api 2.0.20` —— 由 `spring-boot-starter-logging` 传递引入，使用
  Spring Boot 默认控制台格式，无自定义 `logback-spring.xml`
- **micrometer-observation 1.18.0** —— 经 `spring-web` 传递引入，**没有** `spring-boot-starter-actuator`，
  因此没有 `/actuator/health`、没有指标端点、没有 tracing 上报
- `snakeyaml 2.7`、`jakarta.annotation-api 3.0.0`、`jspecify 1.0.1` —— 框架传递依赖，业务代码
  通常不会直接引用

**明确不存在（不要去找）：**
- `spring-boot-starter-data-jpa`、JDBC 驱动、H2/Postgres/MySQL —— 无数据库
- `spring-boot-starter-security` —— 无认证框架
- `spring-boot-starter-validation` —— **有意不引入**，见下方风险项
- `spring-boot-starter-actuator`、`micrometer-registry-*` —— 无可观测性端点
- Flyway / Liquibase —— 无迁移工具（无 schema 可言）
- Redis / Kafka / RabbitMQ 客户端
- Testcontainers / REST Assured / WireMock —— 测试只依赖 `spring-boot-starter-test`

## Configuration

**Configuration:**
- 主配置：`src/main/resources/application.properties`——应用名、`server.port=8080`、`library.loan.max-active`、
  `library.loan.period`、`library.page.default-size`、`library.page.max-size`
- 测试配置：`src/test/resources/application.properties`（`spring.profiles.active=test`）与
  `application-test.properties`（同样的 `library.*` 取值，不含 `server.port`）
- 无 YAML、无 `.env`、无配置中心；`src/main/resources/` 下没有任何密钥文件

**Build:**
- `pom.xml` —— 唯一构建描述，groupId `com.example`、artifactId `ELibrary`、version `0.0.1-SNAPSHOT`、
  打包类型默认 `jar`
- `.mvn/wrapper/maven-wrapper.properties` —— Wrapper 下载源与版本
- `mvnw` / `mvnw.cmd` —— `.gitattributes` 强制 `mvnw` 用 LF、`*.cmd` 用 CRLF，改动这两个文件时
  不要换行符归一化

**业务配置项（已落地）**：
- `library.loan.max-active` —— 每位会员在借上限，当前值 5
- `library.loan.period` —— 借期，当前值 `P14D`；只接受天数，含月/年的值在启动时被拒绝
- `library.page.default-size` / `library.page.max-size` —— 分页默认 20、上限 100
- `server.port` —— 8080

绑定用 `@ConfigurationProperties`（`LibraryProperties`，纯 record，无 `@DefaultValue`），
默认值只在 properties 里；缺配置就在启动时失败，不静默回退。

## 依赖引入策略（来自 `AGENTS.md`）

这是一个后端 take-home，技术选型本身就是评估项。约束是硬的：

- **禁止**引入数据库 / JPA / Redis / 消息队列 / Spring Security / 登录体系
- 存储用进程内存（`ConcurrentHashMap` 或加锁集合），重启即丢是**有意**的范围控制
- 确需新增依赖时，必须在 `README.md` 的「设计取舍」里写明原因
- 实际新增的只有 `archunit-junit5`（test scope，用于包依赖断言）；`spring-boot-starter-validation`
  规划过但**有意未引入**（见下）

## 版本风险与注意事项

**`spring-boot-starter-validation` 有意未引入。**
`jakarta.validation` 与 Hibernate Validator 都不在 classpath 上，写 `@Valid` / `@NotBlank` 会编译失败。
这不是遗漏：本 API 没有请求体，入参只有查询参数与 `X-Member-Id`；分页上限来自配置，注解参数必须是
编译期常量，绑不上配置值。要满足"上限可配"，校验只能留在 `BookQueryService` 一处。
`VALIDATION_FAILED`(400) 由 `BookQueryService.resolvePage/resolveSize` 与
`GlobalExceptionHandler.handleTypeMismatch` 产生。不要重新加回该依赖。

**Jackson 3 而非 Jackson 2。**
`tools.jackson.core:jackson-databind:3.1.8` 的包名是 `tools.jackson.*`；注解仍是
`com.fasterxml.jackson.annotation` 2.21。写自定义序列化器或直接注入 `ObjectMapper` 时，
导入路径与网上绝大多数 Spring Boot 3 示例不同（`tools.jackson.databind.ObjectMapper`，
Spring Boot 4 中常用 `JsonMapper`）。不确定时优先靠 `ProblemDetail` 与 `record` DTO 让框架
自动序列化，不要手写 mapper。

**Java 25 + Spring Boot 4.2.0 都是很新的版本。**
遇到 API 疑问时以 `./mvnw dependency:tree` 与框架自带类为准，不要照抄 Boot 3.x / JDK 21 的写法。
`ProblemDetail`（RFC 9457）在 Spring Framework 7 中依然是首选错误载体。

**Lombok 与 record 并存。**
`pom.xml` 配好了 Lombok 注解处理器，但项目约定优先 `record`。混用会让 DTO 风格分裂；建议只在
需要可变状态的领域实体上使用 Lombok，DTO 一律 `record`。

**Maven 没有 lockfile。**
不要为了"可复现"去逐个钉版本；版本一致性由 parent BOM 保证。如需排查实际版本，运行
`./mvnw dependency:tree`。

## 常用命令

```bash
./mvnw spring-boot:run                 # 本地启动，默认 http://localhost:8080
./mvnw test                            # 全部测试（提交前必须全绿）
./mvnw test -Dtest=LoanServiceTest     # 单个测试类
./mvnw test -Dtest=LoanServiceTest#shouldRejectSixthLoanWhenLimitReached
./mvnw -q -DskipTests package          # 打包 → target/ELibrary-0.0.1-SNAPSHOT.jar
./mvnw dependency:tree                 # 排查实际解析到的依赖版本
java -jar target/ELibrary-0.0.1-SNAPSHOT.jar   # 以可执行 jar 运行
```

## Platform Requirements

**Development:**
- JDK 25（编译与运行都要求；`java.version=25`）
- 无需预装 Maven——`./mvnw` 会自行下载 Maven 3.10.2 到 `~/.m2/wrapper/dists`
- 首次构建需能访问 Maven Central（`repo.maven.apache.org`）
- IntelliJ IDEA 已作为本地 IDE（`.idea/misc.xml` 中 `project-jdk-name="25"`），但 `.idea/` 已被
  `.gitignore` 忽略，不随仓库分发
- `.gitignore` 忽略 `target/`、`HELP.md`、IDE 配置；不要提交这些

**Production:**
- 交付形态是本地运行的可执行 jar（`./mvnw package` → `java -jar`），没有容器化产物：
  仓库中**没有** `Dockerfile`、`docker-compose.yml`、`k8s/` 清单
- 无外部依赖意味着单进程自足：不需要数据库连接串、不需要消息中间件、不需要对象存储
- 数据全在堆内存，进程重启即回到种子数据；多实例部署会各自持有一份互不可见的数据——
  这是 take-home 场景下的已知限制，已在 README「业务假设」第 8、9 条记录

---

*Stack analysis: 2026-12-10*
