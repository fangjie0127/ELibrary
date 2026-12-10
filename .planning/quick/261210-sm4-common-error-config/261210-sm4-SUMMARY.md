---
phase: 261210-sm4-common-error-config
plan: 01
subsystem: common
tags: [error-handling, web, configuration, paging]
requires:
  - common/error/ErrorCode
  - common/error/LibraryException
provides:
  - common/web/GlobalExceptionHandler
  - common/web/PageResponse
  - common/LibraryProperties
  - common/ClockConfig
affects:
  - book (后续浏览接口复用 PageResponse 与错误契约)
  - loan (后续借阅/归还复用错误码映射与借期配置)
tech-stack:
  added:
    - spring-boot-starter-validation
  patterns:
    - ProblemDetail (RFC 9457) 统一错误响应
    - 穷尽 switch 表达式做错误码到状态码的编译期校验
    - @ConfigurationProperties record 绑定 + @DefaultValue 默认值
    - 构造器注入 Clock 让时间相关规则可测
key-files:
  created:
    - src/main/java/com/example/elibrary/common/web/GlobalExceptionHandler.java
    - src/main/java/com/example/elibrary/common/web/PageResponse.java
    - src/main/java/com/example/elibrary/common/LibraryProperties.java
    - src/main/java/com/example/elibrary/common/ClockConfig.java
    - src/test/java/com/example/elibrary/common/web/GlobalExceptionHandlerTest.java
    - src/test/java/com/example/elibrary/common/web/PageResponseTest.java
    - src/test/java/com/example/elibrary/common/CommonConfigTest.java
  modified:
    - pom.xml
    - src/main/java/com/example/elibrary/ELibraryApplication.java
decisions:
  - 错误码到状态码用无 default 的穷尽 switch，新增错误码漏映射时编译失败
  - 500 响应只含固定文案与 INTERNAL_ERROR 字面量，堆栈仅进日志
  - PageResponse.of 不对 size 做防御，下界由后续 DTO 校验保证
  - LibraryProperties 在规范构造器里补嵌套对象默认值，因构造器绑定在 library.loan 完全缺失时给出 null
metrics:
  duration: 3min
  tasks: 3
  files: 9
  completed: 2026-12-10T12:42:10Z
status: complete
actuals:
  tokens: 6818
  tasks: 3
  commits: 3
plan_head_before: 622e4be418d822ce083f722771b3d531f47b26b1
plan_head_after: c44882f3a33fd69ad45a84139e2befe1b4b11039
---

# Phase 261210-sm4 Plan 01: 公共基础（错误契约、分页、配置）

用 `ProblemDetail` + 无 `default` 的穷尽 `switch` 落地了统一错误出口，补上 `PageResponse<T>`、`library.*` 配置属性与 UTC `Clock` bean，并加入 `spring-boot-starter-validation`。

## What was built

**错误契约（Task 1）**

- `common/web/GlobalExceptionHandler`（`@RestControllerAdvice`，构造器注入 `Clock`）：
  - `LibraryException` → 状态由 `statusOf(ex.code())` 决定，附加 `code`、`timestamp`、`instance`；
  - `MethodArgumentNotValidException` → 400 + `code=VALIDATION_FAILED` + `errors[]`（`field` / `message`）；
  - `Exception` → 500 + `code=INTERNAL_ERROR` + 固定文案 `An unexpected error occurred`，异常堆栈只进 `log.error`。
- `statusOf` 是私有穷尽 `switch` 表达式，9 个错误码逐条列出，**没有 `default` 分支**；新增错误码漏映射即编译失败。
- `pom.xml` 新增 `spring-boot-starter-validation`（无 version，由 Boot BOM 管理）。

**分页（Task 2）**

- `common/web/PageResponse<T>(content, page, size, totalElements, totalPages)` + `of(...)` 静态工厂，`totalPages` 向上取整；
  `content` 直接引用传入列表（javadoc 已写明）；`size >= 1` 由调用方保证，故不留防御分支。

**配置与时钟（Task 3）**

- `common/LibraryProperties`：`@ConfigurationProperties(prefix = "library")`，嵌套 `Loan(maxActive, period)`，
  默认 `5` 与 `P14D`，`Period` 而非 `Duration`。
- `common/ClockConfig`：`@Bean Clock clock()` 返回 `Clock.systemUTC()`。
- `ELibraryApplication` 加 `@ConfigurationPropertiesScan`。

## 验证

| 命令 / 门 | 结果 |
|---|---|
| `./mvnw -Dtest=GlobalExceptionHandlerTest test` | 3/3 通过 |
| `./mvnw -Dtest=PageResponseTest test` | 4/4 通过 |
| `./mvnw -Dtest=CommonConfigTest test` | 4/4 通过 |
| `./mvnw test` | 26/26 通过，BUILD SUCCESS |
| 分层门：领域包与 `common.error` 无 `org.springframework` | 通过（0 处） |
| 穷尽映射门：`default ->` 计数 | 0；`case ... ->` 计数 9 |

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 1 - Bug] 修复 `library.loan` 完全缺失时嵌套对象为 null 导致 NPE**

- **Found during:** Task 3（`CommonConfigTest.shouldUseDefaultLoanPolicyWhenNothingIsConfigured` 报 `NullPointerException`）
- **Issue:** `@DefaultValue` 只对"嵌套对象存在但某项缺失"生效；当 `library.loan.*` 一个都没配时，构造器绑定把
  `loan` 传成 `null`，`properties.loan().maxActive()` 直接 NPE。而"一个都没配"正是当前 `application.properties` 为空时的默认状态。
- **Fix:** 在 `LibraryProperties` 的规范构造器里补默认值：`loan = (loan != null) ? loan : new Loan(...)`。
  默认值字符串抽成 `DEFAULT_MAX_ACTIVE` / `DEFAULT_PERIOD` 两个常量，被 `@DefaultValue` 与构造器共同引用，避免两处字面量漂移。
- **Files modified:** `src/main/java/com/example/elibrary/common/LibraryProperties.java`
- **Commit:** c44882f

### 计划内但需要注意的点（非偏差）

- 测试未用 `@WebMvcTest`：Boot 4.2 的 `spring-boot-starter-test` 不含 `spring-boot-webmvc-test`，
  按计划改用 `MockMvcBuilders.standaloneSetup(...)`。standalone 默认不带校验器，测试里显式
  `setValidator(new SpringValidatorAdapter(Validation.buildDefaultValidatorFactory().getValidator()))`，
  否则 `@Valid` 不会触发、`MethodArgumentNotValidException` 永远不出现。
- `issues/01-common-error-and-config.md` 的 `Status:` 已改为 `done` 并勾选四条验收标准（该文件不在本计划的代码提交范围内，
  由 orchestrator 的文档提交带走）。

## Deferred Issues

- `HandlerMethodValidationException`（`@RequestParam` / `@PathVariable` 上的约束失败）未处理，按计划留给
  issue 04（book query API）在同一处理器里补一个 `@ExceptionHandler`。当前风险：分页参数越界会落到兜底 500 而非 400。
- `Loan.create(...)` 仍接收 `Duration`，`Period` → `Duration` 的换算（`Duration.ofDays(period.getDays())`）留给后续借阅应用服务，
  本计划按要求未改 `Loan`。

## Known Stubs

None — 无占位实现；`INTERNAL_ERROR` 字面量是刻意设计（领域永不产生该码），不是未完成项。

## Threat Flags

None — 未引入 `threat_model` 之外的新信任边界；`spring-boot-starter-validation` 是 `org.springframework.boot` 官方坐标，版本由 BOM 管理。

## Self-Check: PASSED

- 9 个改动文件全部存在（7 新增 + 2 修改）
- 3 个提交均可从 HEAD 追溯：2e282a3、fe3bd81、c44882f
- `./mvnw test` 26/26 通过
