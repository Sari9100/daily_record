# 결제 알림 자동 연동 — 설계서 ↔ 실제 코드 이름 대응표

원안("Family OS 결제 알림 자동 연동 설계서")은 daily_record 코드를 보지 않은 상태로 작성됐다.
`architecture/53_execution_spec_notification_capture_stage1.md`(§0-1, §2)가 실제 코드와 대조해
정리한 이름 대응표를 그대로 옮긴다 — 원안을 읽을 때 이 표로 치환해서 읽는다.

| 설계서 이름 | 실제 이름 |
|---|---|
| family, member | `family_id`(FamilyScopedEntity 상속 패턴), `Person` 엔티티 |
| ledger_entry | `Transaction` 엔티티 / `transaction` 테이블 |
| account | `Account` 엔티티(그대로) — 단, 1단계는 `account`/`transaction` 테이블을 전혀 건드리지 않는다(2단계 이후 몫) |

1단계(이 문서가 만들어진 단계)에서 바뀐 것: 폰 알림 원문 수신·저장 + 기기 토큰 관리까지만 구현했다.
파싱·가계부 등록·잔고 갱신은 2단계 이후이며, 실제 알림 샘플이 모인 뒤 별도 스펙으로 진행한다.
