-- architecture/25 §2.1 (= architecture/15 §6 DDL 그대로, 번호만 V7).
-- 계좌 공유(grant). BaseEntity 6컬럼 + alive_uk 유니크 — 기존 컨벤션(V1) 그대로.
CREATE TABLE account_grant (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    family_id          BIGINT       NOT NULL,
    account_id         BIGINT       NOT NULL,
    grantee_person_id  BIGINT       NOT NULL,
    can_spend          TINYINT(1)   NOT NULL DEFAULT 1,
    can_view_all       TINYINT(1)   NOT NULL DEFAULT 0,
    monthly_limit      BIGINT       NULL,                 -- 원 단위, NULL=무제한 (S7에서 사용)
    created_at         DATETIME(6)  NOT NULL,
    created_by         BIGINT       NULL,
    updated_at         DATETIME(6)  NOT NULL,
    updated_by         BIGINT       NULL,
    deleted_at         DATETIME(6)  NULL,
    deleted_by         BIGINT       NULL,
    alive_uk BIGINT AS (IF(deleted_at IS NULL, 0, TIMESTAMPDIFF(MICROSECOND, '1970-01-01', deleted_at))) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uk_account_grant (account_id, grantee_person_id, alive_uk),
    KEY idx_account_grant_grantee (family_id, grantee_person_id),
    CONSTRAINT fk_account_grant_family  FOREIGN KEY (family_id)         REFERENCES family (id),
    CONSTRAINT fk_account_grant_account FOREIGN KEY (account_id)        REFERENCES account (id),
    CONSTRAINT fk_account_grant_grantee FOREIGN KEY (grantee_person_id) REFERENCES person (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
