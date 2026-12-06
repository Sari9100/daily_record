-- 가계부 재설계 S2 (architecture/17) — 거래 열람 통합.
-- 자녀의 부모 자동 열람(R3) 설정. 기본 공개(11번 §3.3). 부모 행에서는 의미 없음.
ALTER TABLE person_setting
    ADD COLUMN share_ledger_with_parents TINYINT(1) NOT NULL DEFAULT 1,
    ADD COLUMN member_color VARCHAR(20) NULL;   -- MemberColor enum 키. NULL = 기본 배정(MemberColorResolver)

-- 카테고리 아이콘(@expo/vector-icons Ionicons 이름). NULL = 유형별 기본 아이콘(클라이언트).
ALTER TABLE category
    ADD COLUMN icon VARCHAR(50) NULL;
