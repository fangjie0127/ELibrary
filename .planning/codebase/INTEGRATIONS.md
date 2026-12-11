# External Integrations

**Analysis Date:** 2026-12-10
**Corrected:** 2026-12-11

## 结论摘要

**这是一个完全自足的进程内服务：零外部集成。** 没有数据库、没有缓存、没有第三方 API、没有
认证提供方、没有消息队列、没有 webhook、没有 CI/CD 流水线、没有部署平台配置。

唯一跨越进程边界的东西是**入站 HTTP**：客户端（`curl`、评审者、未来的前端）通过
`/api/v1/*` 调用它，服务本身从不向外发起网络请求。

v1 已交付（五个功能、119 个测试用例全绿）。下文描述的是**已实现**的接口与行为，不再是计划。

## APIs & External Services

**出站调用：无。**
- 没有 `RestTemplate` / `RestClient` / `WebClient` / `HttpClient` 的使用
- `pom.xml` 中没有任何第三方 SDK（无 Stripe、无 Supabase、无 AWS、无 OpenAI）
- 因此也没有出站超时、重试、熔断、代理配置需要关心

**入站 HTTP 契约（唯一的外部接口）：**
- 基础路径 `/api/v1`，REST + JSON，资源名用复数
- 端口 `8080`（`application.properties` 的 `server.port` 显式指定）
- 无 CORS 配置（无 `@CrossOrigin`、无 `WebMvcConfigurer`）；`curl` 与同源调用不受影响，
  浏览器跨域调用需要先补配置
- 无 API 网关、无反向代理、无 TLS 终止——纯 HTTP 本地服务

已实现的端点（`BookController` / `LoanController`）：

| 方法 | 路径 | 身份来源 | 成功状态 |
|---|---|---|---|
| GET | `/api/v1/books?page=&size=&q=` | 无 | 200 |
| GET | `/api/v1/books/{bookId}` | 无 | 200 |
| POST | `/api/v1/books/{bookId}/loans` | `X-Member-Id` 头 | 201 + `Location` |
| POST | `/api/v1/loans/{loanId}/return` | `X-Member-Id` 头 | 200 |
| GET | `/api/v1/loans` | `X-Member-Id` 头 | 200 |

错误契约：RFC 9457 `ProblemDetail`（`type`/`title`/`status`/`detail`/`instance`）外加两个
扩展字段 `code` 与 `timestamp`；错误码 `BOOK_NOT_FOUND`、`LOAN_NOT_FOUND`、`BOOK_NOT_AVAILABLE`、
`LOAN_LIMIT_REACHED`、`DUPLICATE_ACTIVE_LOAN`、`LOAN_ALREADY_RETURNED`、`LOAN_NOT_OWNED`、
`INVALID_MEMBER_ID`、`VALIDATION_FAILED`。这是本服务对外的稳定契约，改动等同破坏客户端。

## Data Storage

**Databases:**
- **无。** `pom.xml` 中没有 JPA、JDBC 驱动、连接池，也没有任何嵌入式数据库依赖
- 连接串、schema、迁移脚本（Flyway/Liquibase）均不存在，`src/main/resources/` 下只有
  `application.properties`

**存储形态：进程内存（已实现）**
- 仓储是「接口 + 内存实现」，底层用 `ConcurrentHashMap`；存取独立副本（ADR-0005）
- 数据生命周期等于进程生命周期：重启后回到种子数据，不落盘
- 没有持久化 = 没有备份、没有迁移、没有跨实例共享。多实例部署时每个实例各持一份库存，
  彼此不可见——README「业务假设」第 8 条已把这条写成有意的范围控制

**File Storage:**
- 无。`Book` 只持有元数据，不持有任何电子书文件（spec「不在范围内」明确排除正文阅读与下载）
- 仓库中的 `Backend_Take_Home_E_Library_Service Chinese(6).docx` 是题目原始需求文档，
  不是运行时资源；`spec/`、`docs/adr/` 是设计文档

**Caching:**
- 无。没有 Redis / Caffeine / Ehcache，也没有 Spring Cache 抽象（无 `@EnableCaching`）
- 唯一"缓存"是堆内存里的集合本身

**Seed Data（已实现）：**
- 启动时由 `BookSeeder`（`@Profile("!test")`）载入 9 本真实书目，每本 1–3 个副本，其中两本
  `category` 为 `Periodicals`；**不预置任何借阅**。仓储已有数据时跳过，重复启动不会重复插入
- 因为没有数据库，种子数据写在代码里；测试 profile 不加载 seeder

## Authentication & Identity

**Auth Provider:**
- **无。** 没有 `spring-boot-starter-security`，没有 OAuth2、OIDC、JWT、Session、API key 体系
- 没有 `Member` 实体，没有用户表，没有登录/注册端点

**实现方式（模拟身份，已实现）：**
- 会员身份来自请求头 **`X-Member-Id`**，非空即视为有效会员，**不校验其存在性**
  （因为不存在 Member 实体）——README「业务假设」第 1 条
- 缺失或为空 → `400 INVALID_MEMBER_ID`。这里刻意不用 `401`：没有可"未授权"的认证方案
- 归还只能由借阅人本人执行，否则 `403 LOAN_NOT_OWNED`
- 这意味着**任何客户端都能声称自己是任何会员**。这是作业范围决定的设计，不是疏漏；
  真实系统需要在网关或过滤器层做认证，并把 `memberId` 从可信上下文注入而非直接读头

## Monitoring & Observability

**Error Tracking:**
- 无。没有 Sentry / Datadog / New Relic / OTel 上报端点
- 错误只体现为 HTTP 响应里的 `ProblemDetail`，以及服务端控制台日志

**Logs:**
- Logback 1.6.6 + SLF4J 2.0.20，Spring Boot 默认控制台输出，**没有** `logback-spring.xml`
- 无结构化日志、无日志聚合、无日志文件落盘配置
- `micrometer-observation` 1.18.0 只是 `spring-web` 的传递依赖；没有 actuator，因此没有
  `/actuator/health`、`/actuator/metrics`、`/actuator/prometheus`
- 后果：没有健康检查端点。若将来要容器化，需要先加 `spring-boot-starter-actuator`

## CI/CD & Deployment

**Hosting:**
- 无。这是本地运行的 take-home 交付物，没有云平台、没有 PaaS 配置、没有域名

**CI Pipeline:**
- **无。** 仓库中没有 `.github/workflows/`、`.gitlab-ci.yml`、`Jenkinsfile`、`azure-pipelines.yml`、
  `.circleci/`
- 没有 pre-commit hook、没有 lint/format 门禁。质量门禁只有 `AGENTS.md` 的交付清单：
  提交前 `./mvnw test` 必须全绿

**容器化：**
- 无 `Dockerfile`、无 `docker-compose.yml`、无 `k8s/` 清单
- `spring-boot-maven-plugin` 具备 `build-image` 能力（`HELP.md` 提到），但没有配置，
  需要本地有 Docker 才能用

## Environment Configuration

**Required env vars:**
- **无。** 服务启动不需要任何环境变量、不需要数据库连接串、不需要 API key
- `src/main/resources/application.properties` 含应用名、`server.port` 与 `library.*` 业务配置
- 业务配置项通过 `@ConfigurationProperties`（`LibraryProperties`）绑定，默认值只在 properties 里；
  可用 profile、环境变量或命令行参数覆盖

**Secrets location:**
- 不存在密钥。没有 `.env`、没有 `credentials.*`、没有证书/私钥文件、没有 `.npmrc` 类凭据
- 因为没有外部服务，也就没有"密钥该放哪"的问题；将来若引入任何外部服务，
  `.gitignore` 目前只覆盖 `target/`、`HELP.md`、IDE 配置，需要补上密钥文件模式

## Webhooks & Callbacks

**Incoming:**
- 无。没有接收第三方回调的端点，没有签名校验逻辑

**Outgoing:**
- 无。服务不主动通知任何外部系统；借阅到期不会推送提醒（`dueAt` 仅用于展示，
  不参与任何判定——README「业务假设」第 4 条）

## 集成边界上的注意事项

**唯一的跨边界契约是 HTTP 响应体。**
因为没有数据库兜底，`ProblemDetail` 的字段集合（含 `code`、`timestamp` 扩展）与分页响应结构
（`content` / `page` / `size` / `totalElements` / `totalPages`）就是客户端能依赖的全部。
修改它们等于破坏集成契约——这也是 README 选择"包一层分页对象而非裸数组"的原因。

**并发语义是本服务对外承诺的一部分。**
借阅与归还由一把进程级 `ReentrantLock` 串行化（`docs/adr/0002`）。这个承诺只在**单 JVM**
内成立：一旦横向扩容，两个实例会各自放行最后一次借阅，产生超借。没有分布式锁、没有数据库
行锁可以兜底。若未来要支持多实例，必须把不变式下沉到持久层（行锁或乐观锁），
这一步在 ADR-0002 的「后果」里已写明。

**没有任何外部依赖 = 测试不需要替身。**
没有 WireMock、没有 Testcontainers、没有嵌入式数据库要起。测试用真实 service + 内存仓储：
Controller 用 `MockMvc` standalone，端到端用 `@SpringBootTest` + `webAppContextSetup`——见 `TESTING.md`。

---

*Integration audit: 2026-12-10*
