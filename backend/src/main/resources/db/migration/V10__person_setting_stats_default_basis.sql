-- 가계부 재설계 S4 (architecture/27) — 통계 기본 기준. NULL = 역할 기본값(부모 ACCOUNT_OWNER, 자녀 ACTOR).
ALTER TABLE person_setting
    ADD COLUMN stats_default_basis VARCHAR(20) NULL;
