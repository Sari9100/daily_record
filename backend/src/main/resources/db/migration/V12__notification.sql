-- S5(architecture/35) — 앱 내 알림. BaseEntity 미상속 예외(CLAUDE.md 1-1) — refresh_token과 같은 축.
-- created_at 은 엔티티가 Instant.now() 로 채운다(DB 디폴트 없음). deleted_at 은 N8 실행취소(보이기 전
-- 삭제)에서 서비스가 직접 채운다 — @SoftDelete(BaseEntity 전용) 대상이 아니므로 엔티티 cancel()에서 set.
CREATE TABLE notification (
    id                   BIGINT       NOT NULL AUTO_INCREMENT,
    family_id            BIGINT       NOT NULL,
    recipient_person_id  BIGINT       NOT NULL,
    type                 VARCHAR(40)  NOT NULL,
    transaction_id       BIGINT       NULL,
    account_id           BIGINT       NULL,
    payload_json         JSON         NULL,
    dedupe_key           VARCHAR(100) NULL,               -- 취소 시 NULL로 해제
    visible_after        DATETIME(6)  NOT NULL,
    read_at              DATETIME(6)  NULL,
    created_at           DATETIME(6)  NOT NULL,
    deleted_at           DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_notification_dedupe (recipient_person_id, dedupe_key),  -- NULL은 중복 허용
    KEY idx_notification_recipient (family_id, recipient_person_id, read_at, visible_after),
    CONSTRAINT fk_notification_family    FOREIGN KEY (family_id)           REFERENCES family (id),
    CONSTRAINT fk_notification_recipient FOREIGN KEY (recipient_person_id) REFERENCES person (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE person_setting
    ADD COLUMN notify_shared_spend TINYINT(1) NOT NULL DEFAULT 1,
    ADD COLUMN notify_min_amount   BIGINT     NULL;
