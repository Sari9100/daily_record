-- architecture/25 §2.3 (= architecture/15 §3.3 INSERT 그대로, 번호만 V9).
-- L1(레거시: 부모가 다른 부모 소유의 PARENTS/FAMILY 개인 계좌를 열람·사용하던 규칙) 대상 계좌마다
-- 그 계좌 소유자가 아닌 부모 각각에게 grant를 만든다. can_view_all=0 — 배우자는 지금처럼 "거래 자체의
-- 공개 범위"로만 본다(R1·R5 그대로 유지, 범위 확장 없음). 대상이 0건이어도 오류 없이 지나간다.
-- 이 마이그레이션은 1회만 실행된다(Flyway) — 이후 계좌 visibility를 수동으로 바꿔도 grant에는 영향 없다.
INSERT INTO account_grant (family_id, account_id, grantee_person_id, can_spend, can_view_all,
                           monthly_limit, created_at, created_by, updated_at, updated_by)
SELECT a.family_id, a.id, m.person_id, 1, 0, NULL, NOW(6), NULL, NOW(6), NULL
  FROM account a
  JOIN family_membership m ON m.family_id = a.family_id AND m.deleted_at IS NULL AND m.role = 'PARENT'
 WHERE a.deleted_at IS NULL AND a.owner_type = 'PERSON' AND a.visibility IN ('PARENTS','FAMILY')
   AND m.person_id <> a.owner_person_id
   AND EXISTS (SELECT 1 FROM family_membership o
                WHERE o.family_id = a.family_id AND o.person_id = a.owner_person_id
                  AND o.deleted_at IS NULL AND o.role = 'PARENT');
