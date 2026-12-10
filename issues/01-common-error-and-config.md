# 01 — 公共基础：错误码、统一异常、分页与配置

Status: done
Blocked by: —

## 目标

把横切关注点先立起来：错误码、领域异常基类、web 层的状态码映射与统一异常处理、分页响应封装、配置属性与 `Clock` bean。

## 已完成

- `common/error/ErrorCode`：纯枚举，只有错误码与默认英文消息，**不引用任何 HTTP 类型、不依赖 Spring**。
- `common/error/LibraryException`：只持有 `ErrorCode` 的运行时异常基类。

## 本计划落地（已完成，见 quick/261210-sm4-common-error-config）

- `common/web/GlobalExceptionHandler`（`@RestControllerAdvice`）：
  - `LibraryException` → `ProblemDetail`，附加 `code` 与 `timestamp` 扩展字段
  - `MethodArgumentNotValidException` → 400 `VALIDATION_FAILED`，列出字段错误
  - 兜底 `Exception` → 500，不泄漏堆栈或内部类名
- 错误码 → 状态码映射：**穷尽 `switch` 表达式**（`HttpStatus statusOf(ErrorCode code)`），不加
  `default` 分支，新增错误码漏写映射时编译失败。spec 已同步修正为这一写法。
- `common/web/PageResponse<T>` record：`content, page, size, totalElements, totalPages`，附静态工厂。
- `common/LibraryProperties`（`@ConfigurationProperties`）：`library.loan.max-active`（默认 5）、
  `library.loan.period`（默认 `P14D`）。
- `common/ClockConfig`：注册 `Clock.systemUTC()` 为 bean。
- `pom.xml` 新增 `spring-boot-starter-validation`。

## 验收标准

- [x] `./mvnw test` 通过
- [x] 异常处理器不返回任何堆栈或内部类名
- [x] 配置项可通过 `application.properties` 覆盖
- [x] 领域包与 `common.error` 中不存在 `org.springframework` 与 `org.springframework.http` 导入

## 备注

映射用 `switch` 而非 `Map` 是已确认的决定：编译期穷尽性检查是它唯一的价值来源。若日后要改成查表，
必须同时放弃"漏写映射编译失败"这个保证，并在 ADR 或 README 里说明。
