# 가족 생활기록 시스템 — DB 설계 (v3)

> 기능 명세서 v4 기준 / 5~6차 리뷰 반영
> v2→v3 변경: Category is_system 플래그+기본 시딩, Account owner_type(공용통장 대비),
>   Schedule.location, Collection.cover_photo_id
> v1→v2 변경: Person.family_id 제거, BaseEntity/FamilyScopedEntity 분리, source/target_account_id,
>   Photo.original_filename, ViewerPreference→PersonSetting 단순화, 인덱스 보강
> 대상 DB: MySQL (기존 서버에 신규 스키마 `family_os` 추가)

---

## 1. 설계 원칙

### 1-1. 공통 상속 구조 — BaseEntity / FamilyScopedEntity 분리

상속을 2단계로 둔다. JPA에서 각각 `@MappedSuperclass`.

**BaseEntity** (모든 엔티티 공통)
| 컬럼 | 타입 | 설명 |
|------|------|------|
| `id` | BIGINT PK AUTO_INCREMENT | 대리키 |
| `created_at` | DATETIME(6) UTC | 생성 시각 |
| `created_by` | BIGINT FK→Person NULL | 생성자(=author) |
| `updated_at` | DATETIME(6) UTC | 수정 시각 |
| `updated_by` | BIGINT FK→Person NULL | 수정자 |
| `deleted_at` | DATETIME(6) UTC NULL | Soft Delete (NULL=정상) |
| `deleted_by` | BIGINT FK→Person NULL | 삭제자 |

**FamilyScopedEntity** (extends BaseEntity, family_id 추가)
| 컬럼 | 타입 | 설명 |
|------|------|------|
| `family_id` | BIGINT FK→Family | 멀티테넌트 경계 |

**상속 구분**

| 상속 | 엔티티 |
|------|--------|
| BaseEntity만 | Family, Person, UserAccount, FamilyMembership |
| FamilyScopedEntity | Transaction, Account, Category, Schedule, ScheduleSubject, ScheduleParticipant, Diary, DiarySubject, Photo, Tag, TransactionTag, DiaryTag, Collection |

> family_id 멀티테넌트 필터(Hibernate `@Filter`)는 FamilyScopedEntity에만 일괄 적용 → 안전·일관

### 1-2. 시각(Timezone) 규칙
- **모든 시점(timestamp) 컬럼 UTC 저장** (created_at, updated_at, deleted_at, taken_at, started_at, ended_at, occurred_at, recorded_at 등)
- **⚠️ 날짜만 의미있는 값은 DATE로 별도 저장** (UTC 변환 시 날짜 밀림 방지)
  - 종일 일정: `start_date`/`end_date` (DATE), 시점 일정은 `started_at`/`ended_at` (UTC)
  - 일상기록 날짜축: `recorded_on` (DATE) — 타임라인 정렬 기준 / `recorded_at`(UTC)은 작성시각
  - 예: 한국 6/19 종일 일정을 UTC로 저장하면 6/18로 밀림 → DATE로 저장해 회피
- 표시 시점에 사용자 Timezone으로 변환 (기본 Asia/Seoul)
- 해외여행(발리/일본 등) 사진·일정 정렬 정확성 확보
- Person에 `timezone` 컬럼 (기본 Asia/Seoul)

### 1-3. Soft Delete 규칙
- 물리 삭제 금지. 모든 조회 `deleted_at IS NULL` 기본 적용
- JPA `@SQLDelete` + `@Where(clause="deleted_at IS NULL")` 또는 Hibernate `@SoftDelete`

### 1-4. 멀티테넌트 규칙
- FamilyScopedEntity 조회는 "현재 멤버인 family_id" 범위 강제
- 권한 2단계: ① Family 멤버 여부(FamilyMembership) → ② author/subject/visibility

---

## 2. ERD 개요 (엔티티 그룹) — 총 21개 테이블

```
[인물/가족]   Family, Person, UserAccount, FamilyMembership   (BaseEntity)
[가계부]      Transaction, Account, Category                  (FamilyScoped)
[일정]        Schedule, ScheduleSubject, ScheduleParticipant  (FamilyScoped)
[일상기록]    Diary, DiarySubject, Photo                      (FamilyScoped)
[태그]        Tag, TransactionTag, DiaryTag                   (FamilyScoped)
[묶음]        Collection  (+ 각 테이블 collection_id)          (FamilyScoped)
[설정]        PersonSetting                                   (BaseEntity)
[인증]        RefreshToken                                    (단순 — id/account_id/jti/expires/revoked)
[외부연동]    GoogleSyncState, TelegramPersonMap              (FamilyScoped)
```
> 코어 18 + 인증/외부연동 3 = **21개**. 상세 DDL은 04-V1__init.sql (MySQL 검증 완료)

---

## 3. 테이블 상세

### 3-1. 인물 / 가족

#### Family
> 최상위 경계. BaseEntity만 상속(family_id 없음).

| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| name | VARCHAR(100) | 가족 이름 (예: "우리 가족") |
| (+ BaseEntity) | | |

#### Person
> 가족 구성원 그 자체. author/subject가 가리키는 대상.
> **family_id 없음** — 소속은 FamilyMembership으로만 표현 (다가족 대응). BaseEntity만 상속.

| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| name | VARCHAR(100) | 이름 |
| birth_date | DATE NULL | 자녀 성장기록·나이 계산용 |
| timezone | VARCHAR(50) | 기본 'Asia/Seoul' |
| (+ BaseEntity) | | |

> role(PARENT/CHILD)은 Person이 아니라 FamilyMembership에 둠 — 가족마다 역할이 다를 수 있음

#### UserAccount
> 로그인 수단(선택). 로그인하는 Person만 가짐. BaseEntity만 상속.

| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| person_id | BIGINT FK→Person UNIQUE | 1:1 (Person당 최대 1계정) |
| login_id | VARCHAR(100) UNIQUE | 로그인 ID |
| password_hash | VARCHAR(255) | 해시 (BCrypt 등) |
| status | ENUM('ACTIVE','DISABLED') | |
| last_login_at | DATETIME(6) UTC NULL | |
| (+ BaseEntity) | | |

> 자녀: Person만 존재, UserAccount 없음 → 성장 후 row 1개 추가로 전환 (데이터 이관 0)

#### FamilyMembership
> Person ↔ Family 다대다 + 가족 내 역할. BaseEntity만 상속.

| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| family_id | BIGINT FK→Family | |
| person_id | BIGINT FK→Person | |
| role | ENUM('PARENT','CHILD') | 해당 가족 내 역할 |
| joined_at | DATETIME(6) UTC | |
| UNIQUE(family_id, person_id) | | 중복 가입 방지 |

---

### 3-2. 가계부

#### Account (계좌/결제수단)
| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| family_id | BIGINT FK | |
| name | VARCHAR(100) | 예: 신한카드, 카카오페이 |
| asset_type | ENUM('BANK','SECURITIES','CASH') | 자산 유형 |
| **owner_type** | ENUM('PERSON','FAMILY') | 개인 계좌 / 공용 계좌 |
| **owner_person_id** | BIGINT FK→Person NULL | 개인 계좌일 때 소유자 (FAMILY면 NULL) |
| visibility | ENUM('PRIVATE','PARENTS','FAMILY') | |
| (+ FamilyScopedEntity) | | |

> **공용 통장 대비**: owner_type=FAMILY면 공용계좌(생활비 통장·공용 CMA 등), owner_person_id NULL.
> 현재 공용계좌는 정산 저수지로만 쓰이지만, B 정산 구현 시 모델에 등록 가능하도록 미리 대응.

> **계좌 삭제 정책**: Account는 soft-delete(deleted_at). 삭제해도 과거 거래의 source/target_account_id는
> 유지됨(FK 보존). 통계·타임라인에서 삭제된 계좌의 과거 거래는 정상 집계하되, 계좌명은 "(삭제됨)" 표기.
> 삭제된 계좌는 신규 거래 입력 선택지에서만 제외. 거래 이력 보존이 원칙.

#### AccountGrant (계좌 공유, V7, 2026-12 가계부 재설계 S3 추가)
| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| family_id | BIGINT FK | |
| account_id | BIGINT FK→Account | 공유되는 계좌 |
| grantee_person_id | BIGINT FK→Person | 권한을 받는 사람 |
| can_spend | BOOLEAN DEFAULT TRUE | 이 계좌로 지출(EXPENSE)·이체 출금(TRANSFER source)을 쓸 수 있는지 |
| can_view_all | BOOLEAN DEFAULT FALSE | 이 계좌에 걸린 **다른 사람의 PRIVATE 거래**를 볼 수 있는지(그래도 작성자가 `visible_to_grantees`를 켜지 않으면 마스킹 행만 보임) |
| monthly_limit | BIGINT NULL | 월 한도(원 단위, NULL=무제한) — 현재 미사용, S7 대비 |
| (+ BaseEntity 6컬럼 + `alive_uk` STORED 생성컬럼) | | |

> **유니크**: `(account_id, grantee_person_id, alive_uk)` — soft-delete 후 같은 대상에게 재공유 가능.
> **생성/수정/해제는 계좌 소유자(부모)만**, `PUT`/`DELETE /api/v1/accounts/{id}/grants/{personId}`(05-api-spec §2-1).
> `can_spend`/`can_view_all` 둘 다 false면 서버가 grant를 soft-delete한다(빈 all-false row를 남기지 않음).
> **레거시 L1 폐지**: 과거에는 부모가 다른 부모 소유의 `visibility IN (PARENTS,FAMILY)` 개인 계좌를 암묵적으로
> 열람·사용할 수 있었다(코드명 L1). S3에서 이 암묵 규칙을 제거하고, 기존에 해당하던 계좌만 V9 데이터 마이그레이션으로
> 1회 변환해 `AccountGrant` 행을 만들어 주었다(`can_spend=1, can_view_all=0` — 열람 범위를 넓히지 않고 기존 동작만 보존).
> 이후로는 공유가 전부 이 테이블을 통해 명시적으로 이뤄진다.
> **G2(비대칭 허용)**: grant 없이도 부모는 다른 부모 소유 계좌로 **입금**(INCOME target / TRANSFER target)은 할 수
> 있다 — grant가 통제하는 건 "지출/열람"뿐이고 "입금"은 통제 대상이 아니다(06-auth-design §4-5).

#### Category
| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| family_id | BIGINT FK | |
| name | VARCHAR(100) | 식비, 공과금 등 |
| type | ENUM('INCOME','EXPENSE') | |
| parent_id | BIGINT FK→Category NULL | 계층 카테고리 |
| **is_system** | BOOLEAN DEFAULT FALSE | 기본 제공 카테고리(삭제 방지) |
| icon | VARCHAR(50) NULL | Ionicons 이름(V5, 2026-12 가계부 재설계 S2). NULL = 유형별 기본 아이콘(클라이언트) |
| (+ FamilyScopedEntity) | | |

> **기본 시딩**: 가족 생성 시 기본 카테고리 세트(식비/교통/통신/공과금 등)를 자동 생성하며 is_system=TRUE.
> 사용자 추가분은 is_system=FALSE. 테이블 분리 대신 플래그로 "기본/커스텀" 구분 → 조회 단순.

#### Transaction (수입/지출/이체 통합)
| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| family_id | BIGINT FK | |
| transaction_type | ENUM('INCOME','EXPENSE','TRANSFER') | **이체는 통계 제외** |
| amount | DECIMAL(15,2) | |
| currency | VARCHAR(3) | 기본 'KRW' |
| **source_account_id** | BIGINT FK→Account NULL | **나간 계좌** (지출·이체 출금) |
| **target_account_id** | BIGINT FK→Account NULL | **들어온 계좌** (수입·이체 입금) |
| category_id | BIGINT FK→Category NULL | |
| subject_person_id | BIGINT FK→Person NULL | **가계부 subject=단일** |
| visibility | ENUM('PRIVATE','PARENTS','FAMILY') | 기본 PRIVATE |
| settlement_status | ENUM('NONE','PENDING','SETTLED') DEFAULT 'NONE' | 정산 상태 (MVP=전부 NONE) |
| occurred_at | DATETIME(6) UTC | 거래 시각 |
| memo | VARCHAR(500) NULL | |
| collection_id | BIGINT FK→Collection NULL | 이벤트 묶음 (방식 A) |
| source | ENUM('MANUAL','TEXT','TELEGRAM') | 입력 경로 |
| **visible_to_grantees** | BOOLEAN DEFAULT FALSE (V8, 2026-12 S3 추가) | 이 PRIVATE 거래를 계좌의 `AccountGrant.can_view_all` 보유자에게도 전체 공개할지. 기본 false(마스킹). 작성자가 부모·유형이 EXPENSE/TRANSFER·출금 계좌가 본인 소유일 때만 true로 설정 가능(`LedgerAccessPolicy.assertCanSetVisibleToGrantees`) |
| (+ FamilyScopedEntity: author=created_by) | | |

**source/target 계좌 규칙** (거래 유형별 명확화)

| type | source_account | target_account |
|------|----------------|----------------|
| EXPENSE | 신한카드 | NULL |
| INCOME | NULL | 신한은행 |
| TRANSFER | 신한은행 | CMA |

#### TransactionHistory (거래 변경 이력, S6, V13, architecture/36 추가 — BaseEntity 미상속 예외)
> `notification`과 같은 축: 추가 전용이고 영구 보관이라 **삭제 자체가 없다**(soft-delete 대상도 아님).
> `changed_at`은 엔티티가 `Instant.now()`로 채운다(DB 디폴트 없음).

| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| family_id | BIGINT FK→Family | |
| transaction_id | BIGINT FK→Transaction | |
| action | VARCHAR(20) | `CREATE`/`UPDATE`/`DELETE`/`RESTORE` |
| changed_by_person_id | BIGINT NULL | 변경한 사람 |
| changed_via | VARCHAR(20) DEFAULT 'APP' | `APP`/`HERMES` — 거래 `source=TELEGRAM`인 CREATE만 HERMES |
| changed_fields | VARCHAR(500) NULL | 바뀐 값 키의 쉼표 목록(이름 스냅샷 키는 제외) |
| before_json | JSON NULL | 변경 전 스냅샷. CREATE는 NULL |
| after_json | JSON NULL | 변경 후 스냅샷. DELETE는 NULL, RESTORE는 before NULL·after=복원된 값 |
| changed_at | DATETIME(6) | |

> **스냅샷 구조**(`before_json`/`after_json`): `{type, amount, currency, sourceAccountId, sourceAccountName,
> targetAccountId, targetAccountName, categoryId, categoryName, subjectPersonId, visibility, occurredAt, memo,
> collectionId, tagIds, tagNames, visibleToGrantees}` — 계좌·카테고리·태그 **이름은 기록 시점 스냅샷**이라
> 참조가 나중에 지워져도 그대로 읽힌다. `changed_fields`는 이 중 `*Name`/`tagNames` 같은 이름 키를 뺀
> 값 키만 비교해 담는다.
> **UPDATE인데 바뀐 게 없으면 기록하지 않는다.** 기존 거래는 백필하지 않아 첫 이력이 UPDATE일 수 있다.
> **이력 기록은 거래 저장과 같은 DB 트랜잭션**이다(알림과 달리 `AFTER_COMMIT`이 아니다) — 이력 기록
> 실패는 거래 저장도 함께 롤백한다. 금액·메모가 JSON에 들어가므로 **로그에 출력하지 않는다**.

#### Account / Transaction visibility 독립 규칙
> **superseded (2026-12 S1~S3)**: 아래 "결제 계좌는 소유자만 조회"는 초기 설계이고 지금은 `LedgerAccessPolicy`
> 한 곳(소유자/공용/부모→자녀/`AccountGrant`)으로 대체됐다 — 05-api-spec §2-1, 06-auth-design §4-5 참조.
- **거래 내용·금액·카테고리**: transaction.visibility 따름 (PARENTS면 배우자도 봄). S3부터는 `AccountGrant.can_view_all`
  보유자가 보는 타인의 PRIVATE 거래는 `visible_to_grantees`가 꺼져 있으면 마스킹 행(날짜만)으로 내려간다.
- **결제 계좌(source/target)**: ~~계좌 소유자(개인)만 조회~~ → `LedgerAccessPolicy.canSee` 기준(소유자/공용/부모가 보는
  자녀 계좌/`AccountGrant`로 공유받은 계좌)
- 운영 방식: 각자 개인 카드로 선지출 → 공용계좌서 정산. "무엇에 썼나"는 공유, "어느 카드"는 개인
- 거래 visibility가 계좌 visibility를 넘을 수 있음 (의도된 동작)

#### 정산(Settlement) 모델 — 건별, 확장(B)

**현재 전제: 공용계좌 카드 없음 — 실제 결제 100% 개인 카드**
- 결제 계좌가 항상 개인카드라 정산 여부를 가르는 변수 아님
- **정산 필요 여부 = visibility만으로 결정** (공동→PENDING, 개인→NONE)
- 입력 UX: 사용자는 visibility만 선택, settlement_status 자동 추천
- 저장: settlement_status 독립 컬럼 유지 ("공동이지만 정산 포기" 예외, PENDING/SETTLED 구분)

**단계별**
- MVP(A): 전부 NONE, 정산 미구현 = 공동 지출 기록만
- 확장(B): **건별 정산** — 공동 1건 PENDING → 공용계좌서 그 건 가져가면 SETTLED
  - 전환: PENDING 단계선 개인↔공동 자유 / SETTLED는 정산 취소 후 변경
  - B 구현 시 추가: `settled_at`, `settlement_account_id`
  - 묶음 아님, 1:1 건별

**미래 대비**: 공용카드 생기면 "공동+공용카드=정산불필요" → 규칙을 visibility+account 기반으로 확장 (구조 변경 불필요)

---

### 3-3. 일정

#### Schedule
| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| family_id | BIGINT FK | |
| title | VARCHAR(200) | |
| description | TEXT NULL | |
| **location** | VARCHAR(255) NULL | 장소 (예: 동탄 제일병원). 구글 동기화 매핑 |
| started_at | DATETIME(6) UTC NULL | 시점 일정(UTC). 종일이면 NULL |
| ended_at | DATETIME(6) UTC NULL | |
| **start_date** | DATE NULL | 종일 일정 시작일(날짜밀림 방지). 시점일정이면 NULL |
| **end_date** | DATE NULL | 종일 일정 종료일 |
| is_all_day | BOOLEAN | 1→date 사용, 0→datetime 사용 |
| visibility | ENUM('PRIVATE','SHARED_PERSONAL','PARENTS','FAMILY') | |
| schedule_type | ENUM('EVENT','TODO','REMINDER') | |
| is_done | BOOLEAN | TODO용 |
| recurrence_rule | VARCHAR(255) NULL | 반복(RRULE) |
| collection_id | BIGINT FK→Collection NULL | |
| google_event_id | VARCHAR(255) NULL | 구글 연동 |
| sync_status | ENUM('SYNCED','PENDING','CONFLICT','DELETED_REMOTE') NULL | |
| last_synced_at | DATETIME(6) UTC NULL | |
| (+ FamilyScopedEntity) | | |

#### ScheduleSubject (일정 subject=다중)
| 컬럼 | 타입 |
|------|------|
| id | BIGINT PK |
| schedule_id | BIGINT FK→Schedule |
| person_id | BIGINT FK→Person |
| UNIQUE(schedule_id, person_id) | |

> 복합키(@EmbeddedId) 대신 id PK + UNIQUE 유지 — JPA 현실적 선택

#### ScheduleParticipant (실제 참석자)
| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| schedule_id | BIGINT FK→Schedule | |
| person_id | BIGINT FK→Person | |
| UNIQUE(schedule_id, person_id) | | RSVP 컬럼은 확장 시 추가 |

> subject(누구에 관한가)와 participant(실제 참석)는 별개 개념

---

### 3-4. 일상기록

#### Diary
| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| family_id | BIGINT FK | |
| title | VARCHAR(200) NULL | |
| content | TEXT | 글 |
| visibility | ENUM('PRIVATE','SHARED_PERSONAL','PARENTS','FAMILY') | |
| recorded_at | DATETIME(6) UTC | 작성/기록 시각(UTC) |
| recorded_on | DATE | 기록 대상 날짜(로컬). 타임라인 날짜축 정렬 기준 |
| collection_id | BIGINT FK→Collection NULL | |
| (+ FamilyScopedEntity) | | |

#### DiarySubject (일상기록 subject=다중)
| 컬럼 | 타입 |
|------|------|
| id | BIGINT PK |
| diary_id | BIGINT FK→Diary |
| person_id | BIGINT FK→Person |
| UNIQUE(diary_id, person_id) | |

#### Photo
| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| family_id | BIGINT FK | |
| diary_id | BIGINT FK→Diary NULL | 소속 기록(없을 수도) |
| storage_key | VARCHAR(500) | **상대 키** (family_3/2026/05/photo_abc.jpg) |
| **original_filename** | VARCHAR(255) | **원본 파일명** (IMG_0234.JPG) — 다운로드·복원용 |
| photo_hash | CHAR(64) | SHA-256, 중복제거·무결성 |
| width | INT | 화면에 보이는 크기(EXIF Orientation 5~8이면 가로·세로 교환 후 저장) |
| height | INT | 위와 같음 |
| taken_at | DATETIME(6) UTC NULL | EXIF 촬영시각 (타임라인 정렬) |
| file_size | BIGINT | bytes |
| mime_type | VARCHAR(50) | image/jpeg 등 |
| collection_id | BIGINT FK→Collection NULL | |
| (+ FamilyScopedEntity) | | |

> **R-a(2026-12)**: `taken_at`/`width`/`height`는 클라이언트가 아니라 **서버**(`PhotoService.uploadBinary`
> → `PhotoMetaExtractor`)가 업로드된 바이트에서 직접 추출해 채운다(JDK `ImageIO` + 직접 구현한 EXIF
> 파서, 외부 라이브러리 없음). 클라이언트가 값을 보내면(N-3 네이티브 등) 그 값이 우선하고, 서버 추출은
> 비어 있는 필드만 채운다(`Photo.fillMissingMeta`). 배포 시 기존 행은 `PhotoMetaBackfillRunner`가
> 1회성으로 백필한다(`familyos.photo.meta-backfill.enabled`, 기본 true).

> **확장 메모**: 영수증 PDF·증명서·가족 문서 저장 니즈가 구체화되면 Attachment(상위, 타입 무관) +
> Photo(하위, 이미지 메타) 구조로 분리. 지금 일반화는 이른 추상화 위험 → MVP는 Photo 유지.

---

### 3-5. 태그

#### Tag (공통)
| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| family_id | BIGINT FK | |
| name | VARCHAR(50) | #여행, #육아 |
| UNIQUE(family_id, name) | | |

#### TransactionTag / DiaryTag (브릿지)
| 컬럼 | 타입 |
|------|------|
| id | BIGINT PK |
| {transaction_id / diary_id} | BIGINT FK |
| tag_id | BIGINT FK→Tag |
| UNIQUE(대상_id, tag_id) | |

> **확장 메모**: 향후 ScheduleTag / PhotoTag / CollectionTag 추가 가능. MVP는 Transaction·Diary만.

---

### 3-6. 이벤트 묶음

#### Collection
| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| family_id | BIGINT FK | |
| name | VARCHAR(200) | 예: 2026 여름휴가 |
| description | TEXT NULL | |
| **cover_photo_id** | BIGINT FK→Photo NULL | 앨범 썸네일 (순환 참조 방지 위해 nullable) |
| started_at | DATETIME(6) UTC NULL | 기간 시작 |
| ended_at | DATETIME(6) UTC NULL | 기간 끝 |
| (+ FamilyScopedEntity) | | |

> 연결: **방식 A** — Transaction/Schedule/Diary/Photo가 각각 `collection_id`.
> 한 항목이 여러 Collection 소속 필요 시 CollectionItem 브릿지로 전환.

#### collection_tag (V4, 2026-07 리뉴얼 추가)
`diary_tag`/`transaction_tag`와 동일 패턴(`collection_id`, `tag_id`, alive_uk 유니크). 묶음을 태그로 검색/분류하기 위함 — Schedule 자체엔 태그를 붙이지 않고, 묶음 태그를 통해 연결된 일정·가계부·기록까지 함께 조회.

---

### 3-7. 개인 설정

#### PersonSetting (ViewerPreference 단순화)
> 공유개인 일정 표시 수준 등 개인별 환경설정. BaseEntity만 상속.

| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| person_id | BIGINT FK→Person UNIQUE | 설정 소유자 |
| shared_schedule_detail_level | ENUM('FULL','SUMMARY') | 타인 공유개인 일정 기본 표시 수준 |
| ledger_default_view | ENUM('INLINE','CALENDAR') DEFAULT 'CALENDAR' | 가계부 화면 기본 뷰 (V2 추가, V3에서 기본값 CALENDAR로 변경) |
| schedule_default_view | ENUM('INLINE','CALENDAR') DEFAULT 'CALENDAR' | 일정 화면 기본 뷰 (V2, V3) |
| diary_default_view | ENUM('INLINE','CALENDAR') DEFAULT 'CALENDAR' | 기록 화면 기본 뷰 (V2, V3) |
| share_ledger_with_parents | TINYINT(1) NOT NULL DEFAULT 1 | 자녀의 "부모님께 가계부 공개" 설정(V5, 2026-12 가계부 재설계 S2). 부모 행에서는 의미 없음. 거래 열람 R3(06-auth-design §4-6) 입력값 |
| member_color | VARCHAR(20) NULL | 본인이 고른 구성원 색 팔레트 키(V5). NULL = `MemberColorResolver`가 기본 배정 |
| notify_shared_spend | TINYINT(1) NOT NULL DEFAULT 1 | (S5, V12) 공유 계좌 사용 알림(SHARED_ACCOUNT_SPEND) 수신 여부 |
| notify_min_amount | BIGINT NULL | (S5, V12) 위 알림의 금액 하한(원). NULL = 하한 없음(모두 알림). LIMIT_* 경고는 이 설정과 무관(항상 옴) |
| notify_comments | TINYINT(1) NOT NULL DEFAULT 1 | (S8, V14) 코멘트 알림(COMMENT_ADDED) 수신 여부. 멘션(COMMENT_MENTION)은 이 설정과 무관(항상 옴) |
| notify_daily_brief | TINYINT(1) NOT NULL DEFAULT 1 | (N-4a, V15) 아침 8시 오늘 일정 푸시 수신 여부 |
| daily_brief_sent_on | DATE NULL | (N-4a, V15) 그 사람에게 08:00 작업을 마지막으로 처리한(또는 보낼 일정이 없어 건너뛴) 날짜 — 하루 중복 방지 |
| (+ BaseEntity) | | |

> **단순화 근거**: 부부 2명 규모에선 "배우자 일정 상세/요약" 전역 설정 하나로 충분.
> **확장**: "배우자는 상세, 자녀는 요약" 같은 대상별 차등이 필요해지면
> ViewerPreference(viewer_person_id × target_person_id × detail_level) 테이블 추가.

---

### 3-8. 알림

#### Notification (S5, V12, architecture/35 추가 — BaseEntity 미상속 예외)
> `refresh_token`과 같은 축: soft-delete 대상이지만 `@SoftDelete`(BaseEntity 전용) 대신
> `@SQLRestriction("deleted_at IS NULL")` + 서비스에서 직접 `deleted_at`을 채운다. `created_at`은
> 엔티티가 `Instant.now()`로 채운다(DB 디폴트 없음).

| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| family_id | BIGINT FK→Family | |
| recipient_person_id | BIGINT FK→Person | 받는 사람 |
| type | VARCHAR(40) | `SHARED_ACCOUNT_SPEND`/`LIMIT_NEAR`/`LIMIT_EXCEEDED`/`GRANT_CHANGED`/`TX_EDITED_BY_OWNER`/`TX_DELETED_BY_OWNER`/`COMMENT_ADDED`/`COMMENT_MENTION`(S8, V14) |
| transaction_id | BIGINT NULL | 관련 거래(있으면). 실행 취소 대상 식별에도 쓴다 |
| account_id | BIGINT NULL | 관련 계좌(있으면) |
| payload_json | JSON NULL | `{message, personName, accountName, amount?, limit?, used?, actorPersonId?, detail?, targetType?, targetId?, commentId?}` — 문장은 생성 시점 이름으로 고정 저장. `targetType`/`targetId`/`commentId`는 S8(V14) 코멘트 알림에만 있다 |
| dedupe_key | VARCHAR(100) NULL | `LIMIT_*`만 `"{code}:{grantId}:{YYYY-MM}"`. 취소 시 NULL로 해제 |
| visible_after | DATETIME(6) UTC | 이 시각 이후에만 목록·개수에 보인다(`SHARED_ACCOUNT_SPEND`·`LIMIT_*`는 +10초, `GRANT_CHANGED`는 즉시) |
| read_at | DATETIME(6) NULL | |
| created_at | DATETIME(6) | 엔티티가 직접 채움(디폴트 없음) |
| pushed_at | DATETIME(6) NULL | (N-4a, V15) 발송기가 이 알림을 푸시로 보낸 시각 — NULL이면 아직 안 보냄. 최대 1회만 채운다(실패해도 다시 안 보냄). V15 배포 시 기존 행은 전부 `NOW(6)`으로 채워 배포 직후 한꺼번에 푸시되지 않게 한다 |
| deleted_at | DATETIME(6) NULL | |

> **유니크**: `(recipient_person_id, dedupe_key)` — MySQL은 NULL을 모두 다른 값으로 취급하므로
> dedupe_key가 없는 행(SHARED_ACCOUNT_SPEND·GRANT_CHANGED)은 개수 제한 없이 쌓인다.
> **지연 보이기**: 행은 즉시 생성하지만 `visible_after` 이전엔 어떤 조회 API에도 나타나지 않는다 —
> 그 사이 원인 거래가 삭제(실행 취소)되면 알림을 soft-delete하고 dedupe_key를 비운다(N8). 이미 보인 뒤의
> 삭제는 되돌리지 않는다(원안의 "보이는 시점 재계산"은 스케줄러가 필요해 단순화했다).
> **알림이 저장을 막지 않는다**: `TransactionService`/`AccountGrantService`는 저장 뒤 도메인 이벤트만
> 발행하고, `NotificationListener`가 `AFTER_COMMIT` + `REQUIRES_NEW`에서 알림을 만든다 — 실패해도 거래·
> 공유 저장은 그대로 커밋된다.
> **받는 사람 자격(N9)**: 같은 가족 alive 멤버십 + `UserAccount`가 있으면 `ACTIVE`(계정 없으면 안 만든다).
> 작성자 본인에게는 보내지 않는다.

---

### 3-9. 코멘트

#### Comment (S8, V14, architecture/39 추가)
> `account_grant`(V7)·`collection_member`(V11)와 같은 축: FamilyScopedEntity 상속(BaseEntity 6컬럼 +
> family_id), `@SoftDelete`. **visibility 컬럼이 없다** — 권한은 전부 대상(target)에 위임한다(K1,
> `CommentAccessPolicy`). `target_type`+`target_id`는 다형 참조라 FK가 없다 — 서비스가 대상의 alive·
> family를 검증한다.

| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| family_id | BIGINT FK→Family | |
| target_type | VARCHAR(20) | `EVENT`/`TRANSACTION`/`SCHEDULE`/`DIARY`(enum은 엔티티가 검증. 알림 `type`과 같은 관례로 VARCHAR — 값이 늘 때 ALTER 불필요) |
| target_id | BIGINT | |
| body | VARCHAR(1000) | 앞뒤 공백 제거 후 1~1000자(서비스 검증). 로그에 남기지 않는다 |
| edited_at | DATETIME(6) NULL | 수정 시 채움("수정됨" 표시용) |
| (+ BaseEntity) | | created_by = 작성자 |

> **인덱스**: `(family_id, target_type, target_id, created_at)`(대상별 목록), `(family_id, created_by)`(작성자별).
> **집계**: commentCount는 저장하지 않고 조회 때 대상 id 묶음에 대한 단일 GROUP BY로 구한다(N+1 금지, K13).
> **레이트 리밋**(K6): 같은 작성자가 같은 대상에 60초 안에 10건을 넘기면 422 — DB 카운트로 판정(메모리 상태 없음).

#### CommentMention (S8, V14 — BaseEntity 미상속 예외)
> `notification`(V12)과 같은 축: soft-delete 대상이지만 `@SoftDelete` 대신
> `@SQLRestriction("deleted_at IS NULL")` + 서비스가 직접 `deleted_at`을 채운다. 멘션이 수정으로 빠지면
> 물리 삭제하지 않고 soft-delete, 다시 넣으면 새 행을 만든다(재생성 — `alive_uk`).

| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| comment_id | BIGINT FK→Comment | |
| person_id | BIGINT FK→Person | 멘션된 사람 — 그 코멘트의 대상을 볼 수 있는 사람만 들어간다(K7) |
| created_at | DATETIME(6) | 엔티티가 직접 채움(디폴트 없음) |
| deleted_at | DATETIME(6) NULL | |
| alive_uk | BIGINT STORED | `IF(deleted_at IS NULL, 0, TIMESTAMPDIFF(MICROSECOND,'1970-01-01',deleted_at))` |

> **유니크**: `(comment_id, person_id, alive_uk)` — alive_uk 생성컬럼 방식(프로젝트 규칙 1-3)으로 "같은
> 코멘트에 같은 사람을 중복 멘션(동시에 2번 살아있음) 금지"를 보장하면서, soft-delete 후 재멘션은 허용한다.

---

### 3-10. 푸시 구독

#### PushSubscription (N-4a, V15, architecture/45 추가 — BaseEntity 미상속 예외)
> **기술 테이블이라 soft-delete를 쓰지 않는다** — `refresh_token`과 같은 축이지만, 이 프로젝트의
> "BaseEntity 미상속 예외는 soft-delete 관례를 각자 다르게 따른다" 목록(루트 CLAUDE.md 1-1)에도 없는
> **세 번째 패턴**(물리 삭제 전용)으로 의도적으로 다르게 기록한다. 만료(404/410)되거나 구독을 해제하면
> 행을 그냥 지운다 — 구독 자체는 다시 등록하면 그만인 기기 상태값이라 이력 보존의 의미가 없다.

| 컬럼 | 타입 | 설명 |
|------|------|------|
| id | BIGINT PK | |
| family_id | BIGINT FK→Family | |
| person_id | BIGINT FK→Person | 받는 사람 |
| kind | VARCHAR(10) | `WEB`(브라우저/홈 화면 PWA) / `EXPO`(N-4b, Android APK) |
| endpoint | VARCHAR(1024) | WEB=푸시 서비스 URL, EXPO=Expo 푸시 토큰 |
| endpoint_hash | CHAR(64) UNIQUE | SHA-256 hex(endpoint) — 평문 대신 유니크 판정용. 같은 값이 다시 등록되면(같은 기기, 다른 로그인) family_id/person_id를 덮어쓴다(upsert) |
| p256dh | VARCHAR(255) NULL | WEB 구독 공개키(base64url) — 로그에 남기지 않는다 |
| auth | VARCHAR(255) NULL | WEB 구독 인증 시크릿(base64url) — 로그에 남기지 않는다 |
| user_agent | VARCHAR(255) NULL | 참고용(어느 브라우저/기기인지) |
| created_at / updated_at | DATETIME(6) | 엔티티가 직접 채움(디폴트 없음) |
| last_success_at | DATETIME(6) NULL | 마지막 전송 성공 시각 |
| failure_count | INT NOT NULL DEFAULT 0 | 연속 실패 횟수. 20회 넘으면 그 구독을 지운다. 성공하면 0으로 리셋 |

> **인덱스**: `(family_id, person_id)` — 알림 1건을 받는 사람의 구독 전부를 찾는 주 경로.
> **발송 실패 처리**: 404/410(엔드포인트가 더는 유효하지 않음) → 즉시 삭제. 그 밖의 실패 → `failure_count`
> 만 증가(20회 넘으면 삭제). 다른 가족의 구독으로는 애초에 조회되지 않는다(family_id로 조회).

#### telegram_person_map 제거 (N-4c, V16, architecture/47)
> V1에서 만든 `telegram_person_map`(텔레그램 user id ↔ person 매핑)은 텔레그램 은퇴로 참조 코드가
> 전부 사라져(C-4) `V16__drop_telegram_person_map.sql`에서 `DROP TABLE`했다. 다른 테이블이 FK로
> 참조하지 않아 데이터 정합성 영향 없음. `docs/04-V1__init.sql`의 원본 정의는 이력 사본이라 그대로 둔다.

---

## 4. 주요 인덱스 (초안)

| 테이블 | 인덱스 | 용도 |
|--------|--------|------|
| Transaction | (family_id, occurred_at) | 기간 조회·통계 |
| Transaction | (family_id, category_id) | 카테고리 통계 |
| Transaction | **(family_id, visibility, occurred_at)** | 타임라인(권한 필터 포함) |
| Schedule | (family_id, started_at) | 캘린더 조회 |
| Schedule | **(family_id, visibility, started_at)** | 타임라인(권한 필터 포함) |
| Schedule | **(family_id, start_date)** | 종일 일정 타임라인(started_at NULL일 때) |
| Schedule | (google_event_id) | 동기화 매칭 |
| Diary | (family_id, recorded_at) | 타임라인 |
| Diary | **(family_id, visibility, recorded_at)** | 타임라인(권한 필터 포함) |
| Photo | (family_id, taken_at) | 앨범·타임라인 정렬 |
| Photo | (photo_hash) | 중복 검출 |
| Tag | (family_id, name) | 태그 검색 (V1.5) |
| Notification | (family_id, recipient_person_id, read_at, visible_after) | 목록·개수(S5, V12) |
| TransactionHistory | (family_id, transaction_id, changed_at) | 단건 이력·변경 내역 목록(S6, V13) |
| Comment | (family_id, target_type, target_id, created_at) | 대상별 목록·코멘트 수 집계(S8, V14) |
| Comment | (family_id, created_by) | 작성자별(S8, V14) |
| * 전체 | deleted_at | Soft Delete 필터 |

---

## 5. 확장 시 추가 예정 (지금 미생성, 문만 열어둠)

| 테이블 | 트리거 시점 |
|--------|-------------|
| AccessControl | visibility 프리셋으로 표현 안 되는 커스텀 공개("배우자+첫째만") 필요 시 |
| ViewerPreference | 대상별 표시 수준 차등 필요 시 (PersonSetting 확장) |
| CollectionItem | 한 항목이 여러 Collection 소속 필요 시 (방식 B 전환) |
| ChangeHistory | 변경 이력 상세 추적 강화 시 (간소화 Audit 확장) |
| Attachment | 영수증 PDF·증명서·문서 저장 니즈 구체화 시 (Photo 상위 일반화) |
| ScheduleTag / PhotoTag / CollectionTag | 해당 항목 태그 니즈 발생 시 |
| 가계부 FAMILY visibility | 자녀 로그인(용돈 가계부) 시점 |
| RSVP status | 큰 행사 참석 관리 필요 시 (ScheduleParticipant에 컬럼) |
| 정산 기능(B) | settlement_status 활성화 + settled_at/settlement_account_id, 건별 정산 UI |

---

## 6. 다음 단계
**JPA Entity 설계** — BaseEntity/FamilyScopedEntity 추상클래스, 각 엔티티 매핑, 연관관계 fetch 전략(지연로딩 기본), Soft Delete 적용 방식, 멀티테넌트 필터 → API 명세 → 구현
