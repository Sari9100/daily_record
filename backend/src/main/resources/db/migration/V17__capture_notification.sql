-- architecture/53(결제 알림 자동 연동 1단계). capture_device/capture_notification 모두 BaseEntity를
-- 상속하지 않는다(D5) — 원문·스냅샷성 데이터라 수정이력/소프트삭제 의미가 없다. 토큰 폐기는
-- revoked_at, 알림 보관기간 만료(원안 §7, 2단계 이후)는 본문만 비우는 별도 컬럼으로 표현할 예정이다.
-- family_id FK는 원안 SQL 초안엔 없었으나(D0 표에 언급 없음) 이 레포의 다른 모든 family_id 보유
-- 테이블(notification·push_subscription 등)이 family(id) FK를 걸므로 같은 관례를 따른다(임의 결정).
CREATE TABLE capture_device (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  family_id     BIGINT      NOT NULL,
  person_id     BIGINT      NOT NULL,
  name          VARCHAR(50) NOT NULL,
  platform      VARCHAR(10) NOT NULL,          -- IOS, ANDROID
  token_hash    CHAR(64)    NOT NULL,
  last_seen_at  DATETIME(6) NULL,
  revoked_at    DATETIME(6) NULL,
  created_at    DATETIME(6) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_capture_device_token (token_hash),
  KEY idx_capture_device_owner (family_id, person_id),
  CONSTRAINT fk_capture_device_family FOREIGN KEY (family_id) REFERENCES family (id),
  CONSTRAINT fk_capture_device_person FOREIGN KEY (person_id) REFERENCES person (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE capture_notification (
  id               BIGINT       NOT NULL AUTO_INCREMENT,
  family_id        BIGINT       NOT NULL,
  device_id        BIGINT       NOT NULL,
  app_code         VARCHAR(30)  NOT NULL,
  app_code_raw     VARCHAR(50)  NULL,
  title            VARCHAR(500) NULL,
  subtitle         VARCHAR(500) NULL,
  body             TEXT         NULL,
  content_hash     CHAR(64)     NOT NULL,      -- 정규화(NFC)한 제목+부제+본문의 SHA-256
  received_at      DATETIME(6)  NOT NULL,       -- 서버 수신 시각(UTC)
  status           VARCHAR(20)  NOT NULL,       -- 1단계: RECEIVED, DUPLICATE 만 사용
  status_reason    VARCHAR(200) NULL,
  parser_version   VARCHAR(30)  NULL,           -- 2단계부터 사용, 1단계는 항상 NULL
  attempt_count    INT          NOT NULL DEFAULT 0,  -- 2단계부터 사용
  transaction_id   BIGINT       NULL,           -- 2단계부터 사용(원안의 ledger_entry_id — 실제 테이블명 transaction에 맞춤)
  processed_at     DATETIME(6)  NULL,           -- 2단계부터 사용
  created_at       DATETIME(6)  NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT fk_capture_notification_family FOREIGN KEY (family_id) REFERENCES family (id),
  CONSTRAINT fk_capture_notification_device FOREIGN KEY (device_id) REFERENCES capture_device (id),
  CONSTRAINT fk_capture_notification_transaction FOREIGN KEY (transaction_id) REFERENCES transaction (id),
  INDEX ix_capture_notification_status (status, id),
  INDEX ix_capture_notification_dedup (device_id, app_code, content_hash, received_at),
  INDEX ix_capture_notification_family (family_id, received_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
