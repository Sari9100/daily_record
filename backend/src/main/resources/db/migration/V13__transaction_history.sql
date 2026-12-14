-- S6(architecture/36) — 거래 변경 이력. 추가 전용, BaseEntity 미상속 예외(CLAUDE.md 1-1) — notification과
-- 같은 축. 영구 보관(삭제·정리 작업 없음). changed_at 은 엔티티가 Instant.now() 로 채운다.
CREATE TABLE transaction_history (
    id                    BIGINT       NOT NULL AUTO_INCREMENT,
    family_id             BIGINT       NOT NULL,
    transaction_id        BIGINT       NOT NULL,
    action                VARCHAR(20)  NOT NULL,          -- CREATE/UPDATE/DELETE/RESTORE
    changed_by_person_id  BIGINT       NULL,
    changed_via           VARCHAR(20)  NOT NULL DEFAULT 'APP',  -- APP/HERMES
    changed_fields        VARCHAR(500) NULL,
    before_json           JSON         NULL,
    after_json            JSON         NULL,
    changed_at            DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    KEY idx_transaction_history_tx (family_id, transaction_id, changed_at),
    CONSTRAINT fk_transaction_history_family FOREIGN KEY (family_id)      REFERENCES family (id),
    CONSTRAINT fk_transaction_history_tx     FOREIGN KEY (transaction_id) REFERENCES `transaction` (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
