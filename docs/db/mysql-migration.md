# 切换到 MySQL + MyBatis 的操作清单

当前代码仍然跑在内存仓储上，数据库没有接入。本文记录的是：表已经按目标形态建好，代码已经按
"能被 SQL 实现"的形状调整过，真正切库时需要做的动作有哪些。

表结构在 `src/main/resources/db/migration/V1__init.sql`。文件名和目录都是 Flyway 的约定，所以
加完依赖和连接串它就会自动执行，不需要再搬文件。

## 一、已经为切库做好的部分

- **仓储接口按 SQL 的形状定义**：`save` 写整个聚合（书目 + 副本状态），读返回独立副本，不依赖
  引用共享。数据库实现可以原样顶替，接口不用改。理由见 `docs/adr/0005`。
- **应用服务每次修改都显式保存**：`LoanService` 借阅和归还都会 `books.save(book)` 与
  `loans.save(loan)`，不存在"改了没存"的路径。
- **领域对象与存储无关**：`Book` / `BookCopy` / `Loan` 不含任何框架注解，构造与状态迁移都不依赖
  持久化机制。
- **表已建好**：四张表、外键、检查约束、唯一索引齐全，含 MySQL 特有的两处处理（见下节）。
- **测试已与存储解耦**：`LoanServiceTest` 通过仓储回读断言，不依赖内存实现的对象身份。

## 二、表结构里两个不能改错的地方

**1. "同一会员同一本书只有一条在借"用生成列兜底。** MySQL 没有部分索引（PostgreSQL 的
`WHERE returned_at IS NULL`），所以 `loan` 上有一列

```sql
active_book_id CHAR(36) GENERATED ALWAYS AS (IF(returned_at IS NULL, book_id, NULL)) STORED
```

在借时它等于 `book_id`，归还后变 `NULL`；唯一索引 `(member_id, active_book_id)` 里 NULL 不参与
冲突，于是已归还的记录不再限制新借阅。这条约束是应用层 `DuplicateBookRule` 之外的最后一道防线，
`DuplicateKeyException` 应当映射成 `DUPLICATE_ACTIVE_LOAN`。

**2. `member` 表存在的唯一理由是给借阅上限一把可锁的行。** "这个会员最多借 5 本"没法对
`COUNT(*)` 加行锁，只能锁一行。借阅事务的第一条语句就是锁会员行，因此：

- 会员不存在时要先 `INSERT ... ON DUPLICATE KEY UPDATE id = id` 再锁，否则外键和行锁都无从谈起
- `active_loan_count` 是计数器，必须与 `loan` 表在同一事务里增减，`CHECK (>= 0)` 是防漂移的兜底

## 三、切库动作

### 1. 依赖（版本已核对）

`mybatis-spring-boot-starter` 的 4.x 线对应 Spring Boot 4（4.1.0 内部依赖 `mybatis-spring`
4.1.0、`mybatis` 3.5.19、Boot 4.1.0），与本项目的 Boot 4.2 + Java 25 兼容。

```xml
<dependency>
  <groupId>org.mybatis.spring.boot</groupId>
  <artifactId>mybatis-spring-boot-starter</artifactId>
  <version>4.1.0</version>
</dependency>
<dependency>
  <groupId>com.mysql</groupId>
  <artifactId>mysql-connector-j</artifactId>
  <scope>runtime</scope>
</dependency>
<dependency>
  <groupId>org.flywaydb</groupId>
  <artifactId>flyway-core</artifactId>
</dependency>
<dependency>
  <groupId>org.flywaydb</groupId>
  <artifactId>flyway-mysql</artifactId>
</dependency>
```

### 2. 连接与迁移配置

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/elibrary?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true
spring.datasource.username=...
spring.datasource.password=...
spring.flyway.enabled=true
mybatis.mapper-locations=classpath:mappers/*.xml
```

`connectionTimeZone=UTC` 不是可选项：表里用 `DATETIME(6)` 存 UTC，JDBC 若按本地时区转换，借出时间
和应还时间会整体偏移。

### 3. 从行重建领域对象

`Book` 现有的公开构造器接收的是副本数量，不是副本列表。需要加一个 `restore` 工厂（与 `Book.copy()`
同形），`Loan` 同理。这是纯机械工作，等真正接 MyBatis 时再写，避免现在留下没人调用的死代码。

### 4. 实现仓储

新增 `BookMapper` / `LoanMapper`（接口 + `resources/mappers/*.xml`），由它们实现现有的
`BookRepository` / `LoanRepository`。需要留意的几处：

- `search` 的关键词过滤写成 `LIKE CONCAT('%', #{keyword}, '%')`，`%` 和 `_` 要转义，否则用户输入
  会被当成通配符
- 分页写成 `LIMIT #{size} OFFSET #{page} * #{size}`；`countMatching` 单独一条 `COUNT(*)`
- 排序 `ORDER BY title, id`：在 `utf8mb4_0900_ai_ci` 下与 Java 的 `toLowerCase(Locale.ROOT)` 不完全
  等价（重音、大小写折叠规则不同），翻页边界可能不同。要求完全一致就 `ORDER BY title COLLATE utf8mb4_bin`
- `loan` 表不存 `copy_no`（它是 `book_copy` 的派生值），`Loan.copyNo()` 由 join 得到

### 5. 用事务替换那把锁

`LoanService` 里的 `ReentrantLock` 删掉，改为在 `borrow` / `returnLoan` 上加 `@Transactional`，
并把查询换成锁定读：

```sql
-- 借阅：锁会员行 → 取最低编号的可用副本 → 插 loan → 置副本 ON_LOAN → 计数 +1
SELECT id FROM member WHERE id = ? FOR UPDATE;
SELECT id, copy_no FROM book_copy
 WHERE book_id = ? AND status = 'AVAILABLE'
 ORDER BY copy_no LIMIT 1 FOR UPDATE;
INSERT INTO loan (...) VALUES (...);           -- 唯一键冲突 → DUPLICATE_ACTIVE_LOAN
UPDATE book_copy SET status = 'ON_LOAN' WHERE id = ?;
UPDATE member SET active_loan_count = active_loan_count + 1 WHERE id = ?;
```

归还同理：锁会员行 → `SELECT ... FROM loan WHERE id = ? FOR UPDATE`（拿不到即 `LOAN_NOT_FOUND`）
→ 校验归属与是否已还 → 更新 `returned_at`、副本状态、计数 −1。

**加锁顺序**：每个事务只涉及一个会员，且第一件事就是锁会员行，所以后续无论先动 `loan` 还是先动
`book_copy` 都不会形成环。这是全局锁退化成行锁之后仍然无死锁的原因，也是为什么 `member` 表必须存在。

### 6. 读路径的 N+1

`findActiveLoans` 现在是"查在借列表，再逐条回查 Book 补标题作者"。内存里这是免费的，数据库里就是
N+1。切库时改成一条 join 查询，返回 `ActiveLoanResponse` 需要的投影（loan id、book 标题、作者、
副本号、借出与应还时间），不要先取聚合再逐条装配。

### 7. 测试

- 领域与规则单测不受影响
- 仓储测试换成真库：Testcontainers（需 Docker）或 MariaDB4j（进程内，无需 Docker，但与 MySQL 在
  生成列、锁语义上有细微差别）
- `BorrowConcurrencyTest` 只有在真库上才有意义——它要验证的是行锁，不是 JVM 锁

## 四、不变的部分

Controller、DTO、错误码、`@RestControllerAdvice`、领域规则（`LoanLimitRule` / `DuplicateBookRule`）、
分页参数的校验与上限、`library.*` 配置项都不动。切库只替换仓储实现和并发控制手段，接口契约不变。
