-- architecture/45 §2(N-4a). push_subscription은 기술 테이블 — soft-delete를 쓰지 않는다(의도된 차이,
-- P1). refresh_token과 같은 축(BaseEntity 미상속, 물리 관리) — 만료(404/410)되거나 구독 해제 시 행을
-- 지운다. endpoint_hash(SHA-256 hex)에 UNIQUE를 걸어 같은 기기(엔드포인트)가 다시 등록되면(다른 사람이
-- 로그인) upsert로 소유자를 덮어쓴다.
CREATE TABLE push_subscription (
    id               BIGINT        NOT NULL AUTO_INCREMENT,
    family_id        BIGINT        NOT NULL,
    person_id        BIGINT        NOT NULL,
    kind             VARCHAR(10)   NOT NULL,          -- WEB / EXPO(N-4b)
    endpoint         VARCHAR(1024) NOT NULL,           -- WEB=푸시 서비스 URL, EXPO=Expo 토큰
    endpoint_hash    CHAR(64)      NOT NULL,           -- SHA-256 hex(endpoint)
    p256dh           VARCHAR(255)  NULL,
    auth             VARCHAR(255)  NULL,
    user_agent       VARCHAR(255)  NULL,
    created_at       DATETIME(6)   NOT NULL,
    updated_at       DATETIME(6)   NOT NULL,
    last_success_at  DATETIME(6)   NULL,
    failure_count    INT           NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_push_subscription_endpoint_hash (endpoint_hash),
    KEY idx_push_subscription_recipient (family_id, person_id),
    CONSTRAINT fk_push_subscription_family FOREIGN KEY (family_id) REFERENCES family (id),
    CONSTRAINT fk_push_subscription_person FOREIGN KEY (person_id) REFERENCES person (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- [P2] 배포 직후 지난 알림이 한꺼번에 푸시되지 않도록, 기존 행은 전부 pushed_at을 채워 "이미 보낸 것"으로
-- 둔다. 컬럼 추가 직후라 이 시점엔 전체 행이 대상이다.
ALTER TABLE notification ADD COLUMN pushed_at DATETIME(6) NULL;
UPDATE notification SET pushed_at = NOW(6) WHERE pushed_at IS NULL;

-- [P3] 08:00 오늘 일정 푸시 — 사람마다 켜고 끈다(기본 켜짐), 중복 방지용 "마지막 처리일".
ALTER TABLE person_setting
    ADD COLUMN notify_daily_brief   TINYINT(1) NOT NULL DEFAULT 1,
    ADD COLUMN daily_brief_sent_on  DATE       NULL;
