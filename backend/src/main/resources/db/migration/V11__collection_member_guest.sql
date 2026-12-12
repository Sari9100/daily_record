-- R-b (architecture/30) — 이벤트 가족 참여자·게스트(D3, 2026-12-11 사용자 결정).
-- BaseEntity 6컬럼 + alive_uk 유니크 — 기존 컨벤션(V1·V7) 그대로.
CREATE TABLE collection_member (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    family_id     BIGINT       NOT NULL,
    collection_id BIGINT       NOT NULL,
    person_id     BIGINT       NOT NULL,
    created_at    DATETIME(6)  NOT NULL,
    created_by    BIGINT       NULL,
    updated_at    DATETIME(6)  NOT NULL,
    updated_by    BIGINT       NULL,
    deleted_at    DATETIME(6)  NULL,
    deleted_by    BIGINT       NULL,
    alive_uk BIGINT AS (IF(deleted_at IS NULL, 0, TIMESTAMPDIFF(MICROSECOND, '1970-01-01', deleted_at))) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uk_collection_member (collection_id, person_id, alive_uk),
    KEY idx_collection_member_person (family_id, person_id),
    CONSTRAINT fk_cm_family     FOREIGN KEY (family_id)     REFERENCES family (id),
    CONSTRAINT fk_cm_collection FOREIGN KEY (collection_id) REFERENCES collection (id),
    CONSTRAINT fk_cm_person     FOREIGN KEY (person_id)     REFERENCES person (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE collection_guest (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    family_id     BIGINT       NOT NULL,
    collection_id BIGINT       NOT NULL,
    name          VARCHAR(30)  NOT NULL,
    created_at    DATETIME(6)  NOT NULL,
    created_by    BIGINT       NULL,
    updated_at    DATETIME(6)  NOT NULL,
    updated_by    BIGINT       NULL,
    deleted_at    DATETIME(6)  NULL,
    deleted_by    BIGINT       NULL,
    alive_uk BIGINT AS (IF(deleted_at IS NULL, 0, TIMESTAMPDIFF(MICROSECOND, '1970-01-01', deleted_at))) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uk_collection_guest (collection_id, name, alive_uk),
    CONSTRAINT fk_cg_family     FOREIGN KEY (family_id)     REFERENCES family (id),
    CONSTRAINT fk_cg_collection FOREIGN KEY (collection_id) REFERENCES collection (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
