-- Append-only ledger: the app only INSERTs and SELECTs. Each row is the
-- minimum fact needed to rebuild any balance: who (by hash), in or out, how
-- much (integer cents, always positive), and the client idempotency key.
-- (MariaDB dialect: the A50 kernel has no SysV IPC for Postgres — see pom.xml.)
CREATE TABLE ledger_entries (
    id              BIGINT NOT NULL AUTO_INCREMENT,
    user_hash       CHAR(64) NOT NULL,
    direction       VARCHAR(16) NOT NULL,
    amount_cents    BIGINT NOT NULL,
    idempotency_key CHAR(36) NOT NULL,
    created_at      TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT chk_ledger_direction CHECK (direction IN ('in', 'out')),
    CONSTRAINT chk_ledger_amount CHECK (amount_cents > 0),
    CONSTRAINT uq_ledger_idempotency UNIQUE (idempotency_key),
    INDEX idx_ledger_user_created (user_hash, created_at DESC, id DESC)
);
