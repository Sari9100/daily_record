-- architecture/47(N-4c). 텔레그램 은퇴 — V1__init.sql의 telegram_person_map(텔레그램 user id ↔
-- person 매핑)을 참조하는 코드가 C-4에서 전부 제거됐고(Java 엔티티·매퍼·테스트 0건), 다른 테이블이
-- FK로 참조하지도 않는다(V1~V15 grep 0건). 남은 매핑 행도 은퇴 결정에 포함된 것으로 보고 함께 지운다.
DROP TABLE IF EXISTS telegram_person_map;
