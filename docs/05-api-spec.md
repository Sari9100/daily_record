# 가족 생활기록 시스템 — REST API 명세 (v1)

> 기준: 기능명세 v4, DB설계 v3, JPA Entity v1
> 스타일: REST / 인증: JWT(Access+Refresh) / family는 로그인 시 자동 결정(토큰에 포함)
> 범위: MVP 코어(인증·가계부·일정·일상기록·타임라인) 중심, 외부연동은 골격만

---

## 0. 공통 규약

### Base
- Base URL: `https://api.saristock.com` (예시, Cloudflare 경유)
- 버전: 경로 프리픽스 `/api/v1`
- 포맷: `application/json`, UTF-8
- 시각: 요청/응답 모두 **ISO-8601 UTC** (예: `2026-06-19T08:30:00Z`). 표시 변환은 클라이언트
- ID: 숫자(Long)

### 인증 헤더
```
Authorization: Bearer {accessToken}
```
- 모든 보호 엔드포인트 필수 (인증/회원 관련 일부 제외)
- **family_id는 토큰 클레임에서 추출** — 요청 본문/헤더로 받지 않음 (위변조 방지)

### 공통 응답 래퍼
```json
{ "success": true, "data": { ... }, "error": null }
{ "success": false, "data": null,
  "error": { "code": "FORBIDDEN_VISIBILITY", "message": "...", "detail": null } }
```

### 페이지네이션 (목록 공통)
- 쿼리: `?page=0&size=20&sort=occurredAt,desc`
- 응답 data: `{ "content": [...], "page": 0, "size": 20, "totalElements": 0, "totalPages": 0 }`

### 표준 에러 코드 (HTTP)
| HTTP | code | 의미 |
|------|------|------|
| 400 | VALIDATION_ERROR | 입력 검증 실패 |
| 401 | UNAUTHENTICATED | 토큰 없음/만료 |
| 403 | FORBIDDEN_VISIBILITY | visibility/소속 권한 없음 |
| 404 | NOT_FOUND | 리소스 없음(또는 타 가족 자원) |
| 409 | CONFLICT | 유니크 충돌 등 |
| 422 | BUSINESS_RULE | 비즈니스 규칙 위반(예: 이체 계좌 누락) |

> 타 가족 자원 접근은 정보 노출 방지 위해 403이 아닌 **404**로 응답(존재 자체를 숨김).

### 세부 사유 코드 (`error.details.reason`, 2026-12 가계부 재설계 S1 추가)
- `BUSINESS_RULE`(422) 중 클라이언트가 분기해야 하는 것은 세부 사유를 `error.details.reason`에 담는다(그 외 422는 `details` 자체가 생략됨 — 필드 없음, `null` 아님).
```json
{ "success": false, "data": null,
  "error": { "code": "BUSINESS_RULE", "message": "이 계좌는 지출에 사용할 수 없어요.",
             "details": { "reason": "ACCOUNT_NOT_USABLE" } } }
```
- 가계부 사유 코드(`ledger/access/LedgerRejectReason`): `ACCOUNT_NOT_USABLE`(계좌 사용 권한 없음, §2-3) ·
  `ACCOUNT_OWNER_NOT_ALLOWED`(계좌 생성 소유자 규칙 위반, §2-1) · `ACCOUNT_OWNER_IMMUTABLE`(수정 시 소유자 변경 시도, §2-1) ·
  `VISIBILITY_NOT_ALLOWED`(자녀의 FAMILY 공개 제한 위반, §2-3).
- 구성원 설정 사유 코드(`person/service/PersonRejectReason`, 2026-12 가계부 재설계 S2 추가): `MEMBER_COLOR_TAKEN`
  (구성원 색이 다른 구성원의 현재 실제 색과 겹침, §4).
- 가계부 이력·복원 사유 코드(S6, architecture/36 추가): `OWNER_EDIT_RESTRICTED`(소유자(작성자 아님)가 유형·계좌·
  visibility·visibleToGrantees·subjectPersonId 중 하나라도 바꾸려 함, §2-3) · `RESTORE_EXPIRED`(삭제 후 30일 경과) ·
  `RESTORE_REFERENCE_GONE`(계좌·카테고리·대상인물·이벤트 중 참조가 더 이상 alive 상태가 아님, 태그는 제외).
- 코멘트 사유 코드(`comment/access/CommentRejectReason`, S8·architecture/39 추가, §6-2): `COMMENT_RATE_LIMITED`
  (같은 작성자가 같은 대상에 60초 안에 10건 초과) · `MENTION_NOT_ALLOWED`(멘션하려는 사람이 그 대상을 볼 수 없음 —
  본인을 멘션해도 이 사유).

---

## 1. 인증 / 인가

### 1-1. 인증 흐름 개요
- 로그인 → AccessToken(단기, 15~30분) + RefreshToken(장기, 14일) 발급
- AccessToken 클레임: `sub`(personId), `accountId`, `familyId`, `role`(PARENT/CHILD), `exp`
- **familyId 자동 결정**: 로그인 시 사용자의 FamilyMembership에서 결정.
  멤버십이 1개면 자동, 여러 개(미래 B)면 기본 가족 또는 가족 선택 단계
- RefreshToken은 서버 저장(회전식, 재사용 감지 시 폐기) — 보안

### 1-2. 엔드포인트

#### POST /api/v1/auth/login
요청
```json
{ "loginId": "sari", "password": "••••••" }
```
응답
```json
{ "success": true, "data": {
  "accessToken": "eyJ...", "refreshToken": "eyJ...",
  "tokenType": "Bearer", "expiresIn": 1800,
  "person": { "id": 1, "name": "사리", "familyId": 1, "role": "PARENT" }
}}
```

#### POST /api/v1/auth/refresh
요청 `{ "refreshToken": "eyJ..." }` → 새 Access(+회전된 Refresh)

#### POST /api/v1/auth/logout
- RefreshToken 무효화. AccessToken 헤더 필요

#### GET /api/v1/auth/me
- 현재 토큰 기준 본인 정보(person, family, role)

#### PUT /api/v1/auth/password (2026-07 리뉴얼 추가)
- 요청: `{ "currentPassword": "...", "newPassword": "..." }` (newPassword 8자 이상)
- 현재 비밀번호 불일치 시 422(`BUSINESS_RULE`, "현재 비밀번호가 일치하지 않습니다.")
- 성공 시 이 계정의 **모든 refresh token 폐기**(현재 기기 포함) — 새 비밀번호로 다시 로그인해야 함. 더보기 메뉴에서 진입.

> 회원가입/계정 생성은 가족 관리(부모가 자녀 계정 생성)와 얽혀 별도 — 4장 참조.

### 1-3. 권한 판정 규칙 (visibility) — 모든 도메인 공통

조회 시 "이 자원을 현재 사용자가 볼 수 있는가" 판정:

| visibility | 볼 수 있는 사람 |
|------------|----------------|
| PRIVATE | author(created_by) 본인만 |
| SHARED_PERSONAL | author + subject로 지정된 사람 (일정·일상기록) |
| PARENTS | 같은 family의 role=PARENT 전원 |
| FAMILY | 같은 family 전원 |

- 모든 조회는 `familyId(토큰)` 범위 + 위 visibility 필터를 **서버에서** 적용
- 수정/삭제는 기본적으로 author만(또는 PARENT 관리 권한) — 도메인별 명시
- SHARED_PERSONAL 표시수준(상세/요약)은 PersonSetting 따라 응답 가공

---

## 2. 가계부 (Transaction / Account / Category)

### 2-1. Account

#### GET /api/v1/accounts
- 본인이 볼 수 있는 계좌 목록(개인 소유 + 공용 + 부모→자녀 소유 + 공유(grant) 받은 계좌)
- 응답 item(2026-12 가계부 재설계 S1 — `relation`/`canManage`/`usable` 추가, 계좌 권한 판정은 `LedgerAccessPolicy` 한 곳;
  2026-12 S3 — `grants`/`myGrant` 추가, 과거 암묵적 `LEGACY_SHARED`는 폐지하고 명시적 `AccountGrant`로 대체):
```json
{ "id": 5, "name": "신한카드", "assetType": "BANK",
  "ownerType": "PERSON", "ownerPersonId": 10, "visibility": "PRIVATE",
  "relation": "OWNER",
  "canManage": true,
  "usable": {
    "expense": { "ok": true, "reason": null },
    "income": { "ok": true, "reason": null },
    "transferSource": { "ok": true, "reason": null },
    "transferTarget": { "ok": true, "reason": null }
  },
  "grants": [ { "personId": 11, "canSpend": true, "canViewAll": false, "monthlyLimit": null } ],
  "myGrant": null
}
```
  - `relation`: 뷰어 기준 관계 — `OWNER`(본인 소유) | `FAMILY`(공용) | `CREATOR`(본인이 만든 자녀 계좌 등 과거 데이터) |
    `CHILD_VIEW`(부모가 보는 자녀 소유 계좌) | `GRANTEE`(다른 사람 소유 계좌를 `AccountGrant`로 공유받음 — 2026-12 S3,
    과거 `LEGACY_SHARED` 대체)
  - `canManage`: 이 계좌를 수정·삭제할 수 있는지(소유자/생성자/공용 계좌는 부모 누구나)
  - `usable.{expense,income,transferSource,transferTarget}`: 거래 입력 폼에서 이 계좌를 각 역할로 쓸 수 있는지(`ok`)와
    불가 시 화면에 보여줄 한국어 사유(`reason`, 가능하면 `null`)
  - `grants`(2026-12 S3 추가, 소유자 본인 조회 시에만 채움, 그 외 `null`): 이 계좌에 내가 내준 공유 목록 —
    `{personId, canSpend, canViewAll, monthlyLimit}[]`
  - `myGrant`(2026-12 S3 추가, `relation==GRANTEE`일 때만 채움, 그 외 `null`): 내가 받은 권한 — `{canSpend, canViewAll}`

#### POST /api/v1/accounts
```json
{ "name": "신한카드", "assetType": "BANK",
  "ownerType": "PERSON", "ownerPersonId": 1, "visibility": "PRIVATE" }
```
- ownerType=FAMILY면 ownerPersonId 생략(null)
- 422 `ACCOUNT_OWNER_NOT_ALLOWED`(2026-12 S1 추가): PERSON 계좌는 `ownerPersonId==본인` 또는(본인이 부모이면) 자녀만 지정 가능,
  FAMILY(공용) 계좌는 부모만 생성 가능

#### PUT /api/v1/accounts/{id}  ·  DELETE /api/v1/accounts/{id} (soft)
- 계좌 soft-delete 시 과거 거래의 source/target_account_id는 **유지**(FK 보존)
- 통계·타임라인은 삭제된 계좌의 과거 거래도 정상 집계, 계좌명은 "(삭제됨)" 표기
- 삭제된 계좌는 신규 거래 입력 선택지에서만 제외
- (2026-12 S1 추가) `ownerType`/`ownerPersonId`는 **수정 불가** — 요청값이 기존 값과 다르면 422 `ACCOUNT_OWNER_IMMUTABLE`
  (소유자를 바꿔야 하면 새 계좌를 만들어 이체)
- (S1 추가) 수정·삭제 관리 권한이 없으면(소유자도 생성자도 아니고, 공용 계좌인데 부모도 아님) **404**(존재 자체를 숨김)

#### PUT /api/v1/accounts/{accountId}/grants/{personId}  ·  DELETE (2026-12 S3 추가)
계좌 공유(grant) 생성·수정·해제. **계좌 소유자(부모)만** 호출할 수 있다.
```json
{ "canSpend": true, "canViewAll": false, "monthlyLimit": null }
```
- 응답: 갱신된 `AccountResponse`(해당 계좌의 `grants` 포함)
- 소유자가 아니면(FAMILY 계좌, 자녀 소유 계좌, 남의 계좌 등) **404**(존재 자체를 숨김)
- 422 `GRANT_OWNER_NOT_PARENT`: 계좌가 FAMILY 소유 유형이거나, PERSON 계좌인데 그 소유자가 부모가 아님
  (자녀는 자기 계좌를 남에게 공유할 수 없다)
- 422 `GRANT_INVALID_TARGET`: 대상(`personId`)이 본인이거나 같은 가족 구성원이 아님
- `canSpend`/`canViewAll` 둘 다 `false`로 PUT하면 기존 grant를 soft-delete(해제)한다 — `DELETE`와 동일 효과
- G2(비대칭 허용, 06-auth-design §4-5): grant가 전혀 없어도 **부모는 다른 부모 소유 계좌로 입금(INCOME target /
  TRANSFER target)은 가능** — grant는 "지출·열람"만 통제하고 입금은 통제하지 않는다

### 2-2. Category

#### GET /api/v1/categories?type=EXPENSE
- 가족 카테고리(기본 시딩 + 커스텀). `isSystem` 포함
- item에 `icon`(2026-12 가계부 재설계 S2 추가, nullable): `@expo/vector-icons` Ionicons 이름(`-outline`, 예: `fast-food-outline`).
  `null`이면 클라가 유형별 기본 아이콘을 쓴다. Hermes `ledger-lookup` 응답(`CategoryResponse` 재사용)에도 자동 포함.
#### POST /api/v1/categories  ·  PUT  ·  DELETE
- isSystem=true는 삭제 불가(422)
- `icon`(nullable): 패턴 `^[a-z0-9-]+$` 위반 시 400

### 2-3. Transaction

#### GET /api/v1/transactions
쿼리: `?from=2026-06-01T00:00:00Z&to=2026-06-30T23:59:59Z&type=EXPENSE&categoryId=3&scope=ALL&collectionId=7&view=ALL&memberId=&page=0&size=20`
- `scope`: ALL | PRIVATE | PARENTS (보기 필터, 권한 범위 내)
- `collectionId`(2026-07 리뉴얼 추가): 지정 시 해당 묶음에 연결된 거래만(날짜 범위와 무관하게 전체 기간) 반환 — 묶음 요약 화면에서 사용
- `view`/`memberId`(2026-12 가계부 재설계 S2 추가): `ALL`(기본) | `WRITTEN_BY_ME`(내가 작성) | `MY_ACCOUNTS`(내 개인계좌가 출금·입금된 거래) | `MEMBER`(특정 구성원이 작성한 거래, `memberId` 필수).
  `MEMBER`는 **부모만** 쓸 수 있고 `memberId`는 같은 가족 구성원이어야 함 — 위반 시 422(일반 `BUSINESS_RULE`, 본인 포함 모든 뷰는 §4-5 열람 권한 범위 안에서만 결과를 반환).
- 목록 조회는 MyBatis(`TransactionQueryMapper`, 조각 `LedgerAccessFragments.txVisible`)로 처리(2026-12 S2 — 이전 JPQL `TransactionRepository.search`는 제거됨).
- 응답: 페이지네이션. item의 계좌는 **그 계좌를 볼 수 있는 사람에게만**(`LedgerAccessPolicy.canSee`) 노출, 그 외는 `null`.
  (2026-12 S3 추가) 계좌에 `canViewAll` grant를 받은 사람이 **다른 사람이 쓴 PRIVATE 거래**를 볼 때, 작성자가
  `visibleToGrantees=true`로 명시하지 않았으면 **마스킹 행**(`masked: true`, `id`/`occurredAt`만 채워지고 나머지는
  전부 `null`)으로 내려간다. 마스킹 행은 날짜 범위 외의 추가 필터(`type`/`categoryId`/`collectionId`/`scope`/`q`/`view`)가
  하나라도 걸리면 결과에서 **완전히 제외**된다(필터 매칭 자체가 정보 노출이 되는 것을 막기 위함) — 통계·타임라인·묶음요약에는
  마스킹 행이 전혀 나오지 않는다.
```json
{ "id": 10, "transactionType": "EXPENSE", "amount": 50000, "currency": "KRW",
  "category": { "id": 3, "name": "식비", "icon": "fast-food-outline" },
  "sourceAccount": { "id": 5, "name": "신한카드" },   // 볼 수 없는 계좌면 null
  "targetAccount": null,
  "subjectPersonId": 1, "visibility": "PARENTS",
  "settlementStatus": "PENDING", "occurredAt": "2026-06-19T08:30:00Z",
  "memo": "마트", "collectionId": null, "tags": ["#장보기"],
  "createdBy": 1, "canEdit": true, "editRole": "AUTHOR", "modifiedBy": null,
  "masked": false, "visibleToGrantees": false, "commentCount": 2 }
```
마스킹 행의 예(날짜 외 전부 `null`/기본값):
```json
{ "id": 11, "transactionType": null, "amount": null, "currency": null,
  "category": null, "sourceAccount": null, "targetAccount": null,
  "subjectPersonId": null, "visibility": null, "settlementStatus": null,
  "occurredAt": "2026-06-20T01:00:00Z", "memo": null, "collectionId": null, "tags": null,
  "createdBy": null, "canEdit": false, "editRole": null, "modifiedBy": null,
  "masked": true, "visibleToGrantees": false, "commentCount": null }
```
- `createdBy`(작성자 person id)·`canEdit`(2026-12 S2 추가): `canEdit`은 **작성자 본인에게만 true**(마스킹 행은 항상
  `canEdit:false`). `category.icon`은 `CategoryResponse`와 동일(nullable, 없으면 클라가 유형별 기본 아이콘 사용).
- `editRole`·`modifiedBy`(S6, architecture/36 추가): `editRole`은 `"AUTHOR"`(작성자 본인) | `"OWNER"`(계좌
  소유자 — §2-3 PUT/DELETE 참고) | `null`(수정·삭제 불가, 마스킹 행도 항상 `null`). `canEdit`은 `editRole != null`과
  동치로 유지(필드 삭제 없이 의미만 확장). `modifiedBy`는 작성자가 아닌 사람이 마지막으로 수정한 경우 그 person id,
  아니면 `null`(마스킹 행은 항상 `null`) — 목록에 "{이름}가 수정" 배지로 표시.
- `commentCount`(S8, architecture/39 추가, §6-2): 보는 사람 기준 코멘트 수. **마스킹 행은 항상 `null`**
  (민감 집계 금지). 목록·단건 둘 다 채운다. 단일 GROUP BY로 집계(N+1 금지).

#### GET /api/v1/transactions/{id}  (2026-12 가계부 재설계 S2 추가)
- 단건 조회. 응답은 목록 item과 동일한 `TransactionResponse`(마스킹 포함).
- 열람 권한 밖이면 **404**(존재 자체를 숨김) — 목록과 같은 `LedgerAccessFragments.txVisible` 조각으로 판정(`findVisibleRow`).

#### POST /api/v1/transactions
```json
{ "transactionType": "EXPENSE", "amount": 50000, "currency": "KRW",
  "sourceAccountId": 5, "targetAccountId": null,
  "categoryId": 3, "subjectPersonId": 1,
  "visibility": "PARENTS", "occurredAt": "2026-06-19T08:30:00Z",
  "memo": "마트", "collectionId": null, "tagIds": [7],
  "source": "MANUAL", "visibleToGrantees": false }
```
검증(422):
- EXPENSE: sourceAccountId 필수, targetAccountId 금지
- INCOME: targetAccountId 필수, sourceAccountId 금지
- TRANSFER: source·target 모두 필수, 서로 달라야 함
- settlementStatus는 서버가 규칙으로 결정(공동→PENDING, 개인→NONE). 클라 전송 무시
- (2026-12 가계부 재설계 S1 추가) `ACCOUNT_NOT_USABLE`: source/targetAccountId가 이 거래 유형(지출/수입/이체의
  출금·입금)으로 사용할 수 없는 계좌 — 열람조차 안 되는 계좌를 지정해도 **같은 사유로 응답**(존재 노출 방지).
  계좌 권한 규칙은 06-auth-design §4-5, 사유 코드는 §0 참조
- (S1 추가) `VISIBILITY_NOT_ALLOWED`: visibility=FAMILY인데 작성자가 자녀이고 관련 계좌가 가족 공용 계좌가 아님
- (2026-12 S3 추가) `visibleToGrantees`(선택, 기본 `false`): 이 PRIVATE 거래를 계좌의 `canViewAll` grant 보유자에게도
  전체 공개할지. **작성자가 부모이고, 유형이 EXPENSE/TRANSFER이고, 출금 계좌가 본인 소유일 때만** `true`로 보낼 수
  있다 — 조건을 벗어나면 422 `VISIBILITY_NOT_ALLOWED`("공유받은 사람에게 보이기는 본인 소유 계좌에서 쓴 지출·이체에만
  쓸 수 있어요")

#### POST /api/v1/transactions/link-collection (2026-07 리뉴얼 추가)
가계부 다중선택 → 묶음 일괄연결. 다른 필드는 건드리지 않음(서버가 로드한 엔티티에 collectionId만 변경).
```json
{ "transactionIds": [10, 11, 12], "collectionId": 3 }
```
- `collectionId`는 null 허용(연결 해제 용도로도 재사용). 각 거래는 작성자 본인만(VisibilityGuard, 위반 시 해당 id에서 404).
- 응답: `{ "success": true, "data": 3 }` (실제 갱신된 건수)

#### PUT /api/v1/transactions/{id}  ·  DELETE (soft)
- (S6, architecture/36 추가) 수정·삭제 권한은 "**수정자 역할**"(`LedgerAccessPolicy.editRole`)로 판정 — author
  (`createdBy`=본인) **또는** 관련 계좌 소유자(개인계좌=본인 소유, 가족계좌=부모)면 가능. 생성자 조건은 없음(다른
  권한 판정과 다른 점). 권한 밖이면 **404**(열람 자체도 안 되는 것처럼 숨김).
- (2026-12 S1 추가) 계좌 사용 권한(`ACCOUNT_NOT_USABLE`) 재검증은 **계좌가 바뀐 쪽만**(과거 거래 유지 원칙) —
  sourceAccountId/targetAccountId가 기존 값과 같으면 재검증하지 않는다
- (2026-12 S2 추가, problems/13 O1) 단, **거래 유형(transactionType)이 바뀌면 계좌 ID가 그대로여도 재검증한다**
  (계좌 변경 OR 유형 변경 → 재검증). 예: 부모→자녀 계좌 TRANSFER를 같은 계좌의 INCOME으로 바꾸는 시도를 막기 위함
- (S6 추가) **소유자(작성자 아님)가 수정하는 경우**: `transactionType`·`sourceAccountId`·`targetAccountId`·
  `visibility`·`visibleToGrantees`·`subjectPersonId` 중 하나라도 기존 값과 다르면 422 `OWNER_EDIT_RESTRICTED` —
  금액·카테고리·메모·날짜·태그·이벤트연결만 바꿀 수 있다. 이 경우 위 계좌 사용 권한 재검증과 S7 한도 경고 평가는
  건너뛴다(잠긴 필드라 바뀔 수 없으므로 `warnings: []`).
- (S6 추가) 모든 수정·삭제는 같은 DB 트랜잭션 안에서 변경 이력을 남긴다(`transaction_history`, §2-4). 소유자가
  작성자 아닌 거래를 수정/삭제하면 작성자에게 알림이 간다(6-1장 `TX_EDITED_BY_OWNER`/`TX_DELETED_BY_OWNER`).

#### GET /api/v1/transactions/statistics
쿼리: `?from=...&to=...&groupBy=category&scope=PARENTS`
- 집계(MyBatis): 카테고리별/월별 합계. **TRANSFER 제외**
```json
{ "totalIncome": 0, "totalExpense": 520000,
  "byCategory": [ { "categoryId": 3, "name": "식비", "amount": 167000 } ],
  "byMonth": [ { "month": "2026-06", "income": 0, "expense": 520000 } ] }
```

## 2-4. 변경 이력·복원 (S6, architecture/36 추가)

거래의 생성·수정·삭제·복원·이벤트연결 변경을 `transaction_history`에 같은 트랜잭션에서 기록한다(DB 설계는
`02-db-design.md` §3-2 참고). 이름(계좌명·카테고리명·태그명 등)은 변경 당시 스냅샷이라 나중에 이름이 바뀌어도
과거 이력은 그대로 보인다.

#### GET /api/v1/transactions/{id}/history
- 단건 거래의 변경 이력(시간순 오름차순). 삭제된 거래도 조회 가능(복원 전 확인용).
- 권한: author 또는 §2-3의 "수정자 역할"(OWNER) 둘 중 하나만 — 아니면 **404**.
```json
{ "success": true, "data": [
  { "action": "CREATE", "changedBy": { "personId": 1, "name": "사리" }, "changedVia": "APP",
    "changedAt": "2026-06-19T08:30:00Z", "changedFields": [], "before": null, "after": { "amount": 50000, "...": "..." } },
  { "action": "UPDATE", "changedBy": { "personId": 2, "name": "민준" }, "changedVia": "APP",
    "changedAt": "2026-06-20T01:00:00Z", "changedFields": ["amount", "memo"],
    "before": { "amount": 50000, "memo": "마트" }, "after": { "amount": 52000, "memo": "마트(정정)" } }
]}
```
- 변경 없는 수정 요청(실제로 아무 필드도 안 바뀜)은 이력에 **기록되지 않는다**.

#### GET /api/v1/transactions/history
쿼리: `?cursor=&limit=30`(기본 30, 최대 50, `historyId` 내림차순/최신순)
- 두 종류를 함께 보여준다: (a) 내가 작성했거나 소유한 거래를 **남이** 수정/삭제/복원한 이력, (b) 아직 삭제된 지
  30일 이내인 거래의 최신 삭제 이력(내가 지운 것 포함). 단, **작성자 본인이 생성 후 60초 안에 스스로 지운 경우**는
  "실행취소"로 보고 제외한다.
```json
{ "success": true, "data": { "content": [
  { "historyId": 101, "transactionId": 10, "action": "DELETE",
    "changedBy": { "personId": 2, "name": "민준" }, "changedAt": "2026-06-21T02:00:00Z",
    "changedFields": [],
    "summary": { "memo": "마트", "categoryName": "식비", "amount": 52000, "occurredAt": "2026-06-19T08:30:00Z" },
    "canRestore": true, "before": { "amount": 50000, "...": "..." }, "after": null }
], "page": 0, "size": 30, "totalElements": 1, "totalPages": 1 } }
```
- `canRestore`는 삭제 후 30일 이내이고 아직 복원되지 않았을 때 true. 복원 화면(`/ledger-history`)에서 이 목록을 쓴다.
- `before`·`after`(UX-7, architecture/37 U7 추가): 단건 이력과 같은 스냅샷 — UPDATE 행만 둘 다 있고(바뀐 필드
  "라벨 전 → 후" 줄을 그리는 데 쓴다), CREATE는 `before=null`, DELETE는 `after=null`. 단건 이력과 똑같이 **계좌
  이름을 지금 보는 사람 기준으로 가린다**(`sourceAccountName`/`targetAccountName`— alive가 아니거나
  `policy.canSee`가 false면 이름만 `null`, id는 유지).

#### POST /api/v1/transactions/{id}/restore
- 삭제된 거래를 되살린다(soft delete 해제). 순서: ① 삭제된 행 조회(없으면 404) ② §2-3과 동일한 역할 판정(계좌는
  **삭제된 것까지 포함**해 조회, 권한 없으면 404) ③ 삭제 후 30일 초과 시 422 `RESTORE_EXPIRED` ④ 계좌·카테고리·
  대상인물·이벤트 참조가 더 이상 alive가 아니면 422 `RESTORE_REFERENCE_GONE`(태그는 검사 안 함) ⑤ 작성자 본인이
  복원할 때만 출금 계좌 사용 권한을 다시 검증(422 `ACCOUNT_NOT_USABLE`, 소유자 복원은 건너뜀) ⑥ 복원 ⑦ 같은
  `delete()` 호출로 함께 제거됐던 태그 연결만 같이 복원(그 이전 수정으로 이미 뺐던 태그는 복원 안 함) ⑧ 이력 기록
  (`RESTORE`) ⑨ 단건 조회와 같은 형태로 응답. 복원은 알림을 보내지 않는다.
- 응답: 복원된 `TransactionResponse`(§2-3 단건 조회와 동일 형태).

---

## 3. 일정 (Schedule)

#### GET /api/v1/schedules
쿼리: `?from=...&to=...&type=EVENT&scope=ALL&q=검색어`
- 권한 범위 내 일정. SHARED_PERSONAL 타인 일정은 PersonSetting=SUMMARY면 title 일부/시간만
- `q`(2026-07 리뉴얼 추가): title/description/location 부분일치(대소문자 무시). from/to 없이 `q`만 보내면 전체기간 검색(일정 화면 검색 UI에서 사용).
- 응답 item: `{ id, title, location, startedAt, endedAt, startDate, endDate, allDay, visibility, scheduleType, isDone, recurrenceRule, subjects:[personId], participants:[personId], collectionId, syncStatus, commentCount }`
  - allDay=true → startDate/endDate 사용(startedAt/endedAt null), allDay=false → 반대
  - `commentCount`(S8, architecture/39 §6-2 추가): **단건 조회**(`GET /schedules/{id}`)만 채운다. 목록은 항상 `null`.

#### POST /api/v1/schedules
```json
{ "title": "부산 출장", "description": null, "location": "부산역",
  "startedAt": "2026-07-01T00:00:00Z", "endedAt": "2026-07-02T09:00:00Z",
  "allDay": false, "visibility": "SHARED_PERSONAL", "scheduleType": "EVENT",
  "recurrenceRule": null, "subjectPersonIds": [1], "participantPersonIds": [1],
  "collectionId": null }
```
> 종일 일정은 `"allDay": true, "startDate": "2026-07-01", "endDate": "2026-07-01"` (startedAt/endedAt 생략).
> 시점 일정은 startedAt/endedAt(UTC) 사용. 둘 중 하나만 채움 — 날짜 밀림 방지
#### PUT /api/v1/schedules/{id}  ·  DELETE (soft)
#### PATCH /api/v1/schedules/{id}/done  (TODO 완료 토글)

> google 동기화 필드(googleEventId/syncStatus)는 서버·동기화 모듈이 관리, 클라 직접 수정 불가

> **API ↔ 엔티티 필드명 규칙**: JSON은 camelCase, boolean은 `isXxx` 형태로 노출.
> 엔티티 `done`(boolean) → API `isDone`, `allDay` → `allDay`. 프론트 타입(07 /domain)은 API 표기 기준.
> 직렬화 규칙을 ObjectMapper에서 일관 적용해 엔티티 필드명과 API 표기 차이를 흡수.

---

## 4. 가족 / 구성원 / 계정 관리

#### GET /api/v1/family
- 현재 가족 정보 + 구성원(Person) 목록 `{ family, members:[{personId, name, role, hasAccount, color}] }`
- `color`(2026-12 가계부 재설계 S2 추가): 그 구성원의 **실제 배정된** 구성원 색(`MemberColor` enum 8개 중 하나,
  `ORANGE|AMBER|VIOLET|TEAL|ROSE|SKY|LIME|BROWN`). 본인이 고르지 않았으면 `MemberColorResolver`가 person id 순으로
  기본 배정(같은 색을 여러 명이 고르면 person id 작은 쪽이 우선, 나머지는 재배정). 항상 값이 있고 `null` 없음.

#### POST /api/v1/family/members  (PARENT만)
- 자녀 등 Person 추가(계정 없이). `{ "name": "첫째", "role": "CHILD", "birthDate": "2027-01-01" }`

#### POST /api/v1/family/members/{personId}/account  (PARENT만)
- 기존 Person에 로그인 계정 부여(자녀 성장 시). `{ "loginId": "...", "password": "..." }`
- 데이터 이관 없음 — UserAccount row만 추가

#### GET /api/v1/me/settings  ·  PUT /api/v1/me/settings
- PersonSetting: `{ "sharedScheduleDetailLevel": "SUMMARY", "ledgerDefaultView": "CALENDAR", "scheduleDefaultView": "CALENDAR", "diaryDefaultView": "CALENDAR", "shareLedgerWithParents": true, "memberColor": null }`
- `ledgerDefaultView`/`scheduleDefaultView`/`diaryDefaultView`: `INLINE | CALENDAR` — 가계부/일정/기록 화면을 열었을 때 기본으로 보여줄 뷰(화면 내에서는 언제든 전환 가능, 여기 값은 "기본값"만). 2026-07 리뉴얼에서 추가(V2), 기본값은 CALENDAR(월간)로 통일(V3).
- `shareLedgerWithParents`(2026-12 가계부 재설계 S2 추가, V5): 자녀의 "부모님께 가계부 공개" 설정(기본 `true`). 설정 행이 없으면 응답은 `true`.
  **부모 행에서는 의미 없음**(효과 없이 저장만 됨). PUT에서 이 필드가 `null`이면 **기존 값을 유지**(기존 클라이언트가 이 필드 없이 PUT해도 깨지지 않도록).
- `memberColor`(V5): 본인이 **직접 고른** 색(없으면 `null`). 실제 화면에 쓸 색은 `GET /family`의 `members[].color`(기본 배정 포함)를 쓴다.
- PUT은 (`memberColor` 제외) 4개 필드 전체를 보낸다(부분 업데이트 아님) — 클라이언트가 현재 GET 응답에 변경분만 덮어써 전송.

#### PUT /api/v1/me/settings/member-color (2026-12 가계부 재설계 S2 추가)
```json
{ "color": "VIOLET" }
```
- `color`는 8개 팔레트 키 중 하나 또는 `null`(기본 배정으로 되돌림).
- 같은 가족의 **다른 구성원이 현재 실제로 쓰는 색**(resolver 결과)과 같으면 422, `details.reason = "MEMBER_COLOR_TAKEN"`.
- 성공 시 갱신된 `PersonSetting`(또는 동등한 응답) 반환.

#### PUT /api/v1/me/settings/notifications (S5, architecture/35 N13 추가; S8, architecture/39 K15로 notifyComments 추가)
```json
{ "notifySharedSpend": true, "notifyMinAmount": 5000, "notifyComments": true }
```
- `notifySharedSpend`/`notifyMinAmount`는 전체 교체(부분 업데이트 아님, 기존과 동일). `notifyMinAmount=null`은
  하한 없음(모든 금액 알림).
- `notifyComments`(S8 추가)는 **nullable** — `null`이면 **기존 값을 유지**한다(S5·S6 때부터 이 필드 없이
  PUT하던 기존 클라이언트가 깨지지 않도록, K15). 코멘트 알림(`COMMENT_ADDED`)만 끈다 — 멘션(`COMMENT_MENTION`)
  알림은 이 설정과 무관하게 항상 온다(끌 수 없음).
- 기존 `PUT /me/settings`와 별도 엔드포인트(두 요청 다 `null`을 "유지"로 쓰면 의미가 겹쳐 분리).
- 성공 시 갱신된 `PersonSetting`(`notifySharedSpend`/`notifyMinAmount`/`notifyComments` 포함) 반환.
  `GET /me/settings` 응답에도 이 세 필드가 항상 포함된다.

---

## 5. 일상기록 (Diary / Photo)

#### GET /api/v1/diaries?from=...&to=...&view=feed&scope=ALL&collectionId=3&q=검색어
- view: feed | calendar | album (응답 형태 동일, 클라가 렌더 구분)
- `collectionId`(2026-07 리뉴얼 추가): 지정 시 해당 묶음에 연결된 기록만(날짜 범위와 무관하게 전체 기간) 반환 — 기록 화면의 "묶음 선택" 진입점에서 사용.
- `q`(2026-07 리뉴얼 추가): title/content/연결된 tag명 부분일치(대소문자 무시). from/to 없이 `q`만 보내면 전체기간 검색(기록 화면 검색 UI에서 사용).
- item: `{ id, title, content, visibility, recordedAt, recordedOn, subjects:[personId], collectionId, tags:[], photos:[{id, storageKey→signedUrl, width, height, takenAt}], commentCount }`
  - recordedOn(날짜)이 타임라인 정렬 기준, recordedAt은 작성 시각
  - `commentCount`(S8, architecture/39 §6-2 추가): **단건 조회**(`GET /diaries/{id}`)만 채운다. 목록은 항상 `null`.

#### POST /api/v1/diaries
```json
{ "title": "주말", "content": "...", "visibility": "FAMILY",
  "recordedOn": "2026-06-15", "recordedAt": "2026-06-15T09:00:00Z",
  "subjectPersonIds": [1,2,3], "collectionId": null, "tagIds": [] }
```
> recordedOn(날짜)이 필수 — 타임라인 날짜축. recordedAt(시각)은 선택(없으면 서버가 작성시각)
#### PUT /api/v1/diaries/{id}  ·  DELETE (soft)

### 5-1. Photo (업로드 2단계 — 직접 업로드 방식)

#### POST /api/v1/photos/presign
- 업로드 의도 등록 → 서버가 storage_key 발급 + 업로드 URL/방식 반환
```json
{ "originalFilename": "IMG_0234.JPG", "mimeType": "image/jpeg", "fileSize": 2400000,
  "photoHash": "ab12...", "diaryId": 10, "takenAt": "2026-06-15T10:00:00Z" }
```
응답: `{ "photoId": 55, "uploadUrl": "...", "storageKey": "family_1/2026/06/uuid.jpg" }`
- photoHash 중복 시 기존 photo 반환(중복 업로드 방지)

#### PUT {uploadUrl}  (실제 바이너리 업로드 — 서버 또는 스토리지 직접)
#### POST /api/v1/photos/{photoId}/complete  (업로드 확정, width/height 등 메타 확정)
#### GET /api/v1/photos/{photoId}  (서명된 조회 URL 반환)
#### DELETE /api/v1/photos/{photoId} (soft)

> 외장 SSD StorageService 추상화 — presign/complete는 로컬 구현. 향후 R2면 동일 인터페이스로 교체

---

## 6. 이벤트 묶음 (Collection)

#### GET /api/v1/collections  ·  POST  ·  PUT  ·  DELETE
- POST/PUT: `{ "name": "2026 여름휴가", "description": null, "startedAt": ..., "endedAt": ..., "tagIds": [5] }`
- 응답에 `tags: string[]` 포함(2026-07 리뉴얼 추가 — `collection_tag`, `tag` 도메인 재사용). 태그로 검색하면 그 묶음에 연결된 일정·가계부·기록까지 요약 화면에서 확인 가능.
- 묶음 생성은 일정(Schedule) 작성 화면을 베이스로 함 — 그 일정의 날짜가 묶음 `startedAt/endedAt`에도 반영됨.
- `commentCount`(S8, architecture/39 §6-2 추가): 이벤트(이 묶음) 자체에 달린 코멘트 수(타임라인 항목이 아니라
  이벤트 자체). **목록·단건 둘 다** 채운다(거래·일정·기록과 달리 목록도 포함). 생성·수정 응답은 0(재계산 불필요).

#### GET /api/v1/collections/{id}/summary
- 묶음 리뷰: `{ collection, totalExpense, transactionCount, photoCount, diaryCount, scheduleCount }`

#### PATCH /api/v1/{transactions|schedules|diaries|photos}/{id}/collection
- 항목을 묶음에 연결/해제: `{ "collectionId": 3 }` (방식 A — collection_id 변경)
- 가계부는 다중선택 일괄연결 전용 엔드포인트(`POST /transactions/link-collection`, §2-3) 사용.

#### GET /api/v1/transactions?collectionId=3 (2026-07 리뉴얼 추가)
- 지정 시 해당 묶음에 연결된 거래만(날짜 범위와 무관) 반환 — 묶음 요약 화면의 "연결된 거래 목록"에서 사용.

---

## 6-1. 알림 (Notification, S5·architecture/35 추가)

모두 **본인 것이면서 `visible_after <= now`이고 `deleted_at IS NULL`인 것**만 대상. 남의 id나 아직 안 보이는
id는 **404**(존재 자체를 숨김). 알림 설정(`notifySharedSpend`/`notifyMinAmount`)은 §4 `PUT /me/settings/notifications` 참고.

#### GET /api/v1/notifications?unread=&cursor=&limit=
- `unread`(선택, boolean): true면 미읽음만.
- `cursor`(선택): 마지막으로 받은 알림의 `id` — 그보다 작은 id부터(id 내림차순, 다음 페이지).
- `limit`(선택): 기본 20, 최대 50.
- 응답 item: `{ id, type, message, transactionId, accountId, createdAt, read, actorPersonId, actorName, detail, targetType, targetId }`
  - `type`: `SHARED_ACCOUNT_SPEND | LIMIT_NEAR | LIMIT_EXCEEDED | GRANT_CHANGED | TX_EDITED_BY_OWNER | TX_DELETED_BY_OWNER | COMMENT_ADDED | COMMENT_MENTION`
    (`TX_*` 2종은 S6·architecture/36 추가, `COMMENT_*` 2종은 S8·architecture/39 추가 — 아래 참고)
  - `message`: 서버가 생성 시점에 만들어 저장한 한국어 문장(예: "지아가 신한카드로 4,500원 썼어요")
  - `transactionId`/`accountId`: 있으면 클릭 시 이동 대상(거래 유형은 `/transaction/[id]`, 한도·공유 유형은 가계부 [계좌] 세그먼트)
  - `createdAt`: `visible_after`(실제 생성시각이 아니라 "보이기 시작한 시각")
  - `actorPersonId`·`actorName`·`detail`(UX-7, architecture/37 U3 추가): 알림을 발생시킨 사람(아래 표의
    "actor" 열)의 id·이름, 그리고 문장에서 뺀 세부 정보(아래 표). **이 3필드를 추가하기 전에 만들어진 기존
    알림 행은 payload에 키가 없어 전부 `null`**이다 — 화면은 그때 아바타 없이 문장만 그린다.
  - `targetType`·`targetId`(S8, architecture/39 K11 추가): 코멘트 알림의 대상(`EVENT|TRANSACTION|SCHEDULE|DIARY`
    + 그 id) — payload에서 꺼낸다, 없으면(이 두 키를 추가하기 전 행) `null`. 프론트는 아직(S8) 쓰지 않는다(UX-9에서
    코멘트 알림 클릭 이동에 쓴다).

#### 유형별 문장·세부·actor (UX-7, architecture/37 §1.1)

| 유형 | message | detail | actor |
|---|---|---|---|
| `SHARED_ACCOUNT_SPEND` | "{쓴 사람}가 {계좌}로 14,000원 썼어요" | 거래 `memo`가 있으면 memo, 없으면 카테고리 이름, 둘 다 없으면 `null` | 쓴 사람 |
| `LIMIT_NEAR` | "{쓴 사람}의 {계좌} 이번 달 한도가 80%예요"(숫자 없음) | "80,000 / 100,000원" | 쓴 사람 |
| `LIMIT_EXCEEDED` | "{쓴 사람}의 {계좌} 이번 달 한도를 넘었어요"(숫자 없음) | "120,000 / 100,000원" | 쓴 사람 |
| `GRANT_CHANGED` | 그대로(공유함/해제함) | `null` | 공유를 바꾼 사람 |
| `TX_EDITED_BY_OWNER` | "{소유자}가 '{label}' {바뀐 필드 한글}을 수정했어요"("거래의"가 빠졌다 — U4) | 금액이 바뀌었으면 "8,000 → 8,500원", 아니면 `null` | 소유자 |
| `TX_DELETED_BY_OWNER` | 그대로 | `null` | 소유자 |
| `COMMENT_ADDED` | "{작성자}가 '{대상 이름}'에 코멘트를 남겼어요" | 코멘트 본문 앞 40자(넘으면 "…") | 코멘트 작성자 |
| `COMMENT_MENTION` | "{작성자}가 코멘트에서 나를 언급했어요" | 코멘트 본문 앞 40자(넘으면 "…") | 코멘트 작성자 |

#### `COMMENT_ADDED` · `COMMENT_MENTION` (S8, architecture/39 K9·K10 추가, §6-2)
- `COMMENT_ADDED` 수신자: 대상 작성자, 거래면 **개인(PERSON) 계좌 소유자**(공용 계좌는 "소유자"를 부모 전원으로
  넓히지 않는다 — 배우자가 모든 공용 지출 코멘트 알림을 받지 않도록), 그리고 그 대상에 코멘트한 적 있는 사람
  (대화 참여자). 코멘트 작성자 본인은 제외. 받는 시점에 대상을 볼 수 있는 사람만, `notifyComments`가 켜진
  사람만 받는다.
- `COMMENT_MENTION` 수신자: 멘션된 사람. **설정과 무관하게 항상 발송**(끌 수 없음).
- 공통: 한 사람은 한 코멘트에서 알림을 1건만 받는다(멘션이 우선 — 멘션됐으면 `COMMENT_ADDED`는 만들지 않는다).
  코멘트 **수정**으로 새로 추가된 멘션에는 `COMMENT_MENTION`만 보낸다(수정만으로는 `COMMENT_ADDED`를 다시
  보내지 않는다).
- `transactionId`는 대상이 TRANSACTION일 때만 채운다. 대상 자체가 삭제되었거나 더는 볼 수 없게 됐으면,
  클릭해서 열람할 때 **404**(찾을 수 없는 항목)로 응답한다.

#### `TX_EDITED_BY_OWNER` · `TX_DELETED_BY_OWNER` (S6, architecture/36 추가)
- 수신자는 항상 **거래 작성자**. §2-3의 "수정자 역할"이 **OWNER**(작성자 본인이 아닌 계좌 소유자)일 때만 발송 —
  본인이 본인 거래를 수정/삭제할 땐 발송 안 함. `TransactionModifiedByOwnerEvent`를 S5 알림 리스너와는 별도의
  리스너 메서드가 처리(AFTER_COMMIT, 한쪽이 실패해도 다른 알림·커밋에 영향 없음).
- `transactionId` 포함. **클릭 시 이동은 둘 다 `/ledger-history`**(변경 내역 화면) — 수정 알림도 S6 H16(상세
  이동)에서 UX-7 U5로 바뀌었다. 삭제는 그 거래가 이미 삭제돼 상세로 못 가서, 수정은 상세가 바뀐 값만 보여줘
  "무엇이 바뀌었는지"가 안 보이기 때문.
- 복원(`POST /transactions/{id}/restore`)은 알림을 보내지 않는다.

#### 모바일 화면의 링크 문구 (UX-7 U5 — 팝오버는 링크 줄 자체가 없다)
| type | 링크 문구 | 이동 |
|---|---|---|
| `SHARED_ACCOUNT_SPEND` | "보기 ›" | `/transaction/[id]` |
| `LIMIT_NEAR`·`LIMIT_EXCEEDED` | "한도 보기 ›" | `/ledger?seg=accounts` |
| `TX_EDITED_BY_OWNER`·`TX_DELETED_BY_OWNER` | "변경 내역 ›" | `/ledger-history` |
| `GRANT_CHANGED` | "계좌 보기 ›" | `/ledger?seg=accounts` |

#### GET /api/v1/notifications/unread-count
- 응답 `data`: 미읽음 개수(숫자).

#### PATCH /api/v1/notifications/{id}/read
- 본인 것이면 읽음 처리(이미 읽었어도 200). 응답: 갱신된 알림.

#### POST /api/v1/notifications/read-all
- 본인의 보이는 알림을 모두 읽음 처리.

---

## 6-2. 코멘트 (Comment, S8·architecture/39 추가)

대상(target): `EVENT`(이벤트/Collection) · `TRANSACTION`(거래) · `SCHEDULE`(일정) · `DIARY`(기록).
**코멘트 자체에는 visibility가 없다** — 권한은 전부 대상에 위임한다(`CommentAccessPolicy.canSee`).
위반(없음·못 봄·삭제됨)은 모두 **404**(존재 숨김) — 설계 문서가 적은 422 `COMMENT_TARGET_DELETED`는
쓰지 않는다. 쓰기는 대상을 볼 수 있는 사람 누구나(부모의 R3 자동 열람 거래도 포함).

#### POST /api/v1/comments
```json
{ "targetType": "TRANSACTION", "targetId": 10, "body": "이거 뭐 샀어?", "mentionPersonIds": [2] }
```
- 본문은 앞뒤 공백 제거 후 **1~1000자**(어기면 400 `VALIDATION_ERROR`). 본문은 로그에 남기지 않는다.
- `mentionPersonIds`(선택): 멘션할 사람. **그 대상을 볼 수 있는 같은 가족 구성원만, 본인 제외** — 위반 시
  422 `details.reason = "MENTION_NOT_ALLOWED"`.
- 레이트 리밋: 같은 작성자가 같은 대상에 **60초 안에 10건**을 넘기면 422 `details.reason = "COMMENT_RATE_LIMITED"`.
- 응답(201): `{ id, author:{personId,name}, body, mentions:[{personId,name}], createdAt, editedAt, canEdit, canDelete }`

#### GET /api/v1/comments?targetType=TRANSACTION&targetId=10&cursor=&limit=
- 오래된 순(대화 흐름, id 오름차순). `cursor`(마지막으로 받은 항목의 id) 초과분부터. `limit` 기본 30, 최대 100(넘으면 clamp).
- 대상을 볼 수 없으면(없음·권한 밖·삭제됨) **404**.
- 응답 item 모양은 POST 응답과 동일. `canEdit`은 작성자 본인에게만 `true`. `canDelete`는 작성자 본인 또는
  (그 대상을 볼 수 있는) **부모**에게 `true`.

#### PATCH /api/v1/comments/{id}
```json
{ "body": "수정된 내용", "mentionPersonIds": [2] }
```
- **작성자 본인만**(위반 404). 수정하면 `editedAt`이 채워진다("수정됨" 표시).
- `mentionPersonIds`는 전체 교체 — 빠진 멘션은 soft-delete, 새로 들어온 멘션은 새 행(재사용 아님). 새로
  추가된 멘션에는 `COMMENT_MENTION` 알림만 간다(§6-1 — 수정만으로는 `COMMENT_ADDED`를 다시 보내지 않는다).

#### DELETE /api/v1/comments/{id}
- **작성자 본인, 또는 그 대상을 볼 수 있는 부모**(관리 목적)만. 위반 404. soft-delete — 목록에서 사라진다
  (삭제된 코멘트를 "삭제된 코멘트입니다"로 남기지 않는다).

#### GET /api/v1/comments/mentionable?targetType=TRANSACTION&targetId=10
- 멘션 가능한 구성원 — **그 대상을 볼 수 있는 같은 가족 구성원만, 본인 제외**. 응답:
  `[{personId, name, role}]`. UI는 이 결과만 보여주므로, 직접 API를 호출한 경우에만 `MENTION_NOT_ALLOWED`가 난다.

#### 대상 삭제·복원
- 대상이 soft-delete되면 코멘트도 조회에서 제외(위 전부 404), 복원하면 다시 보인다. 코멘트 자체는
  지워지지 않는다.

#### 권한이 바뀐 경우
- 자녀가 "부모에게 공개"(`shareLedgerWithParents`)를 끄면, 부모는 그 자녀 거래와 그 코멘트(부모가 쓴
  것 포함)를 못 본다. 코멘트는 지워지지 않고, 권한이 돌아오면 다시 보인다.

---

## 6-3. 웹 푸시 (N-4a, architecture/45 추가)

서버 푸시 기반(`push_subscription`) + RFC 8291/8292(웹 푸시 암호화·VAPID, JDK만) + 15초 주기 발송기
+ 08:00 오늘 일정. Android 앱 푸시(`kind=EXPO`)는 N-4b.

#### GET /api/v1/push/config
- 로그인 필요. 응답: `{ enabled, vapidPublicKey }`. VAPID 키가 서버에 설정돼 있지 않으면
  `enabled=false`이고 `vapidPublicKey=null`(그 밖의 기능은 정상 — 푸시만 꺼진다).

#### POST /api/v1/me/push-subscriptions
```json
{ "kind": "WEB", "endpoint": "https://...", "keys": { "p256dh": "...", "auth": "..." }, "userAgent": "..." }
```
- upsert — 같은 `endpoint`(SHA-256 해시로 식별)가 다시 등록되면 소유자(family/person)를 덮어쓴다
  (같은 기기에서 다른 사람이 로그인한 경우 포함).
- `kind="EXPO"`는 아직 400 `VALIDATION_ERROR`("아직 지원하지 않아요") — N-4b 전까지.

#### DELETE /api/v1/me/push-subscriptions
```json
{ "endpoint": "https://..." }
```
- 본인 것이면 삭제. 없거나 본인 것이 아니어도 **200**(멱등 — 정보 노출 없음).

#### POST /api/v1/me/push-subscriptions/test
- 본문 없음. 본인 구독 전부에 `{ title:"Family OS", body:"테스트 알림이에요 🔔", url:"/settings" }`를
  **바로** 보낸다(15초 발송기를 거치지 않는다). 응답: `{ sent, failed }`.

#### 발송기(백그라운드, API 아님)
- 15초마다 `pushed_at IS NULL AND visible_after <= now`인 알림을 오래된 순 최대 100건 가져와, **먼저
  `pushed_at`을 채운 뒤**(최대 1회 전달 보장) 받는 사람의 구독 전부로 보낸다. 10초 안에 지워진 공유계좌
  알림(§6-1)은 `visible_after`가 아직 안 지나 애초에 대상이 아니다.
- 실패 처리: 404/410 → 그 구독 삭제. 그 밖 실패 → `failure_count+1`(20회 넘으면 삭제). 성공 →
  `failure_count=0`, `last_success_at` 갱신. 로그에는 endpoint의 호스트만 남긴다(본문·키 금지).
- 푸시 내용의 `url`은 앱 알림 목록(`NotificationList.go()`)과 같은 규칙으로 서버가 계산해서 넣는다.

#### 08:00 오늘 일정(백그라운드, API 아님)
- 08:00~09:59(KST) 1분마다 — 구독이 있고 `notify_daily_brief=1`이며 오늘 아직 처리 안 한 사람마다, 그
  사람 권한으로 오늘 타임라인을 조회해 `SCHEDULE` 항목만 모은다. 1건 이상이면 푸시
  (`📅 오늘 일정 {n}건`, 최대 4줄+"외 {n-4}건"), 0건이면 보내지 않고 처리한 날짜만 기록한다(하루 중복
  방지). **알림 행(벨)은 만들지 않는다** — 푸시만 간다.

#### 설정
- `GET /me/settings` 응답에 `notifyDailyBrief` 추가(기본 `true`).
- `PUT /me/settings/notifications`에 `notifyDailyBrief`를 nullable로 추가 — null이면 기존 값 유지
  (`notifyComments`와 같은 방식, §6-1).

---

## 7. 통합 타임라인 (핵심)

#### GET /api/v1/timeline?date=2026-06-19  (단일 날짜)
#### GET /api/v1/timeline?from=2026-06-01&to=2026-06-30  (기간)
- MyBatis로 transaction/schedule/diary/photo를 날짜축 병합(권한 필터 적용)
- 응답: 날짜별 그룹, 각 항목에 type 태그
```json
{ "days": [ { "date": "2026-06-19", "items": [
    { "type": "SCHEDULE", "id": 3, "time": "09:00", "title": "예방접종", "commentCount": 0, "...": "..." },
    { "type": "TRANSACTION", "id": 10, "time": "11:30", "amount": 35000, "commentCount": 2, "...": "..." },
    { "type": "PHOTO", "id": 55, "time": "13:00", "thumbnailUrl": "...", "commentCount": null, "...": "..." },
    { "type": "DIARY", "id": 7, "time": "18:00", "title": "...", "commentCount": 0, "...": "..." }
] } ] }
```
- `commentCount`(S8, architecture/39 K13·K14 추가): TRANSACTION·SCHEDULE·DIARY 항목은 보는 사람 기준
  코멘트 수(0 이상). **PHOTO는 코멘트 대상이 아니라 항상 `null`.** 대상 종류별 id 묶음으로 GROUP BY 최대
  3번(N+1 금지) — 이 타임라인의 항목은 이미 권한 필터를 통과한 것들이라 개수를 그대로 붙여도 권한 밖
  정보가 아니다(이벤트 타임라인, `?collectionId=`도 동일).
- 정렬: 같은 날짜 그룹 내에서 시각(UTC) 기준. 사진은 takenAt 우선
  - **종일 일정·DATE 기록(시각 없음)**: 해당 날짜 그룹의 **맨 위**에 배치(시각 항목보다 앞). 그룹 내 부 정렬은 type 우선순위(일정→기록→거래→사진)
  - 시각 있는 항목은 그 아래 시각순
- 날짜 그룹 키: 일정=start_date 또는 started_at의 로컬 날짜, 기록=recorded_on, 거래=occurred_at 로컬 날짜, 사진=taken_at 로컬 날짜
- visibility 필터 + familyId 범위 서버 적용

---

## 8. 외부 연동 (골격 — 상세는 별도 설계 문서)

### 8-1. 구글 캘린더 (V1 단계)
- `POST /api/v1/integrations/google/connect` — OAuth 연결 시작
- `GET /api/v1/integrations/google/callback` — 콜백
- `POST /api/v1/integrations/google/sync` — 수동 동기화 트리거
- 양방향 충돌·증분 동기화는 **별도 상세설계 문서 필요**(Open)

### 8-2. 에이전트(Hermes) — `/api/v1/integrations/agent/**` (C-4로 `telegram` 경로에서 이름 변경)
- 입력은 Hermes(텔레그램 봇 또는 앱 채팅)가 내부 API 호출 형태 → `POST /integrations/agent/transactions` (source=TELEGRAM)
- 영수증 이미지: Hermes가 비전 추출 → 확인 게이트 후 등록
- 조회 질의: Hermes가 통계(`/query`)/검색(`/transactions`)/타임라인(`/timeline`)/일정(`/schedules`) API 호출
- 인증: 서비스 토큰(`X-Service-Token`, 모든 경로 공통) + 에이전트 토큰(`X-Agent-Token`, 행동 주체 결정) 둘 다 필수.
  JWT 아님(06-auth-design §6-2). 토큰이 없거나 무효면 401(폴백 없음, C-4 §3.1) — 본문/쿼리의 식별자는 무시한다.

#### GET /api/v1/integrations/agent/query (가계부 통계, 2026-12 S4-H 추가)
- 쿼리: `from`·`to`(Instant, 선택) · `scope`(`ALL`/`PRIVATE`/`PARENTS`, 선택, 기본 `ALL`) ·
  `basis`(`ACCOUNT_OWNER`/`ACTOR`/`ALL`, 선택) · `memberId`(Long, 선택)
- `basis`가 비어 있으면 **앱과 같은 사용자 설정 기준**(`PersonSettingService.resolveStatsBasis` — 저장값, 없으면
  부모 `ACCOUNT_OWNER`·자녀 `ACTOR`)으로 집계한다. `"ALL"`이면 기준 구분 없이 볼 수 있는 거래 전부를 합친다
  (그 경우 `basis`/`ownSpending`/`spentByOthers`/`byActor`는 응답에서 비거나 null). `memberId`는 부모가 특정
  구성원 기준으로 볼 때만 쓰고, 자녀가 쓰면 422(`가족 구성원을 선택해 주세요` 류, `TransactionStatisticsService.resolveSubject`가 검증).
- 응답은 `StatisticsResponse`(§2-?, `basis`·`ownSpending`·`spentByOthers`·`familyAccountSpending`·`byActor` 포함) 그대로.

#### GET /api/v1/integrations/agent/ledger-lookup (2026-12 가계부 재설계 S1 추가, S4-H로 members 추가)
- Hermes 계좌·카테고리·구성원 조회 — 거래 등록 전 "계좌 이름 → accountId" 매핑, "{배우자} 계좌" 같은 질문에서
  이름 → personId 매핑용. **accountId 추측(1, 2, 3…) 금지**가 목적
- 매핑된 Person 권한 범위로 `AccountService.list()`/`CategoryService.list(null)`를 그대로 호출 — 계좌 권한 필터가 자동 적용.
  `members`는 `FamilyService.getCurrentFamily().members()`를 `{personId, name, role}`로 축약(이메일 등 다른 정보 없음)
- 응답: `{ accounts: AccountResponse[] (§2-1, usable 포함), categories: CategoryResponse[], members: {personId, name, role}[] }`
```json
{ "success": true, "data": {
  "accounts": [ { "id": 5, "name": "신한카드", "assetType": "BANK",
                  "ownerType": "PERSON", "ownerPersonId": 10, "visibility": "PRIVATE",
                  "relation": "OWNER", "canManage": true,
                  "usable": { "expense": { "ok": true, "reason": null }, "income": { "ok": true, "reason": null },
                              "transferSource": { "ok": true, "reason": null }, "transferTarget": { "ok": true, "reason": null } } } ],
  "categories": [ { "id": 3, "name": "식비", "type": "EXPENSE", "parentId": null, "isSystem": true } ],
  "members": [ { "personId": 10, "name": "사용자", "role": "PARENT" }, { "personId": 11, "name": "배우자", "role": "PARENT" } ]
}}
```

#### 매핑되지 않은 경로 (2026-12 S4-H, O9)
- 존재하지 않는 경로는 500이 아니라 **404**(`NOT_FOUND`, 메시지 "요청한 경로를 찾을 수 없습니다.")로 응답한다.
  Spring이 던지는 `NoResourceFoundException`을 `GlobalExceptionHandler`가 처리 — 서버 로그에 ERROR로 남기지 않는다.

---

## 9. 열린 항목
1. RefreshToken 저장소(서버 DB/Redis) — 회전·재사용 감지 방식 확정
2. 사진 업로드: 서버 경유 vs 스토리지 직접 — 외장 SSD 환경 특성상 서버 경유 유력
3. 구글 양방향 동기화 상세설계(별도 문서)
4. 타임라인 권한 필터의 MyBatis 구현 — family_id+visibility 수동 조건 규칙화
5. Rate limiting / 요청 크기 제한(사진)

---

## 10. 다음 단계
**인증·인가 상세설계** (JWT 구조, Spring Security 필터 체인, family/visibility 권한 판정 구현, RefreshToken 회전) → 백엔드 레이어 구조 → 프론트 기술결정·화면정의
