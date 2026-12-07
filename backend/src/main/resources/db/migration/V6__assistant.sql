-- architecture/23 §4.1 — 앱 ↔ Hermes 직접 연결 채팅(C-2).
-- V1~V5 컨벤션을 따른다: family_id, 감사 컬럼(created_at/updated_at), utf8mb4.
-- 삭제 API가 없으므로 이번엔 soft delete(deleted_at/deleted_by)를 쓰지 않는다 — 두 테이블 모두 물리 보존만.
-- 사생활(architecture/23 §4.1): 메시지는 본인만 조회 — 모든 조회에 person_id = 로그인 사람 조건을 건다
-- (서비스 계층에서 강제. family_id 만으로는 부모가 배우자 대화를 볼 수 있어 불충분).

CREATE TABLE assistant_conversation (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    family_id           BIGINT       NOT NULL,
    person_id           BIGINT       NOT NULL,       -- 대화 주인
    hermes_session_id   VARCHAR(128) NULL,           -- Hermes 응답 헤더 X-Hermes-Session-Id (이어 말하기)
    closed_at           DATETIME(6)  NULL,           -- NULL=현재 대화. "새 대화" 시 채워짐
    created_at          DATETIME(6)  NOT NULL,
    updated_at          DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    KEY idx_assist_conv_family_person_closed (family_id, person_id, closed_at),
    CONSTRAINT fk_assist_conv_family FOREIGN KEY (family_id) REFERENCES family (id),
    CONSTRAINT fk_assist_conv_person FOREIGN KEY (person_id) REFERENCES person (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE assistant_message (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    family_id           BIGINT       NOT NULL,
    conversation_id     BIGINT       NOT NULL,
    person_id           BIGINT       NOT NULL,       -- 대화 주인(작성자와 같음) — 조회 권한 조건
    role                VARCHAR(16)  NOT NULL,        -- USER / ASSISTANT
    content             MEDIUMTEXT   NOT NULL,
    status              VARCHAR(16)  NOT NULL,        -- DONE / ERROR / INTERRUPTED
    created_at          DATETIME(6)  NOT NULL,
    updated_at          DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    KEY idx_assist_msg_conv (conversation_id, id),
    KEY idx_assist_msg_family_person (family_id, person_id),
    CONSTRAINT fk_assist_msg_family FOREIGN KEY (family_id) REFERENCES family (id),
    CONSTRAINT fk_assist_msg_conversation FOREIGN KEY (conversation_id) REFERENCES assistant_conversation (id),
    CONSTRAINT fk_assist_msg_person FOREIGN KEY (person_id) REFERENCES person (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
