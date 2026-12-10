---
phase: 261210-tf8-issue-03-bookrepository-loanrepository-b
plan: 01
subsystem: persistence
tags: [repository, in-memory, seeding, spring-profiles, paging]
status: complete
dependency_graph:
  requires:
    - Book / BookCopy aggregate (issue 02)
    - Loan aggregate + LoanStatus (issue 02)
  provides:
    - BookRepository interface (book/domain)
    - LoanRepository interface (loan/domain)
    - InMemoryBookRepository bean
    - InMemoryLoanRepository bean
    - BookSeeder bean (default profile only)
    - test profile activated for every test
  affects:
    - issue 04 (book query API) consumes BookRepository
    - issue 05 (borrow) consumes LoanRepository + BookRepository
    - issue 06 (return / my-loans) consumes LoanRepository
tech_stack:
  added: []
  patterns:
    - package-by-feature with domain interface + infrastructure implementation
    - ConcurrentHashMap as the only concurrency primitive (no locks at repository level)
    - Locale.ROOT case folding for keyword matching
key_files:
  created:
    - src/main/java/com/example/elibrary/book/domain/BookRepository.java
    - src/main/java/com/example/elibrary/book/infrastructure/InMemoryBookRepository.java
    - src/main/java/com/example/elibrary/loan/domain/LoanRepository.java
    - src/main/java/com/example/elibrary/loan/infrastructure/InMemoryLoanRepository.java
    - src/main/java/com/example/elibrary/book/infrastructure/BookSeeder.java
    - src/test/resources/application.properties
    - src/test/java/com/example/elibrary/book/infrastructure/InMemoryBookRepositoryTest.java
    - src/test/java/com/example/elibrary/loan/infrastructure/InMemoryLoanRepositoryTest.java
    - src/test/java/com/example/elibrary/book/infrastructure/BookSeederTest.java
    - src/test/java/com/example/elibrary/book/infrastructure/BookSeederProfileTest.java
  modified: []
decisions:
  - D-tf8-1: search and countMatching share one normalize+matches predicate, so totalElements can never disagree with page content
  - D-tf8-2: paging offset computed as (long) page * size to avoid int overflow; page<0 / size<1 throw instead of clamping
  - D-tf8-3: InMemoryLoanRepository stores Loan by reference, because a defensive copy would hide returnCopy from active queries
  - D-tf8-4: test profile activated from src/test/resources/application.properties rather than per-class @ActiveProfiles
  - D-tf8-5: @Component rather than @Repository on both implementations — no persistence exceptions to translate
metrics:
  duration: "~18 min"
  completed: 2026-12-10
  tasks: 3
  files: 10
  commits: 3
  plan_head_before: 32cf8976379e925610252f8beb2eada7b21e58ce
  plan_head_after: 8f8a41f416d2941a4af5fa1315312b7fd0b154c5
actuals:
  tokens: 54000
  tasks: 3
  commits: 3
requirements: [REQ-browse-books, REQ-book-detail, REQ-borrow-book, REQ-return-loan, REQ-my-loans]
---

# Phase 261210-tf8 Plan 01: 仓储与种子数据 Summary

为两个聚合各落一个仓储接口 + 并发安全的内存实现，并在默认 profile 启动时写入 9 本可浏览书目、
测试 profile 下完全不播种。这是 04/05/06 唯一的存储层。

## 交付物

| 文件 | 作用 |
|---|---|
| `book/domain/BookRepository` | 四个业务查询：`findById` / `search` / `countMatching` / `save`，零 Spring 依赖 |
| `book/infrastructure/InMemoryBookRepository` | `ConcurrentHashMap` 实现，`@Component`，无锁 |
| `loan/domain/LoanRepository` | 五个业务查询：`findById` / `findActiveByMemberId` / `countActiveByMemberId` / `existsActiveByMemberIdAndBookId` / `save` |
| `loan/infrastructure/InMemoryLoanRepository` | 存引用而非拷贝，`@Component`，无锁 |
| `book/infrastructure/BookSeeder` | `ApplicationRunner` + `@Profile("!test")`，9 本真实书目 |
| `src/test/resources/application.properties` | `spring.profiles.active=test`，让所有测试都不播种 |

## 测试

新增 32 个测试，全部 `shouldXxxWhenYyy` 命名，除 `BookSeederProfileTest` 外都不启动 Spring：

| 测试类 | 数量 | 覆盖 |
|---|---|---|
| `InMemoryBookRepositoryTest` | 14 | 存取、同 id 覆盖、title/author/isbn 大小写不敏感匹配、null/空白不过滤、分页不重不漏且顺序稳定、越界页空列表、`page<0` 与 `size<=0` 抛异常 |
| `InMemoryLoanRepositoryTest` | 9 | 只返在借、按 `borrowedAt` 倒序、计数与列表长度一致、归还后 `exists` 转 false、会员不匹配为 false、已归还仍可按 id 查到 |
| `BookSeederTest` | 7 | 9 本、副本数 1–3 且全部可借、至少一本单副本、至少一本 `Periodicals`、重复 seed 不翻倍、按作者与 ISBN 可命中 |
| `BookSeederProfileTest` | 2 | test profile 下 `BookSeeder` bean 不存在、书目仓储为空 |

`./mvnw test` 全绿：**58 tests, 0 failures, 0 errors**。

## 关键设计取舍

**1. `search` 与 `countMatching` 共用一个谓词。** 两份谓词一旦漂移，04 的 `totalElements`
就会和页面内容对不上，而这个字段是直接暴露给客户端的。共用 `normalize` + `matches` 让这种漂移在结构上不可能发生。

**2. 分页偏移用 `long` 计算。** `int offset = page * size` 在 `page=200_000_000, size=100` 时溢出成负数，
`subList` 会抛 `IndexOutOfBoundsException` 而不是返回空页。`(long) page * size` 加 `offset >= total` 短路解决。

**3. 越界参数抛异常而不是钳制。** `page < 0` / `size < 1` 是编程错误，与 `Book` 构造器拒绝 `copyCount < 1` 同一性质。
钳制会让 04 的 400 校验形同虚设，也让调用方拿到与请求不符的结果。

**4. `Locale.ROOT` 显式折叠大小写。** 无参 `toLowerCase()` 在土耳其语 locale 下把 `I` 折成 `ı`，
同一关键字会在不同机器上命中不同书目。

**5. 借阅仓储存引用，不做防御性拷贝。** `Loan` 可变，归还改的就是仓储里那个对象，所以"归还后立刻查不到在借"
不需要再 `save` 一次。代价是同一对象的并发读写一致性不归仓储管，归 05/06 的全局 `ReentrantLock`（ADR-0002）。
这一条已写进实现类 javadoc。

**6. 用 `@Component` 而不是 `@Repository`。** 后者的价值是持久化异常转换，内存实现里它什么也不做，
只会让人误以为有异常转换。

**7. 测试 profile 靠测试类路径配置，不靠 `@ActiveProfiles`。** 逐个测试类加注解要求以后每个新测试都记得加，
漏一个就会在测试里插种子数据。写在 `src/test/resources/application.properties` 里，一次到位。

**8. 种子幂等用 `countMatching(null)`。** 仓储**故意**没有 `count()`，"查全部"由 `null` 关键字表达，
所以不为此新增一个通用方法。

## 验证

| 门 | 结果 |
|---|---|
| `./mvnw -Dtest=InMemoryBookRepositoryTest test` | 14/14 通过 |
| `./mvnw -Dtest=InMemoryLoanRepositoryTest test` | 9/9 通过 |
| `./mvnw -Dtest='BookSeederTest,BookSeederProfileTest' test` | 9/9 通过 |
| `./mvnw test` | 58/58 通过，BUILD SUCCESS |
| 领域包无 Spring（`book/domain` + `loan/domain`） | 0 处引用 |
| 接口无通用 CRUD（`delete`/`findAll`/`existsById`/`count(`） | 0 处 |
| `BookSeeder` 的 `@Profile("!test")` | 恰好 1 处 |
| `BookSeeder` 无 `elibrary.loan` 依赖 | 0 处 |
| `src/test/resources/application.properties` 含 `spring.profiles.active=test` | 1 处 |
| `git status --short` | 改动只落在 `files_modified` 列出的文件上 |

额外做了一次反向验证（不留任何文件）：用 `-Dspring.profiles.active=default` 重跑
`BookSeederProfileTest`，两条断言按预期失败 —— `beanNamesForType(BookSeeder.class)` 返回
`["bookSeeder"]`、`countMatching(null)` 返回 `9`。这证明"默认 profile 会播种"与"test profile 不播种"
两个方向都成立，而不是只验证了后者。

## 偏差

无。计划按原文执行，未修改 `pom.xml`、`Book`、`BookCopy`、`Loan`、`LibraryProperties`、`ClockConfig`、
`ELibraryApplication`，未引入任何 HTTP 层代码。

## 遗留

无 stub、无跳过测试、无未执行的 `<verify>`。

## 已知边界（有意为之，非缺陷）

- 仓储不提供跨聚合的借阅原子性 —— 那是 05/06 的 `ReentrantLock`（ADR-0002）。
- `size` 的 1..100 业务上限不在仓储里校验，由 04 的 DTO 校验负责；仓储只拒绝 `size < 1`。
- 种子数据重启即丢，这是内存存储的既定范围。

## Self-Check: PASSED

- `BookRepository.java` / `InMemoryBookRepository.java` / `LoanRepository.java` / `InMemoryLoanRepository.java` / `BookSeeder.java` — FOUND
- `src/test/resources/application.properties` — FOUND
- 四个测试类 — FOUND
- 提交 `b59a6b8` / `1dbb01c` / `8f8a41f` — FOUND，均为 HEAD 祖先
