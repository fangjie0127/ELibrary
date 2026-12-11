-- Target schema for the MySQL port.
--
-- Nothing executes this yet: the service still runs on the in-memory repositories. The file is
-- named for Flyway so that adding flyway-core plus a datasource is all the wiring the port needs.
-- See docs/db/mysql-migration.md for the full switch-over checklist.
--
-- Conventions:
--   * ids are UUIDs stored as CHAR(36); readable in a SQL client at the cost of 16 bytes per row
--   * timestamps are DATETIME(6) holding UTC; the JDBC connection pins connectionTimeZone=UTC
--   * "active loan" is returned_at IS NULL, never a status column (see docs/adr/0001)

CREATE TABLE book (
    id             CHAR(36)      NOT NULL,
    title          VARCHAR(255)  NOT NULL,
    author         VARCHAR(255)  NOT NULL,
    isbn           VARCHAR(32)   NOT NULL,
    category       VARCHAR(64)   NOT NULL,
    published_year SMALLINT      NOT NULL,
    description    VARCHAR(1024) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_book_isbn (isbn),
    KEY idx_book_title (title)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4;

CREATE TABLE book_copy (
    id      CHAR(36)          NOT NULL,
    book_id CHAR(36)          NOT NULL,
    copy_no SMALLINT UNSIGNED NOT NULL,
    status  VARCHAR(16)       NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_copy_book_no (book_id, copy_no),
    KEY idx_copy_book_status (book_id, status),
    CONSTRAINT fk_copy_book FOREIGN KEY (book_id) REFERENCES book (id),
    CONSTRAINT ck_copy_status CHECK (status IN ('AVAILABLE', 'ON_LOAN'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4;

-- The row a borrow locks first. It exists so that "this member holds at most N loans" has a single
-- row to serialise on; counting loan rows cannot be locked the same way. A borrow therefore has to
-- ensure the member exists (INSERT ... ON DUPLICATE KEY UPDATE id = id) before it locks it.
CREATE TABLE member (
    id                VARCHAR(64) NOT NULL,
    active_loan_count INT         NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT ck_member_active_count CHECK (active_loan_count >= 0)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4;

CREATE TABLE loan (
    id          CHAR(36)    NOT NULL,
    book_id     CHAR(36)    NOT NULL,
    copy_id     CHAR(36)    NOT NULL,
    member_id   VARCHAR(64) NOT NULL,
    borrowed_at DATETIME(6) NOT NULL,
    due_at      DATETIME(6) NOT NULL,
    returned_at DATETIME(6) NULL,
    -- MySQL has no partial index, so the "one active loan per member per book" rule is enforced
    -- through a generated column: the book id while the loan is active, NULL once it is returned.
    -- NULLs do not collide in a unique index, so returned rows stop constraining anything.
    active_book_id CHAR(36) GENERATED ALWAYS AS (
        IF(returned_at IS NULL, book_id, NULL)
    ) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uk_loan_active_book (member_id, active_book_id),
    KEY idx_loan_member_active (member_id, returned_at),
    KEY idx_loan_copy (copy_id),
    CONSTRAINT fk_loan_book FOREIGN KEY (book_id) REFERENCES book (id),
    CONSTRAINT fk_loan_copy FOREIGN KEY (copy_id) REFERENCES book_copy (id),
    CONSTRAINT fk_loan_member FOREIGN KEY (member_id) REFERENCES member (id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4;
