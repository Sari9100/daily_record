-- architecture/39 §2 (S8, 코멘트). BaseEntity 6컬럼은 기존 컨벤션(V7 account_grant·V11 collection_member)
-- 그대로. comment 자체에는 alive_uk 유니크가 없다(멘션에만 필요). target_type+target_id 는 다형 참조라
-- FK를 걸 수 없다 — 서비스에서 alive·같은 family 검증(CommentAccessPolicy).
CREATE TABLE comment (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    family_id    BIGINT        NOT NULL,
    target_type  VARCHAR(20)   NOT NULL,          -- EVENT / TRANSACTION / SCHEDULE / DIARY (enum은 엔티티가 검증)
    target_id    BIGINT        NOT NULL,
    body         VARCHAR(1000) NOT NULL,
    edited_at    DATETIME(6)   NULL,
    created_at   DATETIME(6)   NOT NULL,
    created_by   BIGINT        NULL,
    updated_at   DATETIME(6)   NOT NULL,
    updated_by   BIGINT        NULL,
    deleted_at   DATETIME(6)   NULL,
    deleted_by   BIGINT        NULL,
    PRIMARY KEY (id),
    KEY idx_comment_target (family_id, target_type, target_id, created_at),
    KEY idx_comment_author (family_id, created_by),
    CONSTRAINT fk_comment_family FOREIGN KEY (family_id) REFERENCES family (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 멘션을 수정으로 뺄 때는 물리 삭제하지 않고 soft-delete(BaseEntity 미상속, V12 notification과 같은 축 —
-- 서비스가 deleted_at을 직접 채운다). alive_uk 패턴은 프로젝트 규칙 그대로.
CREATE TABLE comment_mention (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    comment_id  BIGINT      NOT NULL,
    person_id   BIGINT      NOT NULL,
    created_at  DATETIME(6) NOT NULL,
    deleted_at  DATETIME(6) NULL,
    alive_uk BIGINT AS (IF(deleted_at IS NULL, 0, TIMESTAMPDIFF(MICROSECOND,'1970-01-01',deleted_at))) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uq_mention (comment_id, person_id, alive_uk),
    CONSTRAINT fk_mention_comment FOREIGN KEY (comment_id) REFERENCES comment (id),
    CONSTRAINT fk_mention_person  FOREIGN KEY (person_id)  REFERENCES person (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE person_setting ADD COLUMN notify_comments TINYINT(1) NOT NULL DEFAULT 1;
