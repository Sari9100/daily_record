# 프론트엔드 리뉴얼 — 진행 계획 및 진행 상황

> 작성일: 2026-07-17. `renewal-analysis/current-state.md`(기존 구조 조사) 다음 단계 문서.
> 이 문서는 **왜 이렇게 하기로 했는지(결정 사항)**와 **지금까지 무엇을 끝냈는지 / 무엇이 남았는지**를 추적한다.

---

## 1. 배경 — 왜 리뉴얼하나

`current-state.md` 조사 결과 실제 구현이 설계 문서(`docs/07-frontend-design.md`)와 두 지점에서 어긋나 있었다.

- UI는 gluestack-ui/NativeWind로 "확정"돼 있었지만 실제로는 미도입, 전 화면(20개)이 인라인 `StyleSheet`를 반복 정의(FAB·모달·칩 스타일이 8곳 이상 복붙).
- 일정의 "캘린더·목록", 기록의 "피드/캘린더/앨범 뷰(전환)"이 설계에 있었고 API도 이미 지원(`GET /diaries?view=`)하지만, 프론트가 이를 구현하지 않고 항상 리스트만 렌더링.

사용자 요구사항(논의를 통해 확정):
1. 디자인 시스템이 없는 것이 가장 큰 문제 — UI가 촌스럽고 사용성이 떨어짐.
2. 월간 기록은 달력 기준 표기가 필요 — **인라인/캘린더 둘 다 구현**, 기본 포맷은 **화면별로 설정 가능**해야 함.
3. 기록·일정·가계부를 **묶음(Collection)으로 연결하는 흐름이 더 편리해야** 함.

---

## 2. 확정된 의사결정

| 항목 | 결정 | 근거 |
|---|---|---|
| 디자인 시스템 방식 | **자체 경량 디자인 시스템** (gluestack-ui/NativeWind 대신) | RN 0.85/React 19/New Architecture 호환성 리스크 회피, 기존 코드가 이미 StyleSheet라 전환 비용 최소화 |
| SSOT 처리 | `docs/07-frontend-design.md`의 gluestack-ui "확정" 문구를 자체 시스템으로 갱신 | 설계 문서와 실제 구현이 어긋나면 안 됨(루트 CLAUDE.md 규칙) — 완료 |
| 작업 순서 | **디자인 시스템 먼저 → 화면 전체 교체** | 사용자가 "디자인 시스템 먼저" 명시적으로 선택 |
| 뷰모드 기본값 저장 위치 | **서버(PersonSetting) 영구 저장**, 화면 내 토글은 세션 로컬 | 기기 간 동기화 필요 + 기존 `sharedScheduleDetailLevel` 패턴과 일관성 |
| 캘린더 구현 | **외부 라이브러리 없이 date-fns로 직접 구현** | 이미 date-fns 의존성 보유, 번들 증가 없음, 네이티브/웹 동일 동작 |
| 묶음 연결 개선 범위 | 폼 내 인라인 생성 + 묶음 요약 화면 퀵액션까지만. **타임라인→묶음 이동은 범위 밖**(백엔드 `TimelineItem`에 collectionId 없음) | 백엔드 변경 없이 처리 가능한 범위로 1단계를 제한 |

---

## 3. 1단계 진행 상황 — ✅ 완료

### 3-1. 디자인 토큰 & 프리미티브 컴포넌트
| 파일 | 내용 |
|---|---|
| `frontend/src/constants/theme.ts` | `Colors.light/dark`에 `primary/danger/success/border/textMuted/surfaceMuted/overlay` 등 의미 토큰 추가, `Radius`(sm/md/lg/pill) 신설 |
| `frontend/src/components/ui/*` (신규 11개 + `index.ts`) | `Button`, `Fab`, `Card`, `Chip`, `Badge`, `TextField`, `BottomSheetModal`, `EmptyState`, `SegmentedControl`, `ListRow`, `ScreenHeader` — 전부 `useTheme()`로 라이트/다크 대응 |
| `frontend/src/components/ChipGroup.tsx` | 내부를 `Chip` 프리미티브로 교체(공개 API 동일 유지, 8개 화면 호출부 영향 없음) |

### 3-2. 캘린더 컴포넌트
| 파일 | 내용 |
|---|---|
| `frontend/src/components/calendar/MonthCalendar.tsx` (신규) | date-fns 기반 월간 그리드. `markersByDate`로 날짜별 dot 표시, 월 이동, 날짜 선택 — 순수 프레젠테이션(데이터는 화면이 주입) |

### 3-3. 화면별 기본 뷰(인라인/캘린더) 설정
| 계층 | 파일 | 내용 |
|---|---|---|
| DB | `backend/.../db/migration/V2__person_setting_default_view.sql` (신규) | `person_setting`에 `ledger_default_view`/`schedule_default_view`/`diary_default_view` (VARCHAR, 기본 'INLINE') 3컬럼 추가 |
| Entity | `person/entity/ViewMode.java`(신규 enum), `person/entity/PersonSetting.java` | `INLINE`/`CALENDAR`, lazy-upsert 패턴을 기존 `sharedScheduleDetailLevel`과 동일하게 적용 |
| DTO/서비스 | `PersonSettingResponse`, `UpdatePersonSettingRequest`, `PersonSettingService`, `MeSettingsController` | GET은 행 없으면 기본값(FULL/INLINE×3) 응답, PUT은 4개 필드 전체를 항상 받음(부분 업데이트 아님) |
| 테스트 | `person/service/PersonSettingServiceTest.java`(신규) | lazy 기본값 응답 + upsert 검증 2건 |
| 프론트 API | `frontend/src/api/settings.ts` | `PersonSetting` 타입에 3필드 추가, `useUpdateSettings`가 현재 캐시값 + 변경분(patch)을 합쳐 항상 전체를 PUT |
| 프론트 화면 | `frontend/src/app/settings.tsx` | 기존 공유일정 표시수준 + 화면별 기본 뷰 3개, 총 4개 `SegmentedControl`로 재구성 |
| 프론트 훅 | `frontend/src/hooks/use-view-mode.ts`(신규) | 화면(`ledger`/`schedule`/`diary`) 단위로 서버 기본값을 최초 1회 반영, 이후 토글은 로컬 상태(`[mode, setMode]` 반환) — **아직 실제 화면(가계부/일정/기록)에 연결은 안 함, 2단계에서 사용 예정** |

### 3-4. 묶음(Collection) 연결 UX
| 파일 | 내용 |
|---|---|
| `frontend/src/components/CollectionPicker.tsx` | "+ 새 묶음" 옵션 추가 — 탭하면 `BottomSheetModal`로 이름만 입력해 즉시 생성 후 자동 선택 |
| `frontend/src/app/collection/[id].tsx` | 상단에 "+ 거래 / + 일정 / + 기록" 퀵액션 3개 추가, `router.push({ ..., params: { collectionId } })`로 이동 |
| `frontend/src/app/transaction/new.tsx`, `schedule/new.tsx`, `diary/new.tsx` | `useLocalSearchParams`로 `collectionId`를 읽어 해당 폼의 초기값으로 전달 |
| `frontend/src/components/ScheduleForm.tsx`, `DiaryForm.tsx` | `initial` prop 타입을 `Partial<Schedule>`/`Partial<Diary>`로 완화(신규 작성 시 collectionId만 prefill 가능하도록) |

### 3-5. 설계 문서 갱신 (SSOT 정합성)
- `docs/07-frontend-design.md`: UI 스택 문구를 gluestack-ui → 자체 디자인 시스템으로 교체(2곳)
- `docs/02-db-design.md`, `docs/03-jpa-entity.md`: `person_setting` 신규 3컬럼/필드 반영
- `docs/05-api-spec.md`: `/me/settings` 응답 스키마에 3필드 + "PUT은 전체를 보낸다" 규칙 명시

### 3-6. 검증
- 백엔드: `./gradlew test` 전체 스위트 `BUILD SUCCESSFUL` (신규 `PersonSettingServiceTest` 포함)
- 프론트: `npx tsc --noEmit` 클린, `expo start --web` 번들 정상 컴파일(1925 모듈), 헤드리스 브라우저(Playwright)로 로그인 화면 렌더 확인·콘솔 에러 없음
- **미검증(한계)**: 이 환경엔 로컬 백엔드/DB·로그인 계정이 없어 로그인 이후 화면(설정 화면의 4개 SegmentedControl 실동작, CollectionPicker 새 묶음 생성, 묶음 퀵액션 이동)은 브라우저 클릭으로 확인하지 못함. 로컬 서버 기동 후 실제 클릭 검증 필요.

---

## 4. 2단계 진행 상황 — ✅ 완료 (화면 20개 전체 + 공유 폼 3종 교체)

1단계에서 만든 컴포넌트/설정을 실제 화면에 반영. 원칙대로 **기존 로직(TanStack Query 훅, 폼 검증, API 연동)은 그대로 두고 마크업/스타일만 `components/ui/*`·`components/calendar/*`로 치환**했다 — 데이터 레이어 변경 없음.

| 그룹 | 화면 | 주요 작업 |
|---|---|---|
| 타임라인 | `app/(tabs)/index.tsx` | `Badge`/`EmptyState`/`Fab`로 교체, 항목 탭 시 해당 거래/일정/기록 상세로 이동하도록 개선 |
| 가계부 | `ledger.tsx`, `statistics.tsx`, `accounts.tsx`, `categories.tsx` | `use-view-mode('ledger')` 연결로 인라인↔`MonthCalendar` 토글 실장(월 범위 조회로 변경), CRUD 화면은 `BottomSheetModal`/`ListRow`/`Fab`/`TextField`로 교체, 통계는 `Card`+토큰 색상 |
| 일정 | `schedule.tsx`, `schedule/[id].tsx` | `use-view-mode('schedule')` 연결, 캘린더에서 날짜 선택 시 하단 아젠다 필터링 |
| 기록 | `diary.tsx`, `diary/[id].tsx`, `PhotoSection.tsx` | `use-view-mode('diary')` 연결, `Card` 기반 그리드/캘린더 전환 |
| 공유 폼 | `TransactionForm.tsx`, `ScheduleForm.tsx`, `DiaryForm.tsx` | 로컬 `Field`+`TextInput`+저장/삭제 버튼 반복 정의를 `TextField`/`Button`/`Chip`(다중선택 subject)로 통일 |
| 나머지 | `more.tsx`, `collections.tsx`, `family.tsx`, `integrations.tsx`, `login.tsx`, `(tabs)/_layout.tsx`(사이드바/탭바) | `ListRow`/`Button`/`BottomSheetModal`/`TextField`로 마크업 교체, 로그인 폼은 `Controller`+`TextField` 결합 |

가계부 목록은 기존 "최근 30건" 조회(`page/size`만)에서 **월 단위 `from/to` 조회(size=200)**로 바뀌었다 — 캘린더 뷰가 그 달 전체 데이터를 알아야 마커를 그릴 수 있어서다(일정·기록 화면이 이미 쓰던 패턴과 통일).

### 검증
- `npx tsc --noEmit` 클린 (그룹별로 3회 분할 실행하며 즉시 확인)
- `expo start --web` 번들 정상 컴파일(2069 모듈), 헤드리스 브라우저로 로그인 화면 재확인 — 콘솔 에러 없음, 기존과 픽셀 동일하게 렌더(마크업 교체가 시각적으로 회귀 없음을 방증)
- **미검증(한계)**: 로컬 백엔드/DB·로그인 계정이 없어 인증 이후 전 화면(캘린더 뷰 마커/토글 실동작, 가계부·일정·기록 각 목록, CRUD 모달, 설정 SegmentedControl, 폼 3종)은 브라우저 클릭으로 확인 못함. **로컬 서버 기동 후 최소 한 번 실기기/브라우저로 훑어보는 것을 권장.**

---

## 5. 참고 — 변경 파일 전체 목록 (git status 기준)

**백엔드(신규/수정)**: `PersonSetting.java`, `ViewMode.java`(신규), `PersonSettingResponse.java`, `UpdatePersonSettingRequest.java`, `PersonSettingService.java`, `MeSettingsController.java`, `V2__person_setting_default_view.sql`(신규), `PersonSettingServiceTest.java`(신규)

**프론트 — 신규**: `components/ui/*`(11개+index), `components/calendar/MonthCalendar.tsx`, `hooks/use-view-mode.ts`

**프론트 — 수정(전체 20개 화면 + 공유 컴포넌트)**: `constants/theme.ts`, `components/{ChipGroup,CollectionPicker,TransactionForm,ScheduleForm,DiaryForm,PhotoSection}.tsx`, `api/settings.ts`, `app/(tabs)/{_layout,index,ledger,schedule,diary,more}.tsx`, `app/{accounts,categories,collections,statistics,family,integrations,login,settings}.tsx`, `app/{transaction,schedule,diary}/{new,[id]}.tsx`, `app/collection/[id].tsx`

**문서**: `docs/02-db-design.md`, `docs/03-jpa-entity.md`, `docs/05-api-spec.md`, `docs/07-frontend-design.md`, `renewal-analysis/current-state.md`(기존), `renewal-analysis/renewal-plan-and-progress.md`(이 문서)

> 아직 커밋되지 않은 워킹 디렉토리 변경사항입니다 — git status 기준.

---

## 6. 다음에 볼 만한 것 (남은 개선 여지, 강제 아님)

- 타임라인 항목에서 묶음(Collection)으로 바로 이동하는 기능 — `TimelineItem`에 `collectionId`가 없어 백엔드 `TimelineMapper`/DTO 변경 필요(1단계 문서에서 범위 밖으로 명시했던 항목).
- 가계부 캘린더 뷰의 월 단위 재조회(size=200)가 실제 거래량이 매우 많은 가족에서 충분한지 — 필요시 서버 페이지네이션을 캘린더 모드에도 적용하는 방안 검토.
- 네이티브(iOS/Android) 사진 업로드 미구현 상태는 그대로 — 이번 리뉴얼 범위 밖.

---

## 7. UX-1·UX-2 완료 (2026-12, 반응형 셸·탭 재구성 + 빠른 지출 입력)

> 근거: `architecture/18_execution_spec_ux1_ux2.md`(실행 스펙), `architecture/16_execution_spec_ledger_stage1.md`(S1, 선행), `problems/16_ux1_ux2_round1_verification.md`(재검증). 기준 커밋 `3a3fe76`(S2) 이후 작업.

### 7-1. UX-1 — 반응형 셸·탭 재구성
- 플랫폼 공통 브레이크포인트 4단계(`hooks/use-breakpoint.ts`: `mobile`<640/`tablet`<1024/`desktop`<1280/`wide`) —
  이전엔 `Platform.OS==='web'`로 웹만 고정 220px 사이드바, 네이티브만 하단탭이라 **웹에서 좁은 화면(휴대폰
  브라우저) 대응이 전혀 없었다.** 지금은 `Tabs`(Expo Router) + 커스텀 `tabBar`(`AppTabBar.tsx`) 하나로
  모든 플랫폼을 그리고, `tabBarPosition`만 브레이크포인트로 전환(모바일=하단, 그 외=좌측 레일/사이드바).
- 탭 5개(홈·캘린더·＋·가계부·이벤트)로 재구성, 탭 정의는 `constants/nav.ts` 한 곳. "더보기" 탭은
  아바타 메뉴(`ProfileMenu.tsx`)로 흡수. 일정·기록은 캘린더 탭 안의 세그먼트로 통합(임시 — 레이어 완전
  통합은 UX-6).
- ＋ 빠른 추가 시트(`QuickAddSheet.tsx`)가 탭 화면의 `Fab`을 전부 대체. 옛 라우트(`/schedule`,`/diary`,
  `/more`,`/collections`)는 북마크·StandBy 호환을 위해 남기고 새 위치로 `router.replace`.
- 공통 토큰/컴포넌트: `constants/terms.ts`(용어 사전 — 묶음→이벤트, 개인→나만 보기 등), `Amount.tsx`
  (고정폭 숫자+부호+색), `MemberAvatar.tsx`, `PermissionBadge.tsx`, `Toast.tsx`+`store/toast.ts`(실행
  취소 토스트), `Chip`/`ChipGroup` 확장(`disabled`/`hint`/`leading`).

### 7-2. UX-2 — 빠른 지출 입력
- `TransactionForm.tsx`(단일 폼, 생성/편집 겸용이지만 UX 개선 여지가 컸음) → `TransactionEntry.tsx` +
  `AmountInput`/`DatePill`/`AccountPicker`/`CategoryGrid`/`VisibilitySelector`(`components/ledger/*`)로
  분리 교체. 큰 금액 입력(모바일은 앱 전용 숫자패드, 그 외는 물리 키보드), 날짜 칩(오늘/어제/직접선택),
  계좌 칩(소유자명 표기·최근사용순·사용불가 계좌는 숨기지 않고 흐리게+이유), 카테고리 그리드(최근사용
  상위 6개), 접이식 "더 입력"(공개범위·메모·이벤트·태그)로 재구성.
- 공개범위는 역할별 선택지(부모 3개/자녀 2개+조건부)이고, 선택한 계좌가 **전부** 가족 공용일 때만 기본값이
  "가족 모두"로 자동 전환되며 사용자가 직접 바꾼 뒤에는 자동 전환을 멈춘다. `lib/visibleTo.ts`가 저장 시
  누가 보게 되는지 화면 설명용으로 근사해 보여준다(서버 판정 대체 아님).
- 저장 성공 시 "저장했어요·실행 취소"(5초, `DELETE`) 토스트, 422는 폼 상단 배너 + `reason===
  'ACCOUNT_NOT_USABLE'`이면 계좌 재조회, 그 외(네트워크/5xx)는 입력값 유지 + 재시도 토스트.

### 7-3. 검증
- `npx tsc --noEmit`: 클린.
- `npx expo lint`: 이번 작업으로 새로 생긴 코드 중 `components/ledger/TransactionEntry.tsx`에 기존
  `DiaryForm.tsx`/`ScheduleForm.tsx`와 동일한 패턴(비동기 태그 프리필 `useMemo`+`useEffect`, 그리고 같은
  모양의 계좌/공개범위 기본값 설정 `useEffect`들)이 React Compiler 린트 규칙(`react-hooks/
  preserve-manual-memoization`, `react-hooks/set-state-in-effect`)에 걸린다 — 이 패턴은 리뉴얼 전부터
  폼 3종이 공유하던 것이라, 이번 한 파일만 따로 고치지 않고 **기존 폼들과 함께 다룰 후속 과제**로 남겼다.
  그 외 린트 경고/에러(`standby/*`, `SearchSheet.tsx`, `use-color-scheme.web.ts`, `family.tsx`,
  `api/client.ts`)는 이번 작업과 무관한 기존 상태다.
- `npx expo lint`는 이 저장소에 eslint 설정이 없을 때 최초 실행 시 설정 파일을 자동 생성한다
  (`frontend/eslint.config.js`) — `package.json`/lock 변경은 없지만, 이번 단계에서는 **커밋하지
  않는다**(린트를 정식 도입할지는 별도 결정 사항).
- **폭별(390/800/1100/1400) 브라우저 실동작 확인은 아직 하지 않았다** — 실행 세션·재검증 세션 모두
  브라우저 도구가 없었다. 배포 전 사용자가 직접 확인해야 한다(`problems/16` §1).

### 7-4. 알려진 차이/남은 항목
- 캘린더 탭에서 선택한 날짜가 ＋ 시트의 `?date=` 자동채움으로 연결되지 않음 → UX-6(캘린더 레이어 통합)
  때 연결.
- `/collection/[id]`(이벤트 요약)의 ＋ 시트 "○○에 추가" 3타일 변형은 구현은 됐지만, 그 화면이 탭 그룹
  밖이라 ＋ 자체가 안 보여 현재 도달 불가 → UX-5(이벤트 상세 개편) 때 화면 안 "추가" 버튼으로 연결.
- `docs/07-frontend-design.md` §1(내비게이션)·§4(핵심 UX 흐름)는 이번 구조로 갱신 완료. `frontend/
  CLAUDE.md`도 내비게이션·브레이크포인트·용어 규칙을 반영했다.

### 7-5. 변경 파일 목록 (git status 기준, 프론트엔드만 — 백엔드·MCP·배포 변경 없음)

**신규**: `hooks/use-breakpoint.ts`, `hooks/use-recent-ledger.ts`, `constants/nav.ts`, `constants/
terms.ts`, `lib/{prefs,amount,occurredAt,accountLabel,recentRank,visibleTo}.ts`, `store/{quickAdd,
toast,eventCreate,profileMenu}.ts`, `components/{AppTabBar,QuickAddSheet,EventCreateSheet,
ProfileMenu}.tsx`, `components/ui/{AppHeader,MemberAvatar,PermissionBadge,Toast,Amount}.tsx`,
`components/ledger/{TransactionEntry,EntryContainer,AmountInput,DatePill,AccountPicker,CategoryGrid,
VisibilitySelector}.tsx`, `screens/{ScheduleScreen,DiaryScreen,EventsScreen}.tsx`, `app/(tabs)/
{calendar,events}.tsx`

**수정**: `app/(tabs)/{_layout,index,ledger,schedule,diary,more}.tsx`, `app/_layout.tsx`(Toast 호스트
추가 + Stack 제목 2개 "이벤트 묶음"→"이벤트"/"묶음 요약"→"이벤트 요약" 예외 수정, `AuthGate`·standby
로직은 무변경), `app/collections.tsx`, `app/transaction/{new,[id]}.tsx`, `components/{ChipGroup,
CollectionPicker,ScheduleForm,DiaryForm,DiaryDetail}.tsx`, `components/ui/{Chip,SidePanel,index}.tsx`,
`constants/theme.ts`, `api/{collection,ledger}.ts`, `app/{accounts,statistics,settings}.tsx`,
`frontend/CLAUDE.md`, `docs/07-frontend-design.md`(이 문서)

**삭제**: `components/TransactionForm.tsx`, `components/ui/ScreenHeader.tsx`(사용처 0)

> 아직 커밋되지 않은 워킹 디렉토리 변경사항 기준으로 작성했다 — 실제 커밋은 `architecture/18` §7의
> 4단위(①공통 컴포넌트·토큰·용어 ②반응형 셸·탭·＋ 시트·아바타 메뉴·이벤트 탭 ③빠른 지출 입력 ④문서)로
> 나눠 올라간다.

---

## 8. R-a 완료 (2026-12, 사진 촬영일·크기 EXIF — 백엔드 중심)

> 근거: `architecture/21_execution_spec_ra_photo_taken_at.md`. 기준 커밋 `a151e58`(UX-1.5까지). 이번
> 라운드는 **백엔드 중심 + 프론트 1곳**이라 이 문서의 다른 절(프론트 리뉴얼)과는 성격이 다르지만, 스펙이
> 이 문서에 "R-a 기록"을 남기도록 지정했다.

### 8-1. 무엇을 고쳤나
- 설계는 EXIF 촬영시각인데 구현은 항상 `taken_at`/`width`/`height`가 NULL이었다(프론트가 null을 보내고
  서버가 그대로 저장) — 그래서 `taken_at IS NOT NULL`만 보여주는 타임라인에 사진이 한 장도 안 나왔다.
  이제 서버가 `uploadBinary`에서 바이트를 받은 직후 EXIF를 직접 추출해 **비어 있는 필드만** 채운다
  (`PhotoMetaExtractor`, JDK `ImageIO` + 직접 구현한 EXIF 파서, 새 의존성 없음). 클라이언트가 값을
  보내면(N-3 네이티브 등) 그 값이 우선한다.
- 사진 중복 제거의 기존 결함(F5)을 고쳤다 — 전엔 "가족+해시"만 보고 기존 행을 돌려줘서, **같은 사진을
  다른 기록에 올리면 먼저 쓴 기록에서 떼어지고**, **배우자가 이미 올린 사진을 올리면 업로드가 404로
  실패**했다. 이제 같은 기록·같은 작성자(진짜 재업로드)만 기존 행을 재사용하고, 그 외(다른 기록/다른
  작성자)는 `storage_key`를 공유하는 새 행을 만들어 각자의 기록에 연결한다.
- `complete`가 요청의 null width/height로 서버가 채운 값을 지우던 버그(F6)를 고쳤다 — null이면 건드리지
  않는다.
- 기존 사진(배포 전 업로드분, 실제로는 3장)을 1회성·멱등 `PhotoMetaBackfillRunner`(`ApplicationRunner`)
  로 백필한다. 요청 컨텍스트 없이 돌기 때문에 `FamilyFilterAspect`가 family 필터를 켜지 않아(= 끄는 게
  아니라 "활성화를 생략") 가족 구분 없이 전 가족을 한 번에 스캔한다 — `BootstrapRunner`와 같은 패턴.
  파일을 못 읽는 행은 건너뛰고 경고 로그만 남기며, 앱 기동을 막지 않는다.
- Hermes(텔레그램) 아침 알림이 쓰는 타임라인에서 PHOTO 항목을 뺐다(F4) — 서명된 사진 URL과 제목 없는
  항목이 LLM 대화에 들어가지 않게. 앱 자체의 `/timeline`은 그대로다.
- 프론트는 홈 타임라인의 PHOTO 행 한 곳만 바꿨다 — "(비공개)" 대신 40×40 썸네일 + "사진" 라벨.

### 8-2. 검증
- `./gradlew test`: 158개 중 3건 실패, 전부 `GoogleSyncConflictTest`(`problems/15`에 기록된 기존·무관
  결함). 이번 작업으로 새로 깨진 테스트는 없다.
- `npx tsc --noEmit`: 클린.
- 금지 파일(`build.gradle`, `db/migration/**`, `TimelineMapper.xml`/`TimelineService`, `mcp/`, `deploy/`,
  `docker-compose.yml`, `frontend/package.json`) 전부 diff 0줄 — 새 의존성·스키마 변경·텔레그램 외
  타임라인 변경 없음.
- 리뷰에서 백필 러너의 예외 처리 범위가 파일 로드만 감싸고 `save()` 등은 감싸지 않아, 한 행의 저장
  실패가 배치 전체(트랜잭션 하나)를 롤백시키고 **앱 기동 자체를 막을 수 있는** 틈을 발견해 고쳤다 —
  이제 파일 로드부터 추출·저장까지 행 하나의 처리 전체를 try/catch로 감싼다.

### 8-3. 사용자가 배포 후 확인할 것 (스펙 §4)
1. `docker logs family-os-api`에서 `photo meta backfill: scanned=3 ...` 로그.
2. 홈에서 기존 사진 3장이 "(비공개)"가 아니라 촬영 날짜에 썸네일로 보이는지.
3. 휴대폰 사진을 새 기록에 첨부 → 홈에 촬영 날짜·시각 위치로 나오는지.
4. 같은 사진을 다른 기록에 한 번 더 첨부 → 두 기록 모두에 남는지(F5-a 회귀 확인).
5. 다음 날 08:00 Hermes 알림에 사진 항목·URL이 없는지.

이번 단계에서 화면상 눈에 보이는 변화는 **홈 타임라인에 사진 썸네일 행이 생기는 것뿐**이다(스펙 §4).

---

## 9. R-a.2 완료 (2026-12, 기록 사진을 기록 행에 표시 + 촬영일 표시)

> 근거: `architecture/22_execution_spec_ra2_diary_photo_timeline.md`. 기준 커밋 `3da075b`(R-a 배포·
> 푸시 완료). 사용자 결정(2026-12-07): "둘 다. 대신 사진 날짜 정보를 출력."

### 9-1. 무엇을 고쳤나
- 예전에 찍은 사진을 오늘 기록에 붙이면 홈에서 안 보이던 문제(`problems/18` §8) — 홈이 이번 달만
  조회하는데 사진은 **촬영일**에 놓여서 오늘 날짜 어디에도 안 나왔다. 이제 **기록 행 자체**에 사진 띠
  (최대 4장, 기록 날짜 기준)가 함께 보인다. 사진 행(PHOTO)은 그대로 촬영일에도 남는다 — 같은 사진이
  두 번 보일 수 있는 건 수용한다. 썸네일마다 촬영일을 글자로 표시하고, 촬영일이 없으면 "촬영일 없음"
  이라 쓴다.
- `TimelineResponse.TimelineItem`에 `takenAt`(PHOTO 항목)·`photoCount`·`photos`(DIARY 항목, 최대 4장,
  `takenAt` 오름차순·null은 뒤·동률은 id 오름차순) 세 필드를 추가했다. `TimelineService`가 DIARY 행의
  사진을 `photoRepository.findByDiaryIdInAndFamilyId`로 **한 번에 일괄 로딩**한다(N+1 금지). 권한은
  매퍼가 이미 거른 기록만 돌려주므로 추가 검사가 필요 없다. 사진이 없는 DIARY는 `photoCount=0` +
  `photos=[]`(빈 리스트, null 아님)로 통일했다 — 이 구분은 DTO 주석에 문서화했다.
- Hermes(텔레그램) 경로는 DIARY의 `photos`를 **null**로 지운다(`photoCount`는 유지 — "사진 3장" 같은
  문구에 쓸 수 있게). 서명된 사진 URL이 LLM 대화에 들어가지 않는 R-a 원칙을 그대로 지킨다.
- 프론트: 홈의 DIARY 행에 사진 띠(40×40·반경8·`grid` 바탕, 각 사진 아래 짧은 촬영일 캡션, 4장 넘으면
  `+N`), PHOTO 행 라벨을 "사진 · {촬영일} 촬영"으로, 기록 상세(`PhotoSection.tsx`)의 각 사진 아래에
  촬영일 캡션을 붙였다. 새 `lib/photoDate.ts`(`formatTakenAt`/`formatTakenAtShort`)가 날짜 포맷과
  "촬영일 없음"을 담당한다. 색은 전부 토큰(`theme.*`)만 썼다.

### 9-2. 검증
- `./gradlew test`: 163개 중 3건 실패, 전부 기존 `GoogleSyncConflictTest`(무관). 새로 깨진 테스트 없음.
- `npx tsc --noEmit`: 클린.
- 금지 파일(매퍼·`TimelineRow.java`·`build.gradle`·`db/migration/**`·`package.json`) 전부 diff 0줄.
- 리뷰: 일괄 로딩이 정확히 1회인지, 정렬(`nulls last`+id 타이브레이크)이 실제로 뒤섞인 입력에서
  동작하는지, `photoCount`가 캡 전 전체 개수인지, 텔레그램 경로가 `null`(빈 리스트가 아니라)을 쓰는지,
  프론트에 새 하드코딩 색이 없는지를 코드로 직접 추적해 확인 — 전부 통과, 발견된 실제 결함 없음.

### 9-3. 사용자가 배포 후 확인할 것 (스펙 §5)
1. 예전 사진을 첨부한 오늘 기록이 홈 오늘 날짜에서 썸네일+촬영일과 함께 보이는지.
2. 기록 상세에서 사진 아래 촬영일 — 예전 날짜면 EXIF 추출 정상, "촬영일 없음"이면 원본에 EXIF가 없음.
3. 이번 달에 찍은 사진은 촬영일 위치에도 "사진 · yyyy.MM.dd 촬영" 행으로 보이는지(중복 표시는 의도).
4. 다음 날 08:00 Hermes 알림에 사진 URL이 없는지.

---

## 10. C-1~C-3 완료 (2026-12, 앱 ↔ Hermes 직접 연결 — 구성원별 프로필)

> 근거: `architecture/23_execution_spec_c_assistant_direct.md`. 기준 커밋 `04f539d`(R-a.2 배포 완료).
> 사용자 결정(2026-12-06): "구성원별 프로필 방식, 변경 후 문제없으면 텔레그램 제거." C-0(호스트)도
> 같은 세션에서 사용자 승인 하에 함께 진행했다(비밀값은 화면·보고·커밋 어디에도 남기지 않음).

### 10-1. 무엇을 고쳤나
- **C-0(호스트, 저장소 밖)**: 부모 2명(person 1·2) 각각 `fos-p{personId}` Hermes 프로필을 `ledger`에서
  클론하고, 텔레그램 키를 빼고 `API_SERVER_*`/`FAMILYOS_AGENT_TOKEN`을 채웠다. `family-os` 스킬은
  `~/.hermes/shared-skills/family-os/`로 한 벌만 공유하도록 옮기고 각 프로필의 clone 복사본은 지웠다.
  launchd에 `ai.hermes.gateway-fos-p1`/`-fos-p2`를 새로 등록·기동했고, 호스트·컨테이너 양쪽에서
  `/health` 200을 확인했다(`host.docker.internal`이 127.0.0.1 바인딩 호스트 포트에도 닿는다 — 실측
  확인, `0.0.0.0` 폴백 불필요).
- **C-1(신원)**: `AgentIdentityResolver`(신규 `com.familyos.assistant`) — `X-Agent-Token` 상수시간
  비교, 기동 시 중복 토큰·존재하지 않는 person-id는 경고 후 무시. `AgentTokenFilter` +
  `TelegramActorResolver`(신규, `integration/telegram/security`)가 "토큰 있으면 그것만, 없으면
  telegramUserId, 둘 다 없으면 400" 우선순위를 담당 — 서비스 토큰 검증(`HermesServiceTokenFilter`)은
  그대로 먼저 적용되고 대체되지 않는다. `family-os-mcp`도 `X-Agent-Token`/`X-Telegram-User-Id` 양쪽을
  지원(토큰 우선, 도구 스키마는 무변경). `docker-compose.yml`은 mcp ports 한 줄만
  `127.0.0.1:8088:3000`으로 좁혔다(인증 없는 MCP가 LAN에 열려 있던 문제, §3 발견 C2).
- **C-2(채팅 API)**: `V6__assistant.sql`(assistant_conversation/assistant_message, soft delete 없음 —
  삭제 API 자체가 없어서). `AssistantService`가 USER 메시지 저장 → 사람별 동시 1건 잠금(409
  `ASSISTANT_BUSY`/`ASSISTANT_NOT_CONFIGURED`) → `HermesChatClient`(신규, JDK `HttpClient`+
  `ofLines()`, 새 의존성 없음)로 Hermes `/v1/chat/completions`(stream)를 호출·중계 → 세션id 저장·재전송
  → 완료/오류/타임아웃(5분)/연결끊김 각각 DONE/ERROR/INTERRUPTED로 저장. SSE 응답에 `X-Accel-Buffering:
  no`+15초 `: ping` 하트비트(nginx 설정은 안 바꿈). 모든 조회에 `person_id = 로그인 사람` 조건 — 부모
  권한으로도 배우자 대화를 못 본다.
- **C-3(프론트)**: `app/assistant.tsx`(탭 밖 Stack, "Hermes 비서") + `lib/sse.ts`(fetch+ReadableStream,
  웹 전용) + `api/assistant.ts`. 아바타 메뉴에 `available`일 때만 "Hermes 비서" 행 추가. StandBy
  `HermesChatWidget`은 새 훅 `useHermesChatWidget`이 `available` 여부로 새 경로(폴링 없음)/기존
  텔레그램 폴링(C-4 전 호환)을 가른다 — 위젯 겉모양은 그대로.
- 기존 `/me/telegram/send`·`/messages`(StandBy 텔레그램 발신 위젯)와 C1 임시 owner 제한은 그대로 둔다
  (C-4에서 제거). `telegram_person_map`/연결 UI도 그대로.

### 10-2. 검증
- `./gradlew test`: 195개 중 3건 실패, 전부 기존 `GoogleSyncConflictTest`(무관). 새로 깨진 테스트 없음.
  신규: `AgentIdentityResolverTest`·`AgentTokenFilterTest`·`TelegramActorResolverTest`·
  `HermesServiceTokenFilterTest`·`HermesChatClientTest`(JDK `HttpServer`로 Hermes를 대신)·
  `AssistantServiceTest`.
- `npx tsc --noEmit`(frontend)·`npx tsc --noEmit`(mcp): 둘 다 클린.
- 금지 파일(§6: `build.gradle`/`package.json`(+lock)/`telegram-sender/`/`hermesChat.ts` 삭제/그 밖의
  compose/nginx/린트) 전부 diff 0줄 — compose는 mcp ports 한 줄만.
- 실제 배포 컨테이너(api·mcp·web 재빌드·재기동)로 라이브 확인: 서비스 토큰 미설정/에이전트 토큰 위조·
  미제공·올바름 각각 401/401/400/200, MCP 양쪽 신원 모드 200, 호스트 LAN 바인딩이
  `127.0.0.1:8088`로 좁혀졌는지(`docker port`) 확인. 실제 로그인 계정(JWT)으로 `/me/assistant/chat`
  까지의 완전한 생방송 왕복은 **못 했다** — 가진 부트스트랩 자격증명이 현재 DB 계정과 안 맞아
  로그인이 안 됐고, 추측/재설정은 사용자 데이터를 건드리는 일이라 하지 않았다. 이 부분은 §8 사용자
  확인에서 실제 로그인으로 직접 봐야 한다.

### 10-3. 사용자가 배포 후 확인할 것 (스펙 §8)
1. 텔레그램(ledger)으로 "오늘 지출 알려줘" → 그대로 동작(MCP 포트 변경 회귀 확인).
2. 앱 채팅 → 아바타 메뉴 → Hermes 비서 → 질문 → 글자가 이어지며 답이 나오고 본인 계좌 기준인지.
3. 배우자 계정으로 같은 질문 → 배우자 기준으로 답하고, 서로의 대화 목록이 안 보이는지.
4. "그럼 지난달은?" → 앞 대화를 이어받는지. 새 대화 버튼 이후엔 안 이어지는지.
5. "커피 4500원 신한카드로" → 가계부에 **말한 사람 이름으로** 기록되는지.
6. StandBy 위젯이 새 경로로 즉시 갱신되는지(폴링 지연 없음).
7. 다른 기기에서 `http://<맥미니 IP>:8088/mcp` 연결 거부되는지.

이 7개가 통과하면 C-4(텔레그램 제거) 스펙을 쓴다.

## 11. S3 완료 (2026-12, 계좌 공유(grant) + 레거시 L1 제거)

> 근거: `architecture/25_execution_spec_ledger_stage3_grant.md`. 상위 문서 `architecture/15` §3·§6,
> 개선 검토 `11` §3·§7·§10(§0이 다른 점을 우선). 기준 커밋 `70f7b04`(B2 배포 완료).
> 사용자 사전 승인: 운영 DB SELECT(§1 Q3·Q3-b) 실행, 스킬 파일 적용.

### 11-1. 무엇을 고쳤나
- **백엔드**: `account_grant` 테이블(V7, BaseEntity+`alive_uk`) — 소유자가 다른 가족 구성원에게 `canSpend`/
  `canViewAll`/`monthlyLimit`을 명시적으로 내준다. `transaction.visible_to_grantees`(V8, 기본 false) — PRIVATE
  거래를 `canViewAll` 보유자에게도 전체 공개할지 작성자가 직접 정한다. `V9`는 과거 L1(부모가 다른 부모 소유의
  `PARENTS`/`FAMILY` 개인 계좌를 암묵적으로 보던 규칙)이 적용되던 계좌만 1회성 `INSERT…SELECT`로 grant 행으로
  변환(`canSpend=1, canViewAll=0` — 열람 범위 확장 없음).
  `LedgerAccessPolicy`가 grant 인지(`ViewerContext.grantsByAccount`)하도록 재작성 — L1 암묵 규칙(`isLegacyShared`)은
  제거. G2(비대칭): grant 없어도 부모는 다른 부모 계좌로 **입금**은 가능, 지출·열람만 grant로 통제.
  `AccountGrantService`/`AccountGrantController`로 `PUT`/`DELETE /accounts/{id}/grants/{personId}` 추가.
  마스킹(타인 PRIVATE 거래, `visibleToGrantees=false`)은 `TransactionRow`(id·occurredAt만)로만 조회하고 **JPA로
  엔티티를 로딩하지 않는다** — 날짜 외 필터(type/categoryId/collectionId/scope/q/view)가 걸리면 마스킹 행은 결과에서
  완전히 제외된다(통계·타임라인·묶음요약은 항상 제외).
- **프론트**: `domain/ledger.ts`(`relation: GRANTEE`, `masked`/`visibleToGrantees`, `grants`/`myGrant`),
  `app/accounts.tsx`(공개 범위 칩 제거, "공유" 구역에서 구성원별 [지출 허용]/[내역 전체 보기] 토글),
  `app/(tabs)/ledger.tsx`(마스킹 행 — 자물쇠 아이콘+"비공개"+`•••`, 누를 수도 선택할 수도 없음),
  `app/transaction/[id].tsx`(마스킹이면 수정·삭제 불가 안내만).
- **Hermes 스킬**(저장소 밖, §3.6): 두 SKILL.md 사본에 "공유받은 계좌"(`GRANTEE`) 용어, 마스킹 검색결과 안내,
  배우자 계좌 수입/이체출금 시 `ACCOUNT_NOT_USABLE` 안내 추가 — 10-deploy-hermes-integration.md §9 참조.

### 11-2. 검증
- `./gradlew test`: 225개 중 3건 실패, 전부 기존 `GoogleSyncConflictTest`(무관, S3 이전부터 존재). 새로 깨진
  테스트 없음. 신규: `AccountGrantServiceTest`, `GrantAccessIntegrationTest`(실 MySQL, R4/마스킹/필터제외/
  통계제외 7건), `V9MigrationTest`(실 MySQL, Flyway Java API로 V8→fixture 삽입→V9 적용 순서 제어, L1 대상 2건·
  비대상 4건이 섞인 데이터에서 grant 행 2건만 정확히 생성됨을 확인 — §6-5).
- `npx tsc --noEmit`(frontend): 클린.
- 금지 파일(§5: `integration/telegram/**`, `mcp/`, `assistant/`, compose/deploy/nginx, 의존성) 전부 diff
  0줄. `LEGACY_SHARED`/`isLegacyShared` 잔재 grep 0건.
- 독립 리뷰 에이전트 1회(§9.2 체크리스트: 금지 파일/마스킹 SQL·필터 누설/`viewAllAccountIds` 전체 호출부/
  grant API 404·422/V7~V9 컨벤션/프론트 토큰색만) — FAIL 없음, CONCERN 2건(둘 다 경미 — `AccountGrantService.
  delete()`가 `assertGrantableAccount`를 다시 타지 않는 점은 `put()`이 애초에 막아서 무해, `integrationTest`
  전반의 `TelegramActorResolver` 관련 실패는 S3 이전부터 있던 무관한 선행 결함으로 확인·우회 처리됨).
- 운영 DB 사전 점검(§1, 사용자 승인 후 SELECT만 실행): **Q3 = 0건**(L1 대상 계좌 없음), **Q3-b = 0건**(해당
  패턴의 90일 사용 없음) — V9가 운영 데이터에서 grant를 전혀 만들지 않음을 배포 전에 확인.

### 11-3. 사용자가 배포 후 확인할 것 (스펙 §8)
1. 계좌 화면에서 배우자 계좌가 "공유받음(지출 가능)"으로, 내 계좌에는 "공유 중: 배우자"로 보이는지(이전에
   공개 범위가 '부모님'·'가족'이었던 계좌).
2. 배우자 계좌로 지출 입력 → 되고, 수입 입력 → 흐리게 비활성 + 이유 표시.
3. 내 계좌에서 배우자 계좌로 이체(G2) → 됨.
4. 공유 구역에서 배우자의 [내역 전체 보기]를 켜면, 배우자 계정 가계부 목록에 내 '나만 보기' 거래가 🔒
   비공개 행으로(금액 미노출), 통계·홈에는 안 나오는지. 다시 끄면 사라지는지.
5. [지출 허용]을 끄면 배우자 계정에서 그 계좌로 지출이 막히는지(흐림+이유). 다시 켜면 되는지.
6. 앱 비서에게 "아내/남편 카드로 커피 3000원" → 기록되는지. 검색 결과에 비공개 행이 있으면 "비공개 N건"
   으로만 말하는지.

## 12. UX-3 완료 (2026-12, 가계부 내역·통계·데스크톱 3단 + 설정 공개(F2·F4))

> 근거: `architecture/26_execution_spec_ux3_ledger_screens.md`. 기준 커밋 `19fad5c`(S3 B1 배포 완료).
> 목업 값은 `개선 검토/mockup/{index.html,desktop.html,style.css}`의 지정 행을 직접 확인해 반영했다.

### 12-1. 무엇을 고쳤나
- **공통 부품**: `constants/theme.ts`에 `barContext` 토큰 추가. `components/AppTabBar.tsx`(D-1) — 모바일
  하단 탭의 활성 바탕(`primarySurface`)을 없애고 글자색·굵기만으로 표시(레일·사이드바는 그대로).
  `lib/josa.ts`(신규) — 이름 끝 글자 받침 여부로 "이"/"가" 조사를 고른다. `components/ledger/TxRow.tsx`
  (신규) — 거래 행을 `ledger.tsx`의 `Row`에서 분리하고 모양을 목업 D1에 맞게 바꿨다: 아이콘 상자가 왼쪽,
  제목은 메모 우선(기존엔 카테고리 우선), 아랫줄은 작성자(아바타+조사+"사용")·계좌 태그(null=비공개,
  가족공용이면 "· 공용")·나만/공유보임 태그, 금액은 부호(`-`/`+`)+색으로 구분하고 "원"을 뗐다. 시각은
  행에서 빼고(날짜는 섹션 머리), 마스킹 행은 테두리만 있는 아이콘 상자+"비공개"+"•••"로 다시 그렸다.
- **거래 상세 분리**: `components/ledger/TransactionDetailBody.tsx`(신규) — `app/transaction/[id].tsx`의
  로딩·오류·마스킹·읽기전용·수정 분기를 그대로 옮기고, 읽기전용 분기 맨 위에 G1 요약 카드(제목·날짜·
  카테고리·금액·작성자/계좌/공개범위 태그)를 추가했다. 저장 후 닫을지는 명시적 `keepOpenOnSave` prop으로
  받는다(가계부 데스크톱 2단만 켠다) — breakpoint로 추측하지 않는다. 처음엔 breakpoint로 분기했다가 리뷰
  에이전트가 홈·이벤트 화면에서 넓은 화면으로 이 라우트에 들어오면 저장 후 안 닫히는 회귀를 찾아내
  (§12-6) prop 방식으로 고쳤다. 라우트(모바일·태블릿·그 밖의 모든 진입)는 기존처럼 닫힌다. 삭제는 항상
  닫힌다.
- **빠른 입력 D-2**: `EntryContainer`에 `hideHeader`, `TransactionEntry`에 `onClose` 추가 — 모바일 시트에서
  유형 세그먼트 줄에 ✕(좌)+빈칸 40(우)을 올리고 시트 자체 머리줄은 숨긴다. `transaction/new.tsx`만 사용,
  수정(`[id]`)은 그대로.
- **통계·계좌 분리**: `components/ledger/StatisticsView.tsx`(신규, `month` prop) — 지출 큰 숫자, 카테고리
  순위 막대(파랑 한 색, 지출만, 내림차순, 막대 누르면 내역 세그먼트+카테고리 필터), 최근 6개월 막대
  (선택 월만 `primary`, 나머지 `barContext`, 웹 호버 툴팁), "표로 보기"(카테고리/월 표). 기간 칩·공개범위
  칩·수입 카테고리는 없앤다(X3). `components/ledger/AccountsView.tsx`(신규) — `accounts.tsx` 본문을 그대로
  옮기고 "카테고리 관리 ›" 줄과 "＋ 계좌 추가" 버튼을 목록 위에 추가했다(FAB 대신 — §12-4 참조). 두 라우트
  (`/statistics`, `/accounts`)는 각각 이 컴포넌트를 그대로 렌더해 기존 링크를 보존한다.
- **가계부 탭**(`app/(tabs)/ledger.tsx` 전면 재작성): 앱 바의 통계·계좌·카테고리·선택 텍스트 링크를 없애고
  `[내역·통계·계좌]` 세그먼트로 교체(데스크톱은 앱 바 줄 안 제목 오른쪽 240/220폭, 그 외는 아래 줄 전체
  폭). 세그먼트 아래 월 줄은 `MonthNav`를 재사용하지 않고 화면에서 직접 그렸다(모바일 "11월"/데스크톱
  "2026년 11월" 라벨 차이, 계좌 세그먼트에서는 숨김). 내역 세그먼트: 월 합계 카드 2장(지출/수입, 보기 칩과
  무관하게 `useStatistics`로 별도 조회), 보기 칩(전체/내 거래/내 계좌 + 구성원 칩 1개로 통합, 눌러서 목록
  시트로 구성원 선택), 카테고리 필터 칩(통계에서 넘어오면 "식비 ✕"), 날짜별 묶음(오늘/어제·날짜/날짜, 그날
  **지출만**의 합계 — 마스킹·수입·이체 제외, X6) — `SectionList` 대신 날짜그룹 배열을 `FlatList`로 그려
  그룹마다 카드형 박스+구분선을 직접 통제했다. 정렬·캘린더보기·선택모드 아이콘은 월 줄 오른쪽으로
  옮겼다(X1·X2, 목업엔 없지만 유지 결정).
- **데스크톱 2단**(G1·G6, `desktop`·`wide`에서만, 내역 세그먼트에서만): 목록 칸(flex 1) + 상세 칸(wide 400
  / desktop 340, 스펙이 목업의 380을 명시적으로 덮어씀). 행을 누르면 라우트 이동 대신 `selectedId`를
  바꾸고, 선택한 행은 `primarySurface`로 강조. 월·보기칩·카테고리 필터가 바뀌어 선택한 거래가 목록에서
  사라지면 선택을 해제한다(`useEffect`). 태블릿·모바일은 그대로 `/transaction/[id]` 라우트.
- **설정 F2·F4**(`app/settings.tsx`의 `ShareLedgerSection`, 자녀만): 카드(현재 상태 문구+토글, "꺼도 보이는
  것" 목록, "부모님에게 이렇게 보여요 ▸") + 미리보기 카드(`useTransactions({view:'WRITTEN_BY_ME',size:1})`
  첫 거래를 `TxRow`로 `myPersonId=-1`(부모 아닌 값)을 넘겨 "{이름}{조사} 사용"이 보이게 그리고, 공개 중이
  아니면 `visibleTo()`로 실제 노출 여부를 판정해 안 보이면 안내 문구로 대체). 토글을 켬→끔으로 바꿀 때만
  `confirmAsync`(F4 문구, 라벨 "끄기") — 취소하면 토글 유지.

### 12-2. 실행 세션이 고른 것(§2.5 FAB)
- 계좌 세그먼트는 **FAB 대신 "＋ 계좌 추가" `Button variant="outline"`**을 목록 맨 위(카테고리 관리 줄
  아래)에 뒀다. `frontend/CLAUDE.md`가 이미 "탭 화면에 Fab 새로 달지 않는다(전역 ＋ 시트가 대신)"를 금지
  목록에 못박아 뒀고, 계좌 내용이 이제 가계부 탭 세그먼트 안으로 들어오면서 기존 `Fab`(우하단 고정)이
  AppTabBar의 전역 ＋ 와 같은 하단 영역에서 겹치게 되기 때문이다.

### 12-3. 데이터가 아직 없어서 이번에 빠진 목업 요소 (스펙 표 그대로, 다음 단계에서 채움)

| 목업 요소 | 필요한 단계 | 이번 처리 |
|---|---|---|
| "지출 · 내 계좌 기준", "가족 공용 계좌 지출 ○원은 합계에 넣지 않았어요" | S4(`basis`, `familyAccountSpending`) | 카드 제목은 "지출"만 쓴다. 안내 줄은 그리지 않는다 |
| D3 기준 토글(내 계좌 / 내가 쓴 것), "구성원: 나 ▾", **누가 썼나** 분할 막대 | S4(`byActor`) | 그리지 않는다 |
| G1 세 번째 카드 "자녀 사용(내 계좌)" | S4 | 카드 2장만 쓴다 |
| 행의 "✎ 내가 수정함" 배지, 상세의 변경 내역 탭 | S6 | 없음 |
| 행의 "💬 N", 상세의 코멘트 탭·입력창 | S8 | 없음 |
| 앱 바 🔔 | S5 | 숨김 유지(19 §5) |
| 데스크톱 행 마우스오버 동작(코멘트/이벤트 연결/삭제) | S8·UX-9 | 없음. "선택" 모드로 이벤트 연결은 그대로 된다 |

### 12-4. 검증
- `npx tsc --noEmit`(frontend): 클린.
- 백엔드 변경 없음 — `./gradlew test` 생략(스펙 §6-2). 기존 `GoogleSyncConflictTest` 3건은 이 작업과 무관.
- 코드로 직접 확인: 마스킹 행은 일 합계(X6)·월 카드(`useStatistics` 별도 조회) 계산에 들어가지 않음.
  데스크톱 2단 분기는 `useBreakpoint()`가 `desktop`/`wide`일 때만 켜짐. `/statistics`·`/accounts`·
  `/transaction/[id]` 라우트는 각각 분리된 뷰/본문 컴포넌트를 그대로 렌더해 동작이 유지됨.
- 허용 파일(§5) 밖 변경 없음 — `components/ui/*` 기존 컴포넌트 동작 변경 없음(추가 prop 없이 화면에서
  해결), `components/calendar/*`·`api/*`(새 훅 없음, 기존 `useTransactions`/`useStatistics`/`useAccounts`/
  `useSettings`만 사용)·`backend/**`·`mcp/**`·compose·`~/.hermes/**` 전부 diff 0줄.

### 12-5. 사용자가 배포 후 확인할 것 (스펙 §7, 모바일 390 + 데스크톱 1400/1100, 라이트·다크)
1. D1: 세그먼트·월 줄·카드 2장·날짜 묶음과 그날 지출 합계·행 모양(아이콘 상자, "○○이 사용", 계좌 태그,
   금액 부호·색).
2. D3: [통계] → 큰 지출 숫자, 파랑 순위 막대, 6개월 막대(이번 달만 파랑), "표로 보기". 막대를 누르면
   내역으로 가서 "식비 ✕" 필터가 걸리는지.
3. 계좌: [계좌] → 기존 계좌 목록, "카테고리 관리 ›"와 공유 토글이 그대로 동작하는지.
4. G1·G6: 데스크톱 1400/1100에서 행을 누르면 오른쪽 칸에 상세가 열리고 목록이 가려지지 않는지. 내 거래는
   그 자리에서 바로 수정되는지. ✕를 누르면 빈 상태로 돌아가는지.
5. D-1: 모바일 하단 탭 활성 탭에 파랑 바탕이 없고 글자색·굵기만 바뀌는지.
6. D-2: ＋ → 지출에서 ✕가 세그먼트와 같은 줄에 있는지.
7. F2·F4는 자녀 계정이 없어 생략(코드 확인만 완료).
달라 보이는 곳은 스크린샷으로 전달 시 UX-3 라운드 2에 반영한다.

### 12-6. 독립 리뷰 결과(§8.2)
리뷰 에이전트 1회 — 12개 항목 중 11개 PASS, 1개 FAIL. **FAIL(수정 완료)**: `TransactionDetailBody`가
`useBreakpoint()`만으로 "저장 후 닫을지"를 판단해서, 가계부 탭이 아니라 홈·이벤트 화면에서
`/transaction/[id]` 라우트로 들어와도 화면 폭이 넓으면(`desktop`/`wide`) 저장 후 안 닫히는 회귀였다(두
화면 다 breakpoint와 무관하게 이 라우트를 직접 push한다). 명시적 `keepOpenOnSave` prop(기본 false)으로
바꿔 가계부 데스크톱 2단만 켜고, 라우트는 항상 기존처럼 닫히게 고쳤다. 나머지 11개(허용 파일 범위,
TxRow 규칙, 일 합계, 월 카드 독립성, 통계 막대 규칙, 데스크톱 분기, `/statistics`·`/accounts` 라우트,
F2·F4, D-1·D-2, 죽은 코드 없음, tsc)는 전부 PASS.

## 13. S4 완료 (2026-12, 가계부 통계 기준(basis)·누가 썼나·가족 공용 줄)

> 근거: `architecture/27_execution_spec_ledger_stage4_stats_basis.md`. 기준 커밋 `ea037d7`(UX-3 종결).
> 범위 밖(S4-H, C-4 뒤로 미룸): Hermes/MCP `ledger_stats`에 basis 추가.

### 13-1. 무엇을 고쳤나
- **V10**: `person_setting.stats_default_basis VARCHAR(20) NULL` — NULL은 역할 기본값(부모
  `ACCOUNT_OWNER`, 자녀 `ACTOR`). `person_setting` 행은 PUT 최초 호출 때만 생기므로(Y2), 생성 시점에
  기본값을 못 넣는다 — 그래서 NOT NULL 대신 NULL+해석 방식으로 간다.
- **설정**: `StatsBasis`(신규 enum) 추가. `PersonSettingService.resolveStatsBasis(personId)`(공개 메서드,
  저장값 있으면 그 값·없으면 역할 조회) — `getMySettings`/`updateMySettings`/`changeMemberColor` 모두 이걸
  거쳐 응답의 `statsDefaultBasis`를 **항상 해석된 값**으로 채운다. `UpdatePersonSettingRequest`는 null이면
  기존 값을 유지한다(`shareLedgerWithParents`와 같은 방식, Y2).
- **통계**(`TransactionStatisticsMapper`): `baseFilter`에 basis 조건 추가 — `ACCOUNT_OWNER`는 목록
  `MY_ACCOUNTS`와 **같은 식**(출금/입금 계좌 소유자=subjectId, Y3), `ACTOR`는 `created_by=subjectId`.
  `selectTotals`에 `ownSpending`/`spentByOthers` 컬럼 추가(basis 없으면 서비스가 null로 덮음).
  `selectFamilyAccountSpending`(신규) — EXPENSE·출금계좌 FAMILY 합, **basis·구성원과 무관**(Y4, 항상 같은
  값). `selectByActor`(신규) — basis 집합의 EXPENSE를 작성자로 묶음, basis 없으면 서비스가 호출 안 함.
  열람 조각(`LedgerAccessFragments.txVisible`)은 그대로 — 모든 새 select가 그 조각만 쓰므로 마스킹 행은
  자동 제외. `TransactionStatisticsService.statistics(from,to,scope)` 3인자는 시그니처 그대로 두고
  내부에서 `statistics(...,null,null)`에 위임(Y1, `TelegramService`가 쓰는 레거시 경로 — `integration/telegram`
  무변경). 새 5인자 오버로드가 basis 검증(422)·구성원 resolve(Y5, 목록 `view=MEMBER`와 같은 메시지)를 한다.
- **목록 보기 2개 추가**(`TransactionService.parseView`, `TransactionQueryMapper.xml`): `FAMILY_ACCOUNTS`
  (누구나), `MEMBER_ACCOUNTS`(부모만, `MEMBER`와 같은 검증) — 통계 막대를 눌러 내역으로 이동할 때 쓴다.
- **프론트**: `domain/ledger.ts`에 `StatsBasis`·`ActorStat`·`Statistics` 새 필드. `StatisticsView.tsx` —
  지출 카드 제목이 대상(나/구성원)×기준 표를 따르고, "누가 썼나" 분할 막대(구성원 2명 이상일 때만, 색은
  `MemberPalette`, 10% 미만은 칸 안 글자 생략, 웹 호버 툴팁, 접근성 라벨)와 "표로 보기"의 누가/금액/비율
  행을 추가했다. `app/(tabs)/ledger.tsx` — `basis` 로컬 상태(처음 값은 설정, 도착 전엔 카드에 "—"), 내역
  카드 제목에 기준 붙이고 공용 계좌 안내 줄(누르면 `FAMILY_ACCOUNTS`) 추가, 데스크톱 3번째 카드("다른 사람
  사용"), 통계 세그먼트에 기준 토글+구성원 칩(맨 위 "나" 포함), 통계 막대→내역 이동 시 대상×기준에 따라
  `MY_ACCOUNTS`/`WRITTEN_BY_ME`/`MEMBER_ACCOUNTS:X`/`MEMBER:X`로 매핑(§5.2 표). `app/settings.tsx` — "기본
  보기" 묶음 아래에 "통계 기본 기준" 토글 1개(저장 뒤 가계부 탭의 로컬 `basis`는 안 바꿈, Y7).

### 13-2. 검증
- `./gradlew test`: 232개 중 3건 실패, 전부 기존 `GoogleSyncConflictTest`(무관). 새로 깨진 테스트 없음.
  신규/수정: `PersonSettingServiceTest`(역할 기본값·null유지 5건 추가), `StatisticsBasisIntegrationTest`
  (신규, 실 MySQL, §6의 9건 전부 통과 — 공유계좌 소유자/작성자 분리, 공용계좌 제외, 마스킹 행 완전 배제,
  공개 끈 자녀 memberId 조회, 자녀가 부모 memberId 선택 시 422, 레거시 호환, basis 검증 422, 목록
  FAMILY_ACCOUNTS·MEMBER_ACCOUNTS, 설정 역할기본값·유지). `MyBatisFamilyIdConventionTest`는 새 매퍼 파일을
  추가하지 않아(기존 2개 XML에 select만 추가) 그대로 통과.
  `./gradlew integrationTest` 전체 실행 시 `TransactionQueryMapperIntegrationTest`·`TagRepositoryIntegrationTest`·
  `MyBatisMapperIntegrationTest`가 여전히 실패하는데, 이는 S3부터 알려진 `TelegramActorResolver`/
  `webEnvironment=NONE` 선행 결함(이번 작업과 무관)이고 `StatisticsBasisIntegrationTest`는 `GrantAccessIntegrationTest`와
  같은 방식(`webEnvironment=MOCK`)으로 우회해 단독 실행 시 9/9 통과한다.
- `npx tsc --noEmit`(frontend): 클린.
- 허용 파일(§7) 밖 변경 없음 — `LedgerAccessFragments.xml`·`integration/**`·`mcp/**`·`~/.hermes/**`·
  `components/ui/*`·`components/calendar/*`·`docker-compose.yml`·`package.json`·홈 화면 전부 diff 0줄.

### 13-3. 사용자가 배포 후 확인할 것 (스펙 §10)
1. 설정 → 통계 기본 기준이 "내 계좌 기준"으로 보이는지(부모 기본값).
2. 가계부 내역: 지출 카드 제목이 "지출 · 내 계좌 기준"인지, 공용 계좌 지출이 있으면 안내 줄이 보이고
   누르면 "가족 공용 ✕" 칩이 걸리는지.
3. 통계: [내가 쓴 것 기준]으로 바꾸면 공용 계좌 지출까지 합계에 들어가는지. "구성원: 나 ▾"로 배우자를
   고르면 제목이 "지출 · {이름} 계좌에서 나간 금액"으로 바뀌는지.
4. (선택) 공유 계좌가 있으면 "누가 썼나" 카드가 두 사람 색으로 보이는지.
5. 막대를 누르면 내역으로 이동해 "내 계좌" 칩 + 카테고리 칩이 걸리고, 목록 지출 합이 막대 금액과 같은지.

## 14. S7 완료 (2026-12, 공유 계좌 월 한도 경고)

> 근거: `architecture/28_execution_spec_ledger_stage7_limits.md`. 기준 커밋 `3a4eee2`(S4 배포 시점).
> 범위 밖(S5로 미룸): 소유자에게 가는 80%·초과 알림(알림 테이블 없음). Hermes 스킬 문구(C-4 뒤 S4-H).

### 14-1. 무엇을 고쳤나
- **한도 계산**(`ledger/service/LedgerLimitService.java`, 신규): `evaluate(tx, writerPersonId)` —
  EXPENSE·출금계좌 있음·작성자에게 그 계좌 grant 있음·grant의 monthlyLimit not null 일 때만 계산한다.
  소유자·공용 계좌·부모 직접 입력은 grant 가 없어 자동으로 빠진다. 월 경계는 **계좌 소유자의
  person.timezone**(Z1)의 달력 월 [월초, 다음달 월초). `TransactionRepository.sumGranteeExpense`(신규
  JPQL 1개, `@SoftDelete`가 삭제 행을 자동 거름)로 그 계좌·그 작성자·EXPENSE·그 달 합계를 구하고,
  Z5(초과 EXCEEDED, 80%↑ NEAR, 둘 다면 EXCEEDED만)로 판정한다. `usage(accountId, month)`는 limits API용 —
  grant마다 한 줄, 한도 없는 grant도 포함한다(limit/remaining=null).
- **저장 응답**: `TransactionService.create`/`update`는 저장 뒤 **flush**하고(이번 저장분을 합계에 포함,
  수정 시 기존 금액이 자동으로 빠짐 — 행이 이미 새 금액이므로) `limitService.evaluate`를 호출해
  `TransactionResponse.warnings`(신규 필드, 목록·단건 조회는 항상 `[]`)에 담는다. **저장은 절대 막지
  않는다**(예외를 던지지 않음). `TelegramService.create`는 `transactionService.create`를 그대로 거치므로
  MCP에도 `warnings`가 자동으로 실린다(`integration/telegram` 무변경).
- **limits API**(`GET /accounts/{id}/limits?month=YYYY-MM`, `AccountGrantController`에 추가) — 클래스
  레벨 공통 경로를 없애고 메서드마다 전체 경로를 쓰도록 바꿨다(`.../grants/{personId}`와 `.../limits`가
  형제 경로라 공통 접두사로 묶을 수 없었음). 권한 3분기(`AccountGrantService.limits`): 관리 권한(소유자·
  생성자·공용 계좌 부모)이면 전체 grant, 그 계좌의 grantee면 본인 줄만, 그 밖엔 404. month 형식이 틀리면
  422.
- **`MyGrant.monthlyLimit`**: `AccountResponse.MyGrant`에 추가. `AccountService.list()`에 내가
  grantee 인 계좌들의 grant를 쿼리 1회로 모으는 맵을 추가해 N+1을 피하면서 값을 채운다(`toResponseSingle`은
  단건이라 그 자리에서 조회).
- **프론트 타입·훅**: `domain/ledger.ts`에 `LimitWarning`·`GrantUsage` 추가, `Transaction.warnings?`·
  `MyGrant.monthlyLimit` 추가. `api/ledger.ts`에 `useAccountLimits(accountId, month)`(신규, `enabled:
  accountId != null`) + 거래 생성·수정·삭제와 grant 변경 성공 시 `['accountLimits']` 무효화.
- **`AccountsView.tsx`**: **버그 예방(필수)** — `toggleGrant`가 이제 `monthlyLimit`을 항상 같이 보낸다
  (안 보내면 PUT이 null로 덮어써서 토글마다 한도가 지워지는 버그였다). 지출 허용이 켜진 줄 아래에 "월
  한도" 칩 5개(10만·20만·30만·50만·한도 없음, 현재 값이 없으면 "{N}원" 칩 추가)와 "이번 달 N원 사용
  (P%)" + 막대(80%↑ 노랑 ⚠, 초과 빨강)를 추가했다. 지출 허용이 꺼진 줄에는 한도 UI를 안 보이되, 서버
  값(monthlyLimit)은 그대로 보낸다(지우지 않음).
- **`TransactionEntry.tsx`**: 지출이고 고른 출금 계좌가 공유받은 계좌(`relation==='GRANTEE'`)면
  `AccountPicker` 바로 아래에 한도 상자를 그린다 — "{소유자} 계좌에서 나가요…" 줄 + (한도 있으면) "이번
  달 한도 (이번 입력 포함) {예상}/{한도}원 (P%)" + 막대. 예상 = `limits.used − (수정 모드·같은 계좌·EXPENSE·
  같은 달이면 원래 금액) + 입력 금액`, 날짜를 바꾸면 month 가 바뀌어 `useAccountLimits`가 다시 조회한다.
  `submit`/`saveAndAddMore` 둘 다, 검증 통과 뒤 예상 > 한도면 `confirmAsync`로 한 번 더 확인한다(Z3: "저장하면
  엄마에게 알림이 가요" 문장은 뺌 — 아직 사실이 아님). 저장 뒤 토스트는 서버 `warnings[0]`을 그대로 따른다
  (EXCEEDED/NEAR 문구를 "저장했어요"/"수정했어요" 뒤에 붙임) — 클라 예상과 서버 결과가 달라도 서버 값이 기준.

### 14-2. 검증
- `./gradlew test`: 232개 중 3건 실패, 전부 기존 `GoogleSyncConflictTest`(무관). 새로 깨진 테스트 없음 —
  시그니처 변경으로 깨진 기존 테스트(`AccountGrantServiceTest`·`TransactionServiceTest`·
  `GrantAccessIntegrationTest`·`MyBatisMapperIntegrationTest`)는 mock/인자 추가로 수정.
  신규 `LedgerLimitIntegrationTest`(실 MySQL, §1.5 9건 전부 통과 — EXCEEDED/NEAR 판정, 80%·초과 동시 발생 시
  EXCEEDED만, 수정 시 이중 계산 없음, 소유자·공용계좌·한도null 은 경고 없음, 지난달 날짜 판정, 삭제 거래
  제외, limits API 권한 3분기+month 422, grant 해제 뒤 과거 거래 수정은 경고 없음).
- `npx tsc --noEmit`(frontend): 클린.
- 허용 파일(§3) 밖 변경 없음 — `LedgerAccessFragments.xml`·`integration/**`·`mcp/**`·`~/.hermes/**`·
  `components/ui/*`·`components/calendar/*`·새 마이그레이션·`docker-compose.yml`·`package.json` 전부
  diff 0줄.

### 14-3. 사용자가 배포 후 확인할 것 (스펙 §5, 선택)
공유 중인 계좌가 없으면 한 번 만들어보고 되돌린다.
1. A: 계좌 → 내 계좌 → 공유 → B "지출 허용" 켜기 → 월 한도 "10만". 같은 화면에 "이번 달 0원 사용 (0%)".
2. B: ＋ → 지출 → 그 계좌 선택 → 상자에 "A 계좌에서 나가요…"와 한도 막대가 보이는지.
3. B가 85,000 입력 → 막대가 노랑으로, 저장하면 "저장했어요 · 이번 달 한도의 85%를 썼어요".
4. B가 30,000 더 입력 → 저장 전 "한도를 15,000원 넘어요" 확인 → 저장하면 "…15,000원 넘었어요".
5. A: 공유 줄에 "⚠ 이번 달 115,000원 사용 (115%)"이 보이는지.
6. 정리: B가 테스트 거래 2개 삭제, A가 공유를 끈다.

## 15. UX-4 완료 (2026-12, 계좌 화면·공유 설정 시트·"공유받은 사람에게도 보이기"·가족 화면)

> 근거: `architecture/29_execution_spec_ux4_accounts_sharing.md`. 기준 커밋 `20f02c2`(S7 배포 시점).
> UX-4b로 미룸: D5·D10·D11(용돈 계좌 마법사, 자녀 계정 전제), D8 자녀 전용 안내 문구, D7(이미 UX-3에서
> 끝남), A2·A3 계좌 칩 "남은 ○원" 부제(UX-7로 미룸).

### 15-1. 무엇을 고쳤나
- **백엔드, 조회 2개만**(마이그레이션 없음):
  - `GET /accounts/spending?month=YYYY-MM`(W2) — `TransactionStatisticsMapper.selectSpendingByAccount`
    (신규 select 1개, `txVisible` 조각 include) + `TransactionStatisticsService.spendingByAccount` —
    뷰어 timezone 기준 [월초, 다음달 월초) EXPENSE 합계를 `source_account_id`로 묶는다. 거래가 있는
    계좌만 돌려준다. `AccountController`에 리터럴 경로로 추가(`/{id}`보다 먼저 매칭).
  - `GET /family` `MemberDto`에 `ledgerShared`·`sharedAccountCount`(W6) 추가 — 둘 다 **뷰어가 부모일
    때만** 채운다(`ledgerShared`는 대상이 자녀일 때만, `sharedAccountCount`는 `AccountGrantRepository`의
    신규 count 메서드로 모든 구성원에 대해). 자녀 뷰어에게는 둘 다 null.
- **`LimitMeter.tsx`**(신규, `components/ledger/`) — S7이 `TransactionEntry`와 `AccountsView`에 중복
  해 두었던 한도 막대(80%↑ warn·초과 danger)를 한 곳으로 모았다. `limitPct(used, limit)` 헬퍼도 같이
  내보내 호출부가 숫자·⚠ 문구를 직접 그릴 때도 같은 계산을 쓴다. 두 화면의 동작은 바뀌지 않았다.
- **`ShareSheet.tsx`**(신규) — `AccountsView`의 계좌 수정 시트 안에 있던 공유 로직(지출 허용·내역 전체
  보기 토글, `monthlyLimit` 보존 버그 예방 포함)을 그대로 옮겨 온 별도 시트(D9). 사람마다 카드로
  상태 태그(공유 중/공유 안 함 + "공유하기" 링크)·토글·한도 칩(10만·20만·30만·50만·한도 없음 +
  **직접 입력** TextField, 0 이하 거부)·이번 달 사용 막대를 보여준다. 맨 아래 [공유 모두 해제](확인 후
  사람마다 DELETE)와 [닫기]. 즉시 적용 유지(W1, 묶어서 저장하지 않음).
- **`AccountsView.tsx`**: 한 줄 목록 → 묶음별 `AccountCard`(신규)로 바꿨다 — 내 계좌(＋ 계좌 추가 링크)
  / 공유받은 계좌(있을 때만) / 가족 공용(있을 때만, ＋는 부모만) / 자녀 계좌(부모·자녀 있을 때만 —
  공개한 자녀는 카드, 비공개 자녀는 "🔒 비공개" 잠김 줄). 카드는 "이번 달 사용 ○원"(`useAccountSpending`)
  과, 소유자 카드면 공유 중인 사람별 한도 막대, 공유받은 카드면 내 사용액·남은 한도를 보여준다. 카드
  자체는 누를 수 없고 [공유 설정](부모·소유자·PERSON 계좌만)/[수정] 버튼으로만 움직인다. 수정 시트는
  이름·자산 유형만 남기고 공유 구역은 뺐고, 맨 아래에 "계좌 삭제"를 추가했다(W8, 기존 `confirmAsync`).
  데스크톱·와이드는 묶음 전체를 `maxWidth:720` 가운데 정렬(W7).
- **"공유받은 사람에게도 보이기"**(A4, O5): `TransactionInitial.visibleToGrantees` 추가,
  `TransactionDetailBody`가 수정 폼에 거래의 값을 그대로 넣는다. `TransactionEntry`에서 eligible(부모·
  EXPENSE/TRANSFER·출금 계좌 OWNER+PERSON·PRIVATE)이고 그 계좌에 `canViewAll` 공유가 있을 때만
  토글 카드가 보인다(`VisibilitySelector`는 허용 파일 밖이라 그 바로 다음에 둠). **`buildBody`는
  eligible이면 토글 상태를, 아니면 항상 `false`를 보낸다**(W5) — 필드를 안 보내면 서버가 수정마다 값을
  false로 되돌리던 버그(O5)를 막는다. 켜면 "볼 수 있는 사람" 줄 끝에 이름이 붙는다(`visibleTo` 함수는
  안 바꿈).
- **`family.tsx`**(F5): `ListRow.leading`에 `MemberAvatar size="lg"`, 제목에 내 줄이면 "(나)". 자녀
  줄(부모 뷰어)에 "· 공유 중인 계좌 N개"(N>0)와 오른쪽 배지(👁 공개 중/🔒 비공개, "계정 만들기" 버튼이
  있으면 그게 먼저). 자녀가 있으면 목록 아래 안내 줄. `components/ui`는 무변경(`Badge`의 `good` variant,
  `ListRow.leading`, `MemberAvatar size="lg"`가 이미 있어서 그대로 썼다).

### 15-2. 검증
- `./gradlew test`: 233개 중 3건 실패, 전부 기존 `GoogleSyncConflictTest`(무관). `FamilyServiceTest`에
  신규 단위 테스트 2건(부모 뷰어 → 자녀 `ledgerShared`·count / 자녀 뷰어 → 둘 다 null) 추가, 생성자
  인자 추가로 깨진 기존 테스트는 mock 보강.
- `./gradlew integrationTest --tests "...StatisticsBasisIntegrationTest"`: 10/10(신규 1건 — 마스킹 행
  제외·다른 가족 비섞임).
- `npx tsc --noEmit`(frontend): 클린.
- 허용 파일(§3) 밖 변경 없음 — `LedgerAccessFragments.xml`·`integration/**`·`mcp/**`·`~/.hermes/**`·
  `components/ui/*`·`components/calendar/*`·`lib/visibleTo.ts`·`lib/confirm.ts`·새 마이그레이션·
  `docker-compose.yml`·`package.json` 전부 diff 0줄.
- W5 자체 확인: 수정 화면을 열고 아무것도 바꾸지 않고 저장 — eligible 조건이 저장된 거래의 원래 맥락과
  같게 재계산되므로 `visibleToGrantees` 초기값(`initial.visibleToGrantees`)이 그대로 다시 나간다.

### 15-3. 사용자가 배포 후 확인할 것 (스펙 §5, 선택)
1. 계좌 화면: "내 계좌"·"가족 공용" 카드에 "이번 달 사용 ○원"이 보이고, 가계부 내역의 그 계좌 지출과
   맞는지(한 계좌만 비교).
2. 내 계좌 카드 [공유 설정] → 배우자 "공유하기" → 지출 허용 카드가 펼쳐지는지 → 한도 "직접 입력"에
   150,000 → 칩 줄에 "150,000원" 선택 → 시트 닫으면 카드에 "공유 중 · 배우자 · 월 150,000원" 막대.
3. 배우자 화면: "공유받은 계좌" 묶음에 "{내 이름} · {계좌}"로 보이고 남은 한도가 보이는지.
4. A4: 공유 시트에서 배우자 "내역 전체 보기" 켜기 → 그 계좌로 '나만 보기' 지출 입력 화면에 토글이
   보이는지 → 켜고 저장 → 행에 "공유받은 사람에게도 보임" 태그 → 메모만 바꿔 다시 저장해도 태그가
   남아 있는지(O5).
5. 가족 화면: 아바타와 "(나)"가 보이는지(자녀 배지는 자녀가 없으면 안 보임).
6. 정리: 테스트 거래를 지우고 공유 시트에서 [공유 모두 해제].

## 16. R-b 완료 (2026-12, 이벤트 데이터 — 백엔드만)

> 근거: `architecture/30_execution_spec_rb_events_data.md`. 기준 커밋 `c88e457`(UX-4 종결 시점).
> 범위: 백엔드만(V11 + API). 화면은 UX-5(이벤트)·UX-6(홈·캘린더)에서 쓴다 — 기존 화면은 바뀌지 않는다
> (새 요청 필드는 모두 선택).

### 16-1. 사용자 결정(D3, 2026-12-11)
1. 가족 참여자는 이벤트를 만들거나 수정할 때 **직접 고른다**(저장) — 자동 추론 없음.
2. 앱을 쓰지 않는 사람은 **"함께한 사람" 이름만** 둔다(권한과 무관, 구성원과 연결하지 않음 — 동명이인 문제).

### 16-2. 무엇을 고쳤나
- **V11**(`collection_member`·`collection_guest`, BaseEntity 6컬럼 + alive_uk, V7 컨벤션 그대로) — 이벤트
  가족 참여자(person_id)·게스트(name)를 각각 담는다. 이벤트를 삭제하면 둘 다 soft-delete(태그 연결과
  같은 방식).
- **`CollectionRequest`에 `memberIds`·`guestNames` 추가**(V2·V3) — **null이면 기존 값을 유지**하고
  `[]`이면 비운다(기존 이벤트 화면이 필드 없이 PUT해도 지워지지 않는다 — O5와 같은 함정 예방).
  `memberIds`는 같은 가족 구성원인지 검증(422), `guestNames`는 공백·30자 초과를 거부(422)하고 앞뒤
  공백 제거 후 중복을 하나로 합친다.
- **`CollectionResponse`에 `status`(V4)·`memberIds`·`guestNames`·`visibleExpense`·`photoCount`(V5)
  추가** — `status`는 서버가 **뷰어 timezone**으로 계산한다(ONGOING/UPCOMING/PAST/UNDATED, 끝이
  없으면 시작한 날 하루). 집계 2종은 `CollectionSummaryMapper`에 GROUP BY select 2개를 추가해
  이벤트 id 목록에 대해 한 번씩 구한다(N+1 금지) — 지출은 `txVisible`, 사진은 standalone(작성자
  본인만)+기록에 붙은 사진(그 기록의 visibility) 규칙을 그대로 따른다.
- **목록 필터·정렬**(`GET /collections?status=&year=&tagId=&memberId=`) — 가족 규모가 작아 JPA로
  불러온 뒤 Java에서 필터·정렬한다(ONGOING→UPCOMING(시작 오름차순)→PAST(시작 내림차순)→UNDATED(id
  내림차순)).
- **단건 3종**: `GET /collections/{id}`(가족 전체 공유라 visibility 판정 없음, family 격리만).
  `GET /schedules/{id}`·`GET /diaries/{id}`(신규, 지금까지 없었다) — 목록과 같은 열람 규칙을
  `VisibilityGuard.assertCanView`로 판정, 위반 시 404.
- **가져오기 후보**(`GET /collections/candidates?from=&to=`, `/{id}`보다 먼저 매칭) — 내가 쓴 것 중
  아직 이벤트에 안 연결된 거래(TRANSFER 제외)·기록·사진(기록에 속하지 않은 것)만, 최대 92일/500개.
  `totals`는 잘리기 전의 개수·합계(`transactionExpense`는 EXPENSE만 합산).
- **일괄 연결**(`POST /collections/{id}/items`, 신규 `CollectionItemService`) — 항목마다 작성자
  본인인지 확인(거래·기록은 기존 수정 권한 판정, 사진은 `created_by=나 and diary_id is null`),
  하나라도 위반이면 전체 롤백(메서드 전체가 `@Transactional`). `Photo.changeCollection` 신규, 거래·
  기록은 기존 변경 메서드를 그대로 쓴다(기록은 `update(...)`에 다른 필드는 그대로 두고 collectionId만
  바꿔 호출 — 엔티티에 새 메서드를 안 만들었다).
- **타임라인 `collectionId`**(§3.1) — `TimelineMapper`의 네 서브쿼리에 `collectionId` 조건을
  `<if>`로 추가(사진은 `p.collection_id = ...` 또는 `기록에 붙었고 d.collection_id = ...`), 바깥
  날짜 범위 필터도 `<if>`로 선택화해서 `collectionId`만 있고 기간이 없어도 동작한다. **작성자
  (`createdBy`, V9)**도 네 서브쿼리에 추가해 `TimelineItem`에 10번째 필드로 얹었다.
- **C-4 경계**: `TimelineService.timeline(date, from, to)` 3인자는 그대로 남기고 `collectionId=null`
  로 4인자에 위임. `TimelineItem`에 9인자 보조 생성자를 추가해 `TelegramService.stripPhotos`(9인자
  호출, `integration/**` 무수정)가 그대로 컴파일·동작한다.
- **날짜별 지출**(`GET /transactions/statistics/daily?from=&to=&basis=`, V8) — S4의 `baseFilter`
  (열람+TRANSFER 제외+basis)를 재사용해 지출이 있는 날만 반환. 최대 62일, `/{id}`보다 먼저 매칭.

### 16-3. 검증
- `./gradlew test`: 235개 중 3건 실패, 전부 기존 `GoogleSyncConflictTest`(무관). `CollectionServiceTest`에
  참여자·게스트 검증 단위 테스트 2건 추가, 생성자 변경으로 깨진 기존 테스트는 mock/인자 보강.
- 신규 `CollectionEventsIntegrationTest`(실 MySQL, §4 표 13개 전부 1:1 대응) 14/14 통과 — 참여자·게스트
  저장/유지/비움, 타가족 참여자 422, 목록 상태별 정렬·필터 3종, 집계의 마스킹·타인사진 제외, 후보의
  내것만/TRANSFER제외/92일 초과 422, 일괄 연결 성공·롤백, 타임라인 collectionId(연결 4종·기간 생략·
  열람 제외)와 레거시 3인자 경로, 날짜별 지출의 basis·마스킹·62일 초과 422, 단건 schedule·diary 404,
  삭제 시 member·guest soft-delete. 기존 통합테스트(`GrantAccessIntegrationTest`·
  `StatisticsBasisIntegrationTest`·`LedgerLimitIntegrationTest`) 재실행도 전부 통과 — 매퍼 시그니처
  변경(컬렉션 id 파라미터 추가 등)으로 인한 호출부 수정만, 동작 회귀 없음.
- `npx tsc --noEmit`(frontend): 클린(프론트 무변경 확인용).
- 허용 파일(§5) 밖 변경 없음 — `integration/**`·`mcp/**`·`~/.hermes/**`·`LedgerAccessFragments.xml`·
  frontend 전체·`docker-compose.yml`·`deploy/**` 전부 diff 0줄.
- 참고: `./gradlew integrationTest`를 필터 없이 전체 실행하면 `TransactionQueryMapperIntegrationTest`·
  `TagRepositoryIntegrationTest` 등 이 작업과 무관한 기존 클래스들이 `webEnvironment=NONE`에서
  `HttpServletRequest` 빈을 못 찾아 컨텍스트 로딩에 실패한다 — 이전 세션들이 문서화한 `TelegramActorResolver`
  선행 결함과 같은 계열(원인이 `integration/**` 안에 있어 이 작업 범위에서 손대지 않는다)이며, 클래스별로
  `--tests`를 지정해 실행하면(이번 작업도 그렇게 검증했다) 영향이 없다.

---

## 17. UX-5 완료 (2026-12, 이벤트 목록·상세 타임라인·만들기+가져오기·"이 이벤트에 추가" — 프론트만)

> 근거: `architecture/31_execution_spec_ux5_events.md`. 기준 커밋 `27c0118`(R-b 배포 시점).
> 범위: 프론트만. 백엔드·마이그레이션 변경 없음(R-b API로 충분).

### 17-1. 무엇을 고쳤나
- **데이터**(§1) — `domain/collection.ts`에 `status`·`memberIds`·`guestNames`·`visibleExpense`·
  `photoCount`·후보/연결 타입 추가. `api/collection.ts`를 `useCollections(filters?)`(무인자 호출
  유지)·`useCollection(id)`·`useCollectionCandidates`·`useLinkCollectionItems`·무효화 헬퍼
  `invalidateCollections`로 재작성. `api/timeline.ts`에 `collectionId` 파라미터, `api/photo.ts`의
  `uploadPhotoToDiary`를 `uploadPhoto(file, diaryId: number|null)`로 일반화(기존 함수는 얇은
  래퍼로 호출부 무변경). 거래·일정·기록의 생성·수정·삭제(`api/ledger.ts`·`api/schedule.ts`·
  `api/diary.ts`)와 가계부 일괄 이벤트 연결 성공 시 `invalidateCollections`를 추가로 호출(§1.3).
  `api/schedule.ts`·`api/diary.ts`에 단건 GET 훅(`useSchedule`·`useDiary`, R-b 신규 엔드포인트)을
  추가하고 `app/schedule/[id].tsx`·`app/diary/[id].tsx`가 캐시 대신 이것을 쓴다(화면 모양은 그대로,
  이벤트 타임라인에서 캐시 없이 처음 열어도 동작).
- **부품**(신규 `components/event/`) — `EventCover`(id%6 그라데이션, 웹은 `backgroundImage` 1곳
  분기), `EventCard`(큰 카드, 데스크톱은 가로 배치)·`EventMiniCard`(작은 카드, 모바일 2열/데스크톱
  3열), `EventTimeline`(탭 필터가 같은 타임라인 응답을 거르고, 같은 날 연속 PHOTO를 "사진 n장"
  묶음으로 합친다. 사진 탭은 PHOTO + 사진이 붙은 DIARY 항목도 포함), `format.ts`(기간·만 단위
  축약·D-day).
- **상세**(`EventDetailBody` + `app/collection/[id].tsx`) — 커버·제목·기간·태그·참여자(+게스트
  칩) → 숫자 카드 4개(일정=summary, 지출/사진=단건 `visibleExpense`/`photoCount`, 글=summary) →
  안내 줄 → 탭(타임라인/일정/가계부/사진/글) → 타임라인 → "＋ 이 이벤트에 추가". ⋯ 메뉴(수정·기록
  가져오기·삭제)는 본문이 `forwardRef`로 `openMenu()`를 노출해 호스트(모바일 앱바 `headerRight`,
  데스크톱 패널 머리줄)가 트리거만 그린다 — 메뉴·시트 로직은 한 곳. 모바일 앱바 제목은
  `app/_layout.tsx`를 건드리지 않고 화면 안의 `<Stack.Screen options={{title:'이벤트', headerRight}}/>`
  로 덮어썼다(X21).
- **만들기·수정**(`EventForm` 공용 폼) — 제목→기간→참여자(가족 전부 기본 선택, X10)+게스트 칩
  (X11, 30자·공백 거부)→(만들기만) `CandidateImportCard`(X12·X13: 92일 초과 안내, 500개 캡 안내,
  0건 안내, 묶음 3개 체크)→"더 입력"(설명·태그)→버튼. 날짜는 `ScheduleForm.toIso`와 같은 방식으로
  기기 로컬 자정/23:59:59 를 `toISOString()`(X15). 수정 PUT은 7필드 항상 전송(X16). 만들기 성공
  후 연결이 실패하면 이벤트는 유지하고 토스트로만 안내(X14, 부분 연결 없음 — V7 전체 롤백).
  `EventCreateSheet`는 이 폼(만들기 모드)으로 교체 — 저장 후 항상 `/collection/[id]`로 이동한다.
- **목록**(`EventsScreen` 재작성) — 상태별 묶음(진행 중=큰 카드 각각, 다가오는/지난/날짜 미정=작은
  카드 격자, 빈 묶음은 숨김) + 필터 칩(연도·태그·구성원, "전체"로 해제. 연도 목록은 필터 없는
  목록에서 뽑음). 데스크톱(1024+)은 목록 + 오른쪽 패널 2단, 패널 본문은 `key={selectedId}`로
  매번 새로 마운트(X19, UX-3 B1 교훈)하고 목록이 바뀌어 선택이 사라지면 해제한다.
- **＋ 시트**(`QuickAddSheet`·`store/quickAdd.ts`) — `open()` 시그니처는 그대로 두고(= `AppTabBar`가
  `onPress={openQuickAdd}`로 이벤트 객체를 넘겨도 안전), `collectionId: null`로 열도록 바꿈.
  새 `openForCollection(id)`를 추가해 이벤트 상세의 "＋ 이 이벤트에 추가"가 쓴다. 시트는 문맥을
  스토어 `collectionId` → 경로(`/collection/:id`) 순으로 정해(X20) 모바일·데스크톱 모두 같은 문맥을
  얻는다. 이벤트 문맥에서는 "사진만" 타일(웹만, X17)이 추가돼 `diaryId: null`로 업로드 후
  `/collections/{id}/items`로 연결하고, `takenAt`이 없으면 토스트로 안내(N2).

### 17-2. 실행 세션이 고른 것(스펙에 여지가 있던 부분)
- **거래 금액 부호** — `TimelineItem`에 거래유형(EXPENSE/INCOME/TRANSFER)이 없어(R-b API 그대로)
  수입/지출을 구분할 수 없다. 기존 홈 타임라인(`app/(tabs)/index.tsx`)도 부호 없이 그대로 숫자만
  보여주던 것과 같은 한계 — 이벤트 타임라인은 목업처럼 `-` 접두사(지출 색)로만 표시한다. 백엔드
  변경 금지 범위라 이번엔 손대지 않음.
- **데스크톱에서 "이벤트 탭 링크"로 만들었을 때** — 스펙은 "데스크톱은 이벤트 탭에서 그 이벤트
  선택"이라 하지만 `EventCreateSheet`(전역 싱글톤)는 `EventsScreen`의 로컬 `selectedId`를 모른다.
  허용 파일에 두 화면을 잇는 새 스토어가 없어, 만들기는 항상 `/collection/[id]`로 push한다(다른
  화면에서 만들 때와 동일) — 상세는 똑같이 보이고, 뒤로 가면 2단 목록으로 돌아온다.
- **"＋ 이 이벤트에 추가" 버튼 위치** — 목업은 모바일에서 화면 아래 고정이지만, `EventDetailBody`가
  모바일·데스크톱 공용 본문이라 양쪽 다 타임라인 끝(스크롤 안)에 인라인으로 두었다.
- **사진 탭 중복 노출** — 백엔드가 기록에 붙은 사진을 PHOTO 행(촬영일)과 DIARY 행(기록일) 양쪽에
  의도적으로 중복 노출하므로(R-a.2), 사진 탭은 PHOTO 타입 + 사진이 있는 DIARY 항목을 그대로 둔다
  (완전한 중복 제거는 하지 않음 — 스펙 X7 "PHOTO(+기록 사진 썸네일)" 그대로).

### 17-3. 검증
- `npx tsc --noEmit`: 클린(에러 0).
- X15: `grep -rn "T00:00:00Z\|T23:59:59Z" frontend/src` 0건.
- X16: `EventForm.submit`의 `CollectionCreate` 바디에 7필드(name/description/startedAt/endedAt/
  tagIds/memberIds/guestNames) 항상 포함.
- X19: `screens/EventsScreen.tsx`의 데스크톱 패널에 `key={selectedId}`, 목록 변경 시 선택 해제 effect.
- X20: `store/quickAdd.ts`의 `open`은 인자 없음 그대로 + `collectionId: null`, `openForCollection`
  신설. `QuickAddSheet`의 문맥 결정이 스토어 → 경로 순.
- §1.3: `api/ledger.ts`·`api/schedule.ts`·`api/diary.ts`에 `invalidateCollections` 호출 확인.
- 허용 파일(§3) 밖 변경 없음 — `git status` 기준 수정 파일은 §3 "수정" 목록과 정확히 일치, 금지
  목록(`backend/**`·`components/ui/*`·`components/calendar/*`·`CollectionPicker.tsx`·
  `ScheduleForm.tsx`·`DiaryForm.tsx`·`TransactionEntry.tsx`·`lib/visibleTo.ts`·`lib/confirm.ts`·
  `constants/theme.ts`·`package.json`)는 diff 0줄. `npx expo lint`는 실행하지 않았다.

### 17-4. 이번에 하지 않은 것 (스펙 표 그대로)
💬 코멘트 배지·탭(UX-9), 🔔 알림 벨(S5 전), 이벤트 검색, 실제 커버 사진(색 그라데이션으로 대체),
"더 입력"의 커버 사진·공개 범위, 가져오기의 항목별 선택(묶음 단위 체크만).

---

## 18. UX-6a 완료 (2026-12, 홈 요약 카드·로딩 스켈레톤·빈 상태 — 프론트만)

> 근거: `architecture/32_execution_spec_ux6a_home.md`. 기준 커밋 `439dfe2`(UX-5 배포 시점).
> 범위: 프론트만. 백엔드 변경 없음.

### 18-0. UX-6 분할(분석 세션 결정, 2026-12-13)
화면 9개를 한 번에 하면 재검증이 어려워 셋으로 나눴다.

| 단계 | 화면 | 상태 |
|---|---|---|
| UX-6a | B1(홈 요약 카드)·H1(로딩 스켈레톤)·H2(빈 상태)·G3(홈 데스크톱) | ✅ 이번 완료 |
| UX-6b | C·G4 캘린더 통합(달력/피드/사진, 레이어·구성원 칩, 날짜 시트·패널, 이벤트 막대) | 다음 단계 |
| UX-6c | H6 일정 작성, H7 기록 작성(사진 먼저) | 다음 단계 |

홈의 "이번 달 날짜별 타임라인 목록"(UX-5까지 `app/(tabs)/index.tsx`가 보여주던 것)은 이번에
**요약 카드로 완전히 대체**돼 사라졌다 — UX-6b가 캘린더 탭의 [피드]로 다시 살릴 때까지, 같은 내용은
가계부 내역·캘린더 일정/기록 세그먼트로 본다.

### 18-1. 무엇을 고쳤나
- **데이터**(§1) — `api/ledger.ts`에 `useDailyExpense(from, to, basis, enabled)`(R-b V8
  `/transactions/statistics/daily`) 추가, 거래 생성·수정·삭제 무효화 묶음에 `['dailyExpense']`
  추가, `fetchAccountLimits`를 export해 홈의 `useQueries` 묶음 조회가 S7 기존 키
  (`['accountLimits', id, month]`)를 그대로 공유하게 했다.
- **부품**(신규 `components/home/`) — `HeroCard`(Y1~Y4, 이번 달 지출 히어로 + 둘째 줄 + 가족 공용
  줄), `useHomeLimits`(Y5·Y6 — 소유 계좌 중 한도 있는 계좌·공유받은 계좌마다 limits 조회를
  `useQueries`로 묶는 훅), `LimitBanners`(Y5-a, 80%↑ 경고 배너 최대 2개), `SharedLimitCards`(Y6,
  `LimitMeter` 재사용), `TodayCard`(Y7, 오늘 일정 + 오늘 지출), `OngoingEvents`(Y8, UX-5 `EventCard`
  재사용), `LastYearCard`(Y10), `RecentPhotosCard`(Y11), `HomeEmpty`(Y13), `SkeletonBlock`(Y12),
  `CardError`(Y14), `CardHeading`·`useMonthlyStats`(공용 보조).
- **S4 N1 재발 방지(Y1)** — `api/ledger.ts`의 `useStatistics`는 `enabled`를 받지 않아(§1 범위 밖)
  `components/home/useMonthlyStats.ts`가 같은 쿼리키(`['statistics', params]`, 가계부와 캐시
  공유)로 `enabled: basis != null`을 추가해 직접 조회한다 — 설정 도착 전 레거시 요청이 나가지
  않는다. `HeroCard`와 홈의 H2 판정(Y13)이 이 훅을 같이 쓴다.
- **`app/(tabs)/index.tsx` 재작성**(얇게) — 레이아웃(Y15, 데스크톱 2단·최대폭 1080)·앱바 제목
  "안녕하세요/안녕, {이름}"(Y16)·당겨서 새로고침(Y17, 홈이 쓰는 쿼리키 전부 무효화)·H2 판정
  (Y13, 이번 달 통계·이벤트 목록·오늘 일정 세 조회가 모두 `isSuccess`인 뒤에만)만 맡고, 각 카드는
  스스로 쿼리한다(독립 로딩·오류, Y12·Y14).
- **`app/(tabs)/ledger.tsx` §2.3만** — `?seg=stats` 쿼리로 초기 세그먼트를 STATS로(`calendar.tsx`의
  `view` 쿼리 → `segment` 렌더 중 보정과 같은 패턴). 그 밖 변경 없음.
- **`components/event/EventCard.tsx`** — `hideExpense?: boolean`(기본 false, 지금 동작 유지) 1개
  prop만 추가(Y9, 자녀 뷰어 홈 카드에서 지출 숫자를 뺀다).

### 18-2. 실행 세션이 고른 것
- **이벤트 커버 태그 "진행 중 · D+n"(Y8 설명 중)** — `EventCard`에 허용된 prop이 `hideExpense` 1개
  뿐이라(§3), 커버 배지에 "진행 중 · " 접두사를 더하는 두 번째 prop은 추가하지 않았다. 홈 카드는
  어차피 ONGOING만 보여주므로 기존 "D+n"/"오늘 시작" 표기만으로도 의미는 통한다.
- **"가족 공용" 줄 조건** — Y3 표는 `familyAccountSpending > 0`만 적지만, `StatisticsView.tsx`의
  같은 줄은 `basis === 'ACCOUNT_OWNER'`도 같이 본다(ACTOR 기준에서는 그 숫자가 의미 없음) — 가계부
  쪽과 똑같이 `basis === 'ACCOUNT_OWNER' && familyAccountSpending > 0`로 묶었다(Y2와 같은 게이트).

### 18-3. 검증
- `npx tsc --noEmit`: 클린(에러 0).
- Y1: `useMonthlyStats.ts:21`, `api/ledger.ts`의 `useDailyExpense` 모두 `enabled` 파라미터로
  설정 도착 전엔 쏘지 않음.
- Y5: `useHomeLimits.ts:44`의 쿼리키가 `api/ledger.ts`의 기존 `useAccountLimits` 쿼리키와 동일.
- Y9: `LimitBanners.tsx:39` CHILD면 null, `OngoingEvents.tsx:33` CHILD면 `hideExpense` true.
  `HeroCard`의 둘째·공용 줄도 `basis` 뿐 아니라 역할을 직접 확인(리뷰어 지적 반영 — 자녀가 설정에서
  기준을 ACCOUNT_OWNER로 바꿔도 두 줄이 보이지 않게).
- Y13: `index.tsx`의 `allLoaded`가 통계·오늘 타임라인·이벤트 목록 세 쿼리의 `isSuccess` 전부.
- §2.3: `ledger.tsx` diff가 `seg` 쿼리 읽기·초기값·렌더 중 보정 블록뿐(그 외 0줄).
- 허용 파일(§3) 밖 변경 없음 — 수정 파일은 `api/ledger.ts`·`app/(tabs)/index.tsx`·
  `app/(tabs)/ledger.tsx`(seg만)·`components/event/EventCard.tsx`(prop 1개) + 신규
  `components/home/*` 뿐. `backend/**`·`components/ui/*`·`components/calendar/*`·
  `components/ledger/*`·`screens/*`·`constants/theme.ts`·`lib/*`·`package.json`은 diff 0줄.
  `npx expo lint`는 실행하지 않았다.

---

## 19. UX-6b 완료 (2026-12, 캘린더 통합 — 달력·피드·사진, 레이어·구성원 칩, 날짜 시트·패널 — 프론트만)

> 근거: `architecture/33_execution_spec_ux6b_calendar.md`. 기준 커밋 `f19f82b`(UX-6a 배포 시점).
> 범위: 프론트만. 백엔드 변경 없음.

### 19-1. 무엇을 고쳤나
- **데이터**(신규 `components/calendar/useCalendarMonth.ts`) — 한 달 그리드 범위(그 달 1일이 든
  주의 일요일 ~ 말일이 든 주의 토요일)로 `useSchedules`·`useTransactions`(size 200, 마스킹 제외)·
  `useTimeline`(DIARY·PHOTO만)·`useCollections`을 모아 `Map<date, DayBucket>` + 이벤트 막대
  목록으로 정리한다. 레이어(일정/기록/지출) 필터는 일정·거래·기록 버킷에만 적용하고, 사진 버킷
  (PHOTO + DIARY의 photos 병합, Z14)과 이벤트 버킷은 레이어와 무관하게 항상 채운다 — 구성원 필터
  (첫 subject→participant, createdBy)만 공통 적용.
- **부품**(신규 `components/calendar/`) — `DayItemRow`(Z8, 시트·패널·피드 공통 — 일정은 할 일 체크
  `useToggleDone`+구성원 아바타+동기화 태그, 거래는 메모→카테고리→"거래"+유형별 부호·색+작성자
  아바타, 기록은 따옴표 제목+사진 3장), `LayerChips`·`MemberChips`, `DaySection`(모바일, 모달
  아닌 `surface` 카드) / `DayPanel`(데스크톱, 종류별 묶음), `BigMonthGrid`(데스크톱 큰 칸 — 칩
  최대 3개+"+n", 지출 합계), `CalendarFeed`(Z13, 기본 오름차순 + 200건 초과 안내), `CalendarPhotos`
  (Z14, 날짜 머리 격자).
- **`MonthGrid.tsx`에 선택 prop 2개만** — `onPressBar?`(막대 누르기, 안 주면 기존처럼 비활성)와
  `MonthBar.color`가 `string | {bg,fg}`를 받을 수 있게(문자열만 주면 기존처럼 흰 글자) — 가계부·
  StandBy 위젯 호출부는 새 prop을 안 쓰므로 모양·동작 그대로. **`MonthNav.tsx`는 건드리지
  않았다** — "오늘" 링크는 `calendar.tsx`가 `ledger.tsx`의 자체 월 줄과 같은 방식으로 직접 그렸다
  (기존 `CalendarWidget`도 `MonthNav`의 `right` 슬롯으로 같은 걸 하고 있어 그 패턴을 따랐을 뿐,
  공용 부품을 바꿀 필요가 없었다).
- **`app/(tabs)/calendar.tsx` 재작성** — 세그먼트 [달력][피드][사진](Z18, 데스크톱은 앱바 줄
  오른쪽 폭 240·모바일은 아래), `?view=` 호환(Z15 — `schedule`/`diary`→달력, 없으면 설정
  `scheduleDefaultView`로 1회 보정, `calendar.tsx`의 기존 `view` 동기화와 같은 렌더 중 보정
  패턴), 레이어 기본값(Z5, 모바일 지출 off·데스크톱 전부 on), 날짜 선택 기본값=오늘·월 변경 시
  해제(Z9), 검색(Z16, `useSchedules({q})`+`useDiaries({q})` 합침, 고르면 그 날짜의 달력으로).
- **`store/quickAdd.ts`에 `openForDate(date)` 신설**(Z12) — `openForCollection`과 같은 방식,
  `open()`은 `collectionId`·`date` 둘 다 비운다. **`QuickAddSheet.tsx`**: 문맥 우선순위를 날짜 →
  이벤트 → 경로 순으로 확장, 날짜 문맥 타일은 `[지출][일정][기록]`(이벤트 만들기 없음) +
  `?date=`를 붙여 라우팅. 캘린더 문맥(날짜 선택 안 한 상태)의 타일 순서는 `view` 분기 없이 항상
  `[일정][기록][지출][이벤트]`(Z17).
- **`app/schedule/new.tsx`·`app/diary/new.tsx`에 `?date` 지원**(§2.3, `app/transaction/new.tsx`는
  이미 지원) — 폼 파일은 건드리지 않고 `initial`에 `{allDay:false, startedAt: 그 날짜 09:00
  로컬 ISO}` / `{recordedOn: date}`만 얹는다.
- **삭제** `screens/ScheduleScreen.tsx`, `screens/DiaryScreen.tsx` — 참조 0건 확인 후 삭제
  (`/schedule`·`/diary` 단건 라우트는 그대로 둠, 이 둘은 캘린더 탭 전용 세그먼트 화면이었다).

### 19-2. 실행 세션이 고른 것
- **다일(여러 날) 일반 일정의 막대** — 옛 화면은 종일·다일 일정을 초록 막대로 그렸지만, 스펙의
  "막대" 결정(Z7)은 **이벤트 전용**으로 재정의됐다(목업에도 일정 막대가 없다). 그래서 다일 일정은
  이제 막대가 아니라 걸친 날짜마다 각각 하나의 항목으로 버킷에 들어간다(모바일 점·칩·목록 모두
  동일) — 단순화지만 스펙 문구("시작일이 있는 이벤트") 그대로 따른 것이다.
  (후속에서 다일 일정도 막대가 필요하면 X 추가 바람)
- **기록(DIARY) 행에 아바타 없음** — Z8 문구를 그대로 따름("기록: '"제목"' + 사진 n장 + 썸네일 3장",
  아바타 언급 없음). UX-5 `EventTimeline`의 기록 행은 작성자 아바타를 보여줬지만 그건 다른 화면
  (이벤트 상세)의 결정이고 이번 스펙은 명시적으로 다르게 적었다.
- **데스크톱 패널의 거래 묶음 머리** — 지출이 하나도 없고 TRANSFER만 있는 날은 "지출" 머리를
  한 번만 쓰고 그 아래 이체 행을 둔다(합계는 지출만 계산하므로 머리에 숫자를 안 붙임) — 드문
  경우라 스펙에 없어 자연스럽게 처리.

### 19-2b. 리뷰어 지적 반영(FAIL 1·CONCERN 1)
- **FAIL — 모바일 달력에 점이 전혀 안 보임.** `calendar.tsx`가 `MonthGrid`에 `markersByDate={{}}`를
  하드코딩한 채 두고, `useCalendarMonth`가 점 맵을 만드는 코드 자체를 빼먹었다(Z3·Z4, §5 사용자
  확인 2번 항목). `useCalendarMonth.ts`에 `markersByDate`를 추가해(버킷의 schedules/diaries/
  transactions로부터 일정=`scheduleColor`·기록=accent·지출=danger 점을 만든다) `calendar.tsx`가
  `cal.markersByDate`를 넘기도록 고쳤다.
- **CONCERN — 데스크톱 칩의 구성원 색 없음 폴백이 accent가 아니라 textMuted였다**(Z3 "없으면
  accent" 위반). `useCalendarMonth.ts`에 `scheduleColor(s)`를 export해(일정 색 규칙을 한 곳에만
  두어 모바일 점·데스크톱 칩이 항상 같은 색을 쓰게) `BigMonthGrid`가 자체 `memberColor`(폴백
  `textMuted`) 대신 이 함수를 prop으로 받아 쓰도록 고쳤다.
- 곁들여 `calendar.tsx`의 `selectedDate` 초기값 조건이 `isSameMonth(new Date(), new Date())`로
  항상 참인 동어반복이었던 것을 `isSameMonth(month, new Date())`로 바로잡았다(결과는 같지만
  스펙 조건을 실제로 코드에 반영).
- 수정 후 `npx tsc --noEmit` 재확인: 클린.

### 19-3. 검증
- `npx tsc --noEmit`: 클린(에러 0). `CalendarPhotos.tsx`의 계산된 퍼센트 너비는 `DimensionValue`로
  캐스팅(리터럴이 아니라 `string`으로 추론돼 그대로면 타입 에러).
- `MonthGrid` 기존 호출부(`components/standby/CalendarWidget.tsx`, 가계부 캘린더 보기) diff 0줄
  — 새 prop 미지정 시 지금 모양 그대로.
- 마스킹 거래 제외: `useCalendarMonth.ts`의 거래 버킷 생성에서 `if (t.masked) continue`.
- 데스크톱 패널 `key={selectedDate}`: `app/(tabs)/calendar.tsx`의 `<DayPanel key={selectedDate} .../>`.
- `quickAdd.open` 시그니처 무변경(인자 없음) + `openForDate`·`openForCollection` 공존, `open()`이
  `collectionId`·`date` 둘 다 비움.
- `?view=schedule|diary` 호환: `segmentFromView`가 둘 다 `'calendar'`로 매핑.
- `grep -rn "ScheduleScreen\b|DiaryScreen\b" src` → 0건(새 생성자 이름과 겹치는 `NewScheduleScreen`
  등은 별개 함수, 무관).
- 허용 파일(§3) 밖 변경 없음 — 수정 파일은 `app/(tabs)/calendar.tsx`(재작성)·`app/schedule/new.tsx`·
  `app/diary/new.tsx`·`components/QuickAddSheet.tsx`·`store/quickAdd.ts`·
  `components/calendar/MonthGrid.tsx`(prop 2개) + 신규 `components/calendar/*` 8개 파일, 삭제 2개.
  `backend/**`·`components/ui/*`·`components/ledger/*`·`components/event/*`·`components/home/*`·
  `components/standby/*`·`ScheduleForm.tsx`·`DiaryForm.tsx`·`TransactionEntry.tsx`·
  `app/transaction/new.tsx`·`app/(tabs)/ledger.tsx`·`app/(tabs)/index.tsx`·`app/settings.tsx`·
  `api/*`·`constants/theme.ts`·`lib/*`·`package.json`은 diff 0줄. `npx expo lint`는 실행하지 않았다.

---

## 20. UX-6c (일정 작성 H6·기록 작성 "사진 먼저" H7·입력 화면 공통 틀 — 프론트만)

> 근거: `architecture/34_execution_spec_ux6c_entry_forms.md`. 기준 커밋 `a5f57e0`(UX-6b 배포 시점).
> 범위: 프론트만. 백엔드 변경 없음. **아직 커밋하지 않음**(사용자 지시 — 보고만).

### 20-1. 무엇을 고쳤나
- **입력 틀 통일(P1)** — `schedule/new`·`schedule/[id]`가 `SidePanel` 직접 호출 대신
  `components/ledger/EntryContainer`를 가져다 쓰도록, `diary/new`·`diary/[id]`도 같은 컨테이너
  안에서 그리도록 바꿨다(보기·편집 모두, P18). `app/_layout.tsx`의 `diary/new`·`diary/[id]`
  옵션을 `schedule/*`와 같은 `transparentModal`+`slide_from_right`+`headerShown:false`로 맞췄다
  (diary 두 항목만 — 그 밖 0줄).
- **`ScheduleForm.tsx` H6 재작성** — 제목 → 유형(SegmentedControl, P4) → 시간 카드(종일 토글+
  `FormCard`/`FormCardSep`, 웹은 `<input type=date/time>`, P5) → 참여자(`MemberChips`, P6: 초기값
  `subjects ∪ participants`) → (반복, 기존 값 있을 때만 읽기 전용 줄, P8) → 이벤트(`MoreRow` +
  `CollectionPicker`) → 공개 범위(`VisibilityChips`, P11) → 더 입력(장소·메모, P10) → 고정 저장
  (`FormFooter`, P3). **저장 본문에 `participantPersonIds`·`subjectPersonIds`(둘 다 선택한 참여자
  집합, P6)·`recurrenceRule`(`initial?.recurrenceRule ?? null`, P7)을 항상 포함** — 지금까지
  편집 저장마다 Hermes/Google이 채운 참여자·반복이 지워지던 결함을 고친다.
- **`DiaryForm.tsx` H7 모양 재작성** — 제목(선택) → 내용 → (편집만) 날짜 → 공개 범위 →
  더 입력(이벤트·태그, P10) → 고정 저장. 새 prop 3개 모두 선택: `header`(§2.1), `controlledRecordedOn`·
  `controlledCollectionId`(아래 20-2 참고) — 안 주면(편집 화면 그대로) 100% 기존 동작.
- **`components/form/*`**(P19, 신규) — `FieldLabel`·`FormCard`(+`FormCardRow`·`FormCardSep`)·
  `MoreRow`·`DateInput`·`TimeInput`·`VisibilityChips`·`MemberChips`·`FormFooter`.
- **`components/diary/NewDiaryPhotos.tsx`**(신규) — 3열 격자 하나가 두 단계를 그린다: `uploadStates`가
  없으면 고르는 중(✕로 빼기 + "＋ 사진", 최대 30장), 있으면 저장 후 업로드 상태(칸마다 진행률/실패
  + 다시 시도, 목업 `.ov`/`.prog`). 네이티브는 격자 대신 안내 한 줄(P12).
- **`lib/exifDate.ts`**(신규, P13) — JPEG APP1(Exif)에서 IFD0 → ExifIFD → `DateTimeOriginal`(0x9003),
  없으면 IFD0 `DateTime`(0x0132)만 읽어 날짜(YYYY-MM-DD)로 돌려준다. 패키지 없이 직접 파싱
  (`backend/.../PhotoMetaExtractor.java`를 참고해 "날짜만 필요하니 타임존 변환 없이 문자열의
  날짜 부분만 쓴다"로 단순화). 처음 128KB만 읽고, 어떤 입력에도 예외를 던지지 않는다.
- **`lib/pickImage.ts`에 `pickImagesWeb()` 추가**(기존 `pickImageWeb` 본문 diff 0) — 웹 파일
  선택기로 여러 장, 네이티브는 빈 배열.
- **`api/photo.ts`의 `uploadPhoto`에 선택 인자 `onProgress?`만 추가**(P16) — 바이너리 PUT의
  axios `onUploadProgress`에서 호출, 중복이라 PUT을 건너뛰면 바로 1. 기존 두 인자 호출부
  (`PhotoSection.tsx`의 `uploadPhotoToDiary` 래퍼, `QuickAddSheet.tsx`의 "사진만")는 그대로.
- **`app/diary/new.tsx` 전면 재작성**(P12~P15 전체 오케스트레이션) — 사진 선택(`pickImagesWeb`+
  `readExifDate`) → 촬영일/이벤트 제안(P14, 아래 배너) → **저장(①`useCreateDiary`로 글 생성) →
  업로드(②`uploadPhoto(file, diaryId, onProgress)`를 한 장씩, 진행률을 `NewDiaryPhotos`에 반영)**
  → 전부 성공하면 토스트 "기록을 저장했어요" + `router.back()`(③), 실패가 남으면 화면 유지 +
  칸별 다시 시도 + "닫기"(④). 사진이 없으면 ①만 하고 바로 닫는다. **`uploadPhoto(_, null)`은 이
  화면 어디에도 없다** — 기록 없는 사진을 먼저 올려 두는 방식은 쓰지 않는다(P15 핵심).

### 20-2. 임의로 정한 것
- **DiaryForm에 `header` 하나가 아니라 선택 prop 3개**(§2.1은 "header만 추가 가능"을 권장).
  P14(촬영일/이벤트 제안)가 "사진을 고른 뒤 날짜·이벤트를 폼에 되돌려 넣고, 그 현재값을 다시
  배너 조건 판단에 쓰는" **양방향** 상호작용이 꼭 필요한데, `header: ReactNode`는 정적 트리라
  이 되돌림 통로가 없다. 그렇다고 통째로 `key`를 바꿔 폼을 리마운트하면 이미 입력한 제목·내용이
  날아간다. 그래서 `controlledRecordedOn`·`controlledCollectionId`(`{value, onChange}` 쌍) 2개를
  더 추가해 "주면 그 값을 쓰고 안 주면(편집 화면) 지금처럼 내부 상태"로 만들었다 — 편집 화면은
  이 두 prop을 아예 안 넘기므로 동작이 100% 그대로다.
- **새 기록(H7)에는 날짜 입력 필드가 없다.** 목업에도 없고(촬영일로 자동/배너로만 정해짐),
  편집 화면에는 기존 데이터 보존을 위해 날짜 필드를 보인다(`!controlledRecordedOn`일 때만 렌더).
- **P14 "b+c 동시" 배너**는 두 제안이 같이 뜨면 문구를 한 버튼 쌍(넣기/아니요)으로 합쳤다(목업처럼).
  두 제안이 서로 다른 시점에 뜨는 드문 경우(예: 사진을 나눠서 두 번 추가)는 배너 두 개가 아니라
  그 때 살아있는 제안만 한 번에 하나씩 보인다 — 완전히 동시에 발생하는 흔한 경로만 목업과 맞췄다.
- **삭제 버튼 위치**(§2.2 "실행 세션이 고른다") — 저장 버튼 왼쪽의 텍스트 버튼으로 뒀다
  (`FormFooter`).
- **스크롤 밖 고정 저장**은 `position:absolute`(목업 `.fab-bottom`) 대신 `ScrollView(flex:1)` +
  고정 높이 `FormFooter`를 형제로 두는 flex 레이아웃으로 구현 — 키보드 회피·패딩 계산 없이
  항상 화면 하단에 붙고, 시각적으로는 "스크롤 밖 고정"과 동일하다.

### 20-3. 검증
- `npx tsc --noEmit`: 클린(에러 0).
- ① `ScheduleForm.tsx`의 `build()`가 `allDay`/시각 분기 **이전에** `participantPersonIds`·
  `subjectPersonIds`·`recurrenceRule`을 베이스 객체에 넣어 모든 저장 경로에서 항상 포함.
- ② `api/photo.ts` diff가 선택 인자·`onUploadProgress`·중복 시 `onProgress?.(1)` 세 줄뿐 — 기존
  두 인자 호출부(`PhotoSection`→`uploadPhotoToDiary`, `QuickAddSheet`의 "사진만") grep 확인.
- ③ `lib/pickImage.ts` diff가 `pickImagesWeb` 추가뿐 — 기존 `pickImageWeb` 본문 0줄.
- ④ `app/_layout.tsx` diff가 `diary/new`·`diary/[id]` 옵션 2곳뿐.
- ⑤ `/schedule/new?date=`·`?collectionId=`, `/diary/new?date=`·`?collectionId=`가 각각
  `initial.startedAt`/`recordedOn`·`collectionId`로 들어감(둘 다 유지).
- ⑥ `app/diary/new.tsx`의 `handleSubmit`이 `createMut.mutateAsync` 뒤에만 `uploadAll`을 부르고,
  `uploadPhoto(_, null)` 호출은 전체 파일에 0건(grep 확인).
- ⑦ `lib/exifDate.ts`의 `readExifDate`가 `looksLikeJpeg` 실패 시 바로 null, 전체가 `try/catch`로
  감싸여 어떤 예외도 바깥으로 안 나간다.
- 허용 파일(§3) 밖 변경 없음 — `git status` 기준 수정 파일은 §3 "수정"·"재작성" 목록과 정확히
  일치(`api/*`는 `photo.ts`만), 금지 목록(`backend/**`·`components/ui/*`·`components/ledger/*`
  (`EntryContainer` 포함)·`components/calendar/*`·`components/event/*`·`components/home/*`·
  `components/standby/*`·`PhotoSection.tsx`·`DiaryDetail.tsx`·`CollectionPicker.tsx`·
  `TagPicker.tsx`·`ChipGroup.tsx`·`QuickAddSheet.tsx`·`app/transaction/*`·`app/(tabs)/*`·
  `constants/*`·`store/*`·`package.json`)는 diff 0줄. `npx expo lint`는 실행하지 않았다.

## 21. S5 완료 (2026-12, 앱 내 알림 — 벨·최소 알림 화면)

> 근거: `architecture/35_execution_spec_ledger_stage5_notifications.md`. 기준 커밋 `347cf8a`(UX-6c 배포 시점).
> 범위: 백엔드(V12, `notification` 도메인, 거래·공유 훅) + 프론트(벨·목록·설정). 의존성 추가·린트 실행 금지.
> **아직 커밋하지 않음**(사용자 지시 — 구현·보고만).

### 21-1. 무엇을 만들었나

- **`V12__notification.sql`** — 15 §6 초안 그대로. `notification` 테이블(BaseEntity 미상속 예외,
  `refresh_token`과 같은 축) + `person_setting`에 `notify_shared_spend`/`notify_min_amount` 2컬럼.
- **`com.familyos.notification` 패키지(신규)**:
  - `entity/Notification.java`·`NotificationType.java` — `@SQLRestriction("deleted_at IS NULL")`로
    조회 시 soft-delete 자동 필터, `cancel()`이 `deletedAt` set + `dedupeKey` NULL(N8).
  - `repository/NotificationRepository.java` — 목록(cursor·unread, 기존 `(:param is null or ...)` JPQL
    관례), 개수, 단건(본인·보임), dedupe 존재 확인, "아직 안 보이는" 거래별 알림 조회.
  - `event/TransactionSavedEvent.java`·`TransactionDeletedEvent.java`·`GrantChangedEvent.java` — N4.
  - `service/NotificationService.java` — 조회·읽음(본인, `FamilyContext`) + 생성 메서드 4개
    (`sharedSpend`·`limitWarning`·`grantChanged`·`cancelPendingForTransaction`, 리스너 전용·
    `FamilyContext` 미의존). 메시지 조사(가/이, 을/를, 으로/로)는 프론트 `lib/josa.ts`와 같은 규칙을
    백엔드에 포팅한 private 헬퍼로 직접 계산(N11 — 문장은 서버가 생성 시점에 고정 저장).
  - `service/NotificationListener.java` — `@TransactionalEventListener(AFTER_COMMIT)` +
    `@Transactional(REQUIRES_NEW)`, 전부 try/catch로 WARN 로그만(N3).
  - `channel/NotificationChannel.java`·`InAppChannel.java`(N14, no-op) ·
    `controller/NotificationController.java`·`dto/NotificationResponse.java`(N12).
- **`TransactionService.create`/`update`** — `warnings` 계산 뒤 `TransactionSavedEvent` 발행
  (`created`=true/false). **`delete`** — soft-delete 뒤 `TransactionDeletedEvent` 발행. 공개 메서드
  시그니처·반환값은 그대로, 생성자에 `ApplicationEventPublisher`만 추가.
- **`AccountGrantService.put`/`delete`** — 값이 실제로 바뀌었을 때만(기존 canSpend/canViewAll/
  monthlyLimit와 비교) `GrantChangedEvent` 발행(ADDED/CHANGED/REMOVED). 생성자에
  `ApplicationEventPublisher`만 추가.
- **`LedgerAccessPolicy`** — `viewerFor(familyId, personId)` 추가(N6), `viewer()`는 이것에 위임.
  `isParent`는 이제 (self 포함) 멤버십 스캔에서 계산한다(아래 21-2).
- **`PersonSetting`/`PersonSettingResponse`/`PersonSettingService`/`MeSettingsController`** —
  `notifySharedSpend`/`notifyMinAmount` 2필드 + 새 요청 DTO `UpdateNotificationSettingRequest` +
  `PUT /api/v1/me/settings/notifications`(N13).
- **`SecurityConfig`**: 확인만 — `anyRequest().authenticated()`가 이미 새 경로를 다 덮어 diff 0.
- **프론트**: `api/notification.ts`(`useUnreadCount` 30초 폴링·백그라운드 끔, `useNotifications(cursor)`,
  `useMarkRead`, `useReadAll`), `domain/notification.ts`, `components/notification/{NotificationBell,
  NotificationList,NotificationPopover}.tsx`, `app/notifications.tsx`(+`app/_layout.tsx` 스택 항목 1개),
  `components/ui/AppHeader.tsx`(선택 prop `actions`만 추가), `components/AppTabBar.tsx`(레일·사이드바
  위쪽에 벨), `app/(tabs)/index.tsx`(홈에 `actions={<NotificationBell/>}`), `app/(tabs)/ledger.tsx`
  (`seg=accounts` 매핑 한 줄), `app/settings.tsx`+`api/settings.ts`("알림" 섹션 + `useUpdateNotificationSettings`).

### 21-2. 임의로 정한 것

- **`viewerFor`의 `isParent`는 멤버십 스캔, `viewer()`의 `isParent`는 그대로 AuthUser 클레임** —
  처음에는 `viewer()`가 `viewerFor()`에 완전히 위임하게 짜서 self의 `isParent`도 멤버십 스캔 결과를
  쓰게 했었다. 리뷰어 서브에이전트가 이를 CONCERN으로 짚었다 — "동작 같음"(N6)이 보장이 아니라
  가정이 되어 버렸고(로그인 중 역할이 바뀌어 토큰이 안 바뀐 극단적인 경우 결과가 달라질 수 있음),
  실제로 `AccountGrantServiceTest`가 멤버십을 빈 리스트로 mock하면서도 `AuthUser.isParent()`에만
  의존해 통과하던 과거 동작이 깨졌었다(그래서 그 테스트의 `@BeforeEach` mock에 실제 멤버십 3명을
  채워야 했다). 고쳤다: `viewer()`는 `viewerFor()`의 결과를 그대로 쓰되 `isParent`만
  `AuthUser.isParent()`로 덮어써 반환한다(`LedgerAccessPolicy.java:54-63`) — self 조회는 S5 이전과
  **한 글자도 다르지 않은** 동작이 되고, `viewerFor(familyId, personId)`로 임의의 다른 사람을 조회할
  때만(알림 리스너의 "받는 사람" 판정 등, AuthUser가 없는 경우) 멤버십 스캔으로 계산한다.
  `AccountGrantServiceTest`의 멤버십 fixture 보강은 그대로 남겨뒀다(더 현실적인 데이터라 해될 것이
  없다).
- **기존 단위테스트 생성자 호출 보정** — `TransactionService`/`AccountGrantService` 생성자에
  `ApplicationEventPublisher`가 추가되어 `TransactionServiceTest`·`AccountGrantServiceTest`의
  `new XxxService(...)` 호출이 컴파일되지 않았다. 두 테스트에 `@Mock ApplicationEventPublisher`를
  추가해 전달하기만 했다(새 동작의 검증은 신규 통합테스트가 맡는다).
- **Jackson 3(`tools.jackson.*`) 사용** — 이 저장소는 Spring Boot 4.1에서 Jackson 3로 전환되어
  `com.fasterxml.jackson.databind.ObjectMapper` 대신 `tools.jackson.databind.ObjectMapper`를
  써야 한다(기존 `HermesChatClient.java`의 선례를 그대로 따랐다). `readTree`/`writeValueAsString`은
  체크 예외가 없는 `RuntimeException`을 던지므로 그렇게 `catch` 했다.
- **payload_json의 "personName"** — SHARED_ACCOUNT_SPEND는 작성자(writer), LIMIT_*·GRANT_CHANGED는
  각각 한도 소유자/공유를 준 사람(actor) 이름을 넣었다(N11이 필드명만 정하고 "어느 사람"인지는
  문장 구성에 맡겼다). 지금 단계에서는 `message` 외 payload 필드를 API가 노출하지 않으므로
  영향이 없다.
- **GRANT_CHANGED의 ADDED/CHANGED 문장을 하나로** — N11 예시는 "공유함"/"해제함" 두 문장만 주고
  "바뀜"(조건 변경) 전용 문장은 주지 않았다 — ADDED·CHANGED 모두 "공유했어요 · 쓰기 가능 · 월
  N원" 형식을 쓰기로 했다(최신 grant 상태를 다시 읽어 조립).
- **LIMIT_* 알림도 `transaction_id`를 채운다** — N8은 "그 거래"의 알림을 취소한다고만 하고
  LIMIT_*가 거래에 매여 있는지는 명시하지 않았다. 한도를 넘긴 바로 그 거래가 실행취소되면 그
  경고도 같이 취소돼야 자연스러워서, LIMIT_* 생성 시에도 트리거가 된 거래의 id를 채웠다
  (SHARED_ACCOUNT_SPEND와 동일 취급).
- **LIMIT_* dedupe 키의 "grantId"** — `LimitWarning`(S7, 수정 금지 파일)에는 grant의 PK가 없어,
  `AccountGrantRepository`로 (계좌, 작성자) 조합의 실제 `AccountGrant.id`를 다시 조회해 리터럴
  grantId로 썼다(스펙 문구 그대로 "{code}:{grantId}:{YYYY-MM}" 형식 유지, `LedgerLimitService`는
  읽기도 안 하고 그대로 둠).
- **알림 홈 헤더 벨 중복 가능성** — N17 문구("AppHeader에 actions 추가하고 홈만 넘긴다")를 그대로
  따랐다. 홈 화면은 모든 폭에서 `AppHeader`를 그리므로, 태블릿·데스크톱·와이드에서는 레일/사이드바
  벨(`AppTabBar`)과 홈 헤더의 벨(`AppHeader.actions`)이 동시에 보일 수 있다. 목업 정합(F1·F7·G3)은
  스펙이 명시적으로 UX-7로 미룬 범위라 지금은 손대지 않았다. **(21-4 problems/31 N1에서 해소**
  — `breakpoint === 'mobile'`일 때만 `actions`를 넘기도록 고쳐, 태블릿 이상에서는 레일 벨만
  보인다.**)**

### 21-3. 검증

- `./gradlew test`: 235건 중 3건 실패 — 전부 기존 `GoogleSyncConflictTest`(스펙 24 O8, C-4에서 처리
  예정이라고 명시된 예외). S5로 인한 추가 실패 없음.
- `./gradlew integrationTest`: 69건 중 18건 실패 — 전부 `TransactionQueryMapperIntegrationTest`·
  `TagRepositoryIntegrationTest`·`MyBatisMapperIntegrationTest`(S5 수정 범위 밖, `webEnvironment=NONE`
  기본값에서 `TelegramActorResolver`의 `HttpServletRequest` 의존성이 못 풀리는 기존 결함 —
  `git stash`로 S5 변경을 전부 제거한 기준 커밋에서도 **동일하게 18건 실패**함을 직접 확인해 S5와
  무관함을 검증했다). §1.4의 통합테스트 9건(`NotificationIntegrationTest` 8건 +
  `NotificationListenerFailureIntegrationTest` 1건, 8번은 `@MockitoBean`으로 `NotificationService`를
  바꿔치기해야 해서 별도 클래스로 분리)은 **모두 통과**.
- `npx tsc --noEmit`: 클린(에러 0). (새 라우트 `app/notifications.tsx` 타입을 인식시키려 Expo 개발
  서버를 짧게 띄워 `.expo/types/router.d.ts`만 재생성하고 즉시 종료 — 코드 변경 아님.)
- 자가 확인:
  - ① `TransactionService`의 `list`/`get`/`create`/`update`/`linkToCollection`/`delete` 시그니처·
    반환형 모두 기존과 동일(생성자만 변경).
  - ② `TelegramService.java` diff 0(`git status`로 미수정 확인).
  - ③ `NotificationListener`의 세 핸들러 모두 `@TransactionalEventListener(AFTER_COMMIT)` +
    `@Transactional(REQUIRES_NEW)` + 전체 try/catch(WARN 로그, 재던지지 않음).
  - ④ `NotificationRepository`의 목록·개수·단건·read-all 대상 쿼리가 모두 `familyId`+
    `recipientPersonId`+`visibleAfter <= now` 조건을 명시하고, `deleted_at IS NULL`은 엔티티의
    `@SQLRestriction`이 모든 쿼리에 자동 적용.
  - ⑤ `viewer()` 동작 — `LedgerAccessPolicyTest`(T1 매트릭스 포함) 전부 통과(+ `isParent`는 AuthUser
    클레임 그대로 반환하도록 명시적으로 보정, 21-2 참고).
- 리뷰어 서브에이전트(§6.2 체크리스트 12항목): **11 PASS + 1 CONCERN**(9번, `viewerFor`/`viewer()`의
  `isParent` 산출 방식). CONCERN은 `LedgerAccessPolicy.viewer()`가 `isParent`만 AuthUser 클레임으로
  덮어쓰도록 고쳐 해결(21-2). 그 외 11항목(금지영역 diff 0, 이벤트 발행 위치·시그니처, 리스너 속성,
  SHARED_ACCOUNT_SPEND·LIMIT_*·GRANT_CHANGED 조건, 취소, API 조건, V12 DDL, 프론트 폴링·무효화·배지·
  seg 이동, AppHeader diff)은 전부 PASS. 부가 지적 2건(설정 화면 금액 입력 디바운스 없음 — 키 입력마다
  PUT, 기능상 문제는 아님 / `NotificationChannel`·`InAppChannel`이 어디서도 호출되지 않음 — N14가
  의도한 스캐폴딩이라 의도한 그대로)은 고치지 않고 기록만 남긴다.
- 허용 파일(§3) 밖 변경 없음 — `git status` 기준 수정·신규 파일이 §3 목록과 정확히 일치(표준 제외 3종
  `backend/.gradle` lock·`backend/bin/`·`frontend/eslint.config.js` 제외). 금지 목록
  (`integration/**`·`LedgerLimitService.java`·매퍼 XML·`build.gradle`·프론트 금지 컴포넌트)은 diff 0.

### 21-4. 재검증(problems/31) 수정 — 2개 파일만

- **B1** — `NotificationService.limitWarning`이 LIMIT_NEAR/EXCEEDED 문장·`payload.personName`에
  (받는 사람=계좌 소유자인) `ownerName` 대신 **실제로 그 계좌를 쓴 사람**(`writerPersonId`,
  `nameOf(writerPersonId)`)을 쓰도록 고쳤다 — 예: "아빠의 신한카드 사용액이 한도의 80%예요
  (8,000 / 10,000원)". 받는 사람(알림 수신자)은 그대로 계좌 소유자(`ownerId`)다 — 문장의 주어만
  바뀌었다. 관련 통합테스트(`NotificationIntegrationTest`)에는 LIMIT_* 문장 검증이 없어서
  (SHARED_ACCOUNT_SPEND 쪽에만 `contains("4,500원 썼어요")` 검증이 있음) 테스트 파일은 건드리지
  않았다.
- **N1** — `app/(tabs)/index.tsx`에서 홈 `AppHeader`의 `actions`(벨)를
  `breakpoint === 'mobile'`일 때만 넘기도록 고쳤다(`actions={breakpoint === 'mobile' ? <NotificationBell/> : undefined}`)
  — 태블릿·데스크톱·와이드는 `AppTabBar`의 사이드바·레일 벨만 보인다(21-2 "홈 헤더 벨 중복 가능성"
  항목 해소).
- 검증: `./gradlew test` 235건 중 3건 실패(기존 `GoogleSyncConflictTest`뿐), 신규
  `NotificationIntegrationTest`(8건)·`NotificationListenerFailureIntegrationTest`(1건) 전부 통과,
  `npx tsc --noEmit` 클린. 이번에 바뀐 파일은 정확히 2개
  (`backend/src/main/java/com/familyos/notification/service/NotificationService.java`,
  `frontend/src/app/(tabs)/index.tsx`).

---

## 22. S6 완료 (2026-12-14, 거래 이력·소유자 수정·삭제 복원)

> 근거: `architecture/36_execution_spec_ledger_stage6_history_restore.md`. 기준 커밋 `34c57e3`
> (S5 problems/31 수정 배포 시점). 범위: 백엔드(V13, `ledger/history` 도메인, 복원, 소유자-수정 잠금,
> 소유자 알림) + 프론트(변경 내역 화면, 소유자-수정 잠금 UI). 의존성 추가·린트·Expo 개발 서버 실행 금지.
> **아직 커밋하지 않음**(사용자 지시 — 구현·보고만).

### 22-1. 무엇을 만들었나

- **`V13__transaction_history.sql`** — architecture/15 §6 초안 그대로. `transaction_history` 테이블
  (BaseEntity 미상속 예외, 영구 보존, 기존 거래 백필 없음).
- **`com.familyos.ledger.history` 패키지(신규)**:
  - `HistoryAction`·`ChangedVia` enum, `TransactionHistory` 엔티티(소프트삭제 없음, 영구),
    `TransactionHistoryRepository`(`findByFamilyIdAndTransactionIdOrderByChangedAtAsc`).
  - `dto/TransactionSnapshot`·`TransactionHistoryItemResponse`·`LedgerHistoryResponse` — 스냅샷 17필드,
    이력 응답 DTO(계좌·카테고리·태그 **이름은 변경 당시 스냅샷**).
  - `TransactionHistoryService` — `snapshotOf`(현재 엔티티→스냅샷) · `record`(diff 계산, 변경 없으면
    기록 안 함, `changedFields` 반환) · `historyFor`(H14, 단건·삭제거래 포함·권한 판정 404) ·
    `historyList`(H15, 목록). **로그 호출 0건**(H10, grep으로 확인).
- **`com.familyos.ledger.dto.DeletedTransactionRow`·`LedgerHistoryRow`** — 복원·이력목록용 MyBatis row
  (계좌는 **삭제된 것까지 포함**해 조인).
- **`mapper/TransactionRestoreMapper`(+XML, 신규)** — `findDeletedTransaction`·`restoreTransaction`·
  `restoreTagLinks`·`searchHistory` 4개 SQL. 전부 `family_id` 직접 명시(H13) +
  `MyBatisFamilyIdConventionTest`에 등록.
- **`LedgerAccessPolicy`** — `EditRole`(AUTHOR/OWNER) enum, `AccountOwnerInfo` record(`of(Account)`
  팩토리 — JPA 로드분과 MyBatis 원시 row 양쪽에서 재사용), `editRole(createdBy, source, target, viewer)`
  (H2 — **생성자 조건 없음**, author 또는 계좌소유자/가족계좌 부모).
- **`LedgerRejectReason`** — `OWNER_EDIT_RESTRICTED`·`RESTORE_EXPIRED`·`RESTORE_REFERENCE_GONE` 추가.
- **`TransactionRow`/`TransactionResponse`** — `modifiedBy`(row)·`editRole`/`modifiedBy`(response) 추가
  (하위호환 생성자 유지).
- **`TransactionQueryMapper.xml`** — `searchRows`/`findVisibleRow`에 `modifiedBy` 컬럼 1개 추가(그 외
  변경 없음).
- **`TransactionService`** — 생성자에 `TransactionRestoreMapper`·`TransactionHistoryService` 추가.
  `update`/`delete`가 `visibilityGuard.assertCanEdit` 대신 `policy.editRole(...)` 사용(H3), OWNER 수정 시
  6개 필드 잠금 검증(H4, 422) + 한도경고·계좌재검증 스킵(H5). `create`/`update`/`delete`가 같은 트랜잭션
  안에서 `historyService.record(...)` 호출(H8), `create`는 Hermes발 거래만 `changedVia=HERMES`(H9).
  신규 `restore(id)`(H11, 9단계: 조회→권한→30일창→참조생존→계좌재검증(author만)→복원→태그복원(H12,
  10초창)→이력기록→단건조회형 응답). OWNER 수정·삭제 시에만 `TransactionModifiedByOwnerEvent` 발행.
- **`CollectionItemService.linkItems`** — 생성자에 `TransactionHistoryService` 추가, 연결 변경 전후
  스냅샷으로 `historyService.record(...)` 호출(이벤트연결도 이력에 남음).
- **`TransactionController`** — `GET /transactions/history`·`GET /transactions/{id}/history`·
  `POST /transactions/{id}/restore` 3개 엔드포인트 추가.
- **`NotificationType`** — `TX_EDITED_BY_OWNER`·`TX_DELETED_BY_OWNER` 추가. **`TransactionModifiedByOwnerEvent`**
  (신규, H17) — S5 리스너와 **텍스트상 분리된** `NotificationListener.onTransactionModifiedByOwner` 전용
  메서드가 처리(AFTER_COMMIT). `NotificationService.transactionModifiedByOwner(...)` — 수신자=작성자,
  발신 조건=OWNER가 수정/삭제했을 때만, H16 문장 생성.
- **프론트**: `domain/ledger.ts`(`editRole`/`modifiedBy`, `HistoryAction`/`TransactionHistoryItem`/
  `LedgerHistoryItem`/`CHANGED_FIELD_LABEL`), `api/ledger.ts`(`useTransactionHistory`·`useLedgerHistory`·
  `useRestoreTransaction`), `components/ledger/TransactionHistoryList.tsx`(신규),
  `app/ledger-history.tsx`(신규 — 변경 내역 화면, 커서 페이지네이션, `[복원]`),
  `components/ledger/TransactionEntry.tsx`(`ownerEdit?` prop — 잠금 배너 + no-op 콜백으로 유형/계좌/
  visibility 잠금, `children` 슬롯), `TransactionDetailBody.tsx`(`editRole==null`→404 안내,
  `ownerEdit` 계산, 변경이력 접이식 섹션), `TxRow.tsx`("{이름}가 수정" 배지), `NotificationList.tsx`
  (`TX_DELETED_BY_OWNER`→`/ledger-history` 이동), `app/(tabs)/ledger.tsx`(변경내역 아이콘 버튼),
  `app/_layout.tsx`(`ledger-history` 스택 등록).

### 22-2. 임의로 정한 것

- **update/delete의 계좌 조회는 alive-only, restore만 삭제포함** — H11은 "계좌는 삭제된 것까지 조회"를
  복원 흐름에서만 명시한다. update/delete는 기존 `accountRepository`(alive-only) 그대로 썼다 — "소유자가
  나중에 계좌가 삭제된 거래를 수정/삭제하려는" 경우는 §1.4 10건 어디에도 없어 범위 밖으로 판단했다(그
  계좌가 삭제됐으면 `AccountOwnerInfo.of(null)`이 되어 editRole이 OWNER로 못 잡히므로, 이 경우 author만
  수정 가능 — 더 보수적인 쪽으로 자연히 수렴해 안전하다).
- **프론트 소유자-수정 잠금은 `disabled` prop이 아니라 no-op 콜백 주입** — `SegmentedControl`·
  `AccountPicker`·`VisibilitySelector`가 전부 금지 파일(`components/ui/*`, `components/ledger/*` 중
  §3 미포함분)이라 내부를 못 고친다. 부모(`TransactionEntry`)가 `onChange`만 `locked ? ()=>{} : 실제핸들러`로
  바꿔치기했다. `VisibilitySelector`는 visibility 칩과 memo/태그/이벤트연결 콜백을 함께 묶고 있어
  visibility `onChange`만 무력화하고 나머지는 살려뒀다(잠긴 건 6필드뿐이므로). 시각적 흐림(`opacity:0.5`)은
  유형 세그먼트·계좌 선택 둘레에만 둘러, `VisibilitySelector` 전체를 흐리면 여전히 편집 가능한
  memo/태그가 흐려 보이는 모순을 피했다 — 목업 정합은 스펙이 명시한 대로 UX-7로 미룬다.
  (`Toggle`의 `disabled`는 그 컴포넌트가 공식으로 지원하는 prop이라 그대로 썼다.)
- **`TransactionEntry.buildBody()`가 `subjectPersonId`를 항상 안 보내는 기존 결함은 그대로 둠** —
  이번에 코드를 읽다 발견했다(폼이 텔레그램 등 다른 경로로 지정된 subjectPersonId를 앱에서 재수정할 때
  마다 조용히 null로 되돌릴 수 있다). S6 범위 밖이라 고치지 않고 여기 기록만 남긴다.
- **CLAUDE.md BaseEntity 미상속 예외 목록에 `notification`도 함께 추가** — S6이 요구한 건
  `transaction_history` 추가뿐이지만, S5 때 `notification`이 빠져 있던 걸 이번에 같이 채웠다(기회적 수정,
  해될 것 없음).
- **`frontend/src/domain/notification.ts`의 `NotificationType` 유니언 확장은 §3 목록엔 없지만 필요한
  연쇄 변경** — `NotificationList.tsx`에서 `n.type === 'TX_DELETED_BY_OWNER'` 비교가 타입체크를 통과하려면
  필요했다(S5 선례와 동일한 패턴 — 공유 타입에 새 값을 추가하지 않으면 컴파일이 깨지는 경우).
- **자가확인②의 "1개 컬럼"을 "하나의 새 컬럼 개념을 두 SELECT에 일관되게"로 해석** — `TransactionQueryMapper.xml`의
  `searchRows`·`findVisibleRow` 둘 다 목록·단건 조회 양쪽에 쓰이므로, `modifiedBy` 컬럼식을 두 곳 모두에
  추가했다(한 줄짜리 diff가 아니라 두 SELECT에 똑같은 패턴이 반복됨) — "컬럼 하나"라는 스펙 의도(= 새 개념
  하나, 기존 로직 안 건드림)는 지켰다고 판단했다.
- **리뷰어 CONCERN(8번) 수정 — 실행취소 제외를 분기 안이 아니라 WHERE 전체에 거는 top-level `AND NOT`으로
  뺐다** — 원래 `searchHistory`는 "60초 내 자기 삭제 제외" 조건을 (b)"아직 삭제된 지 30일 이내인 내 거래"
  분기 안에만 넣어서, (a)"남이 내 거래/내가 소유한 계좌 거래를 바꿈" 분기로는 작성자의 실행취소가 그대로
  샜다(계좌 소유자가 작성자의 실행취소를 보게 됨). H15 원문("실행 취소는 뺀다")은 "누가 목록을 보든"이라는
  전제로 읽는 게 맞다고 판단해, 두 분기의 OR보다 먼저 거는 전역 제외로 옮겼다(분기 b 안의 중복 조건은
  제거). 재현 테스트를 `변경내역목록은_남의변경과_내_삭제를_보여주고_실행취소는_뺀다`에 추가했다(계좌
  소유자 시점에서도 같은 단언).

### 22-3. 검증

- `./gradlew test`: 236건 중 3건 실패 — 전부 기존 `GoogleSyncConflictTest`(S5·S6와 무관, 스펙 24 O8/C-4
  처리 예정으로 이미 알려진 예외). S6로 인한 추가 실패 없음.
- `./gradlew integrationTest`: 83건 중 18건 실패 — 전부 기존 `TransactionQueryMapperIntegrationTest`·
  `TagRepositoryIntegrationTest`·`MyBatisMapperIntegrationTest`(S5에서 이미 `git stash`로 S6/S5 변경과
  무관함을 확인한 바로 그 `webEnvironment=NONE`/`TelegramActorResolver` 기존 결함, S6 범위 밖). §1.4의
  신규 통합테스트 14건(`TransactionHistoryIntegrationTest` 12건 + `TransactionHistoryFailureIntegrationTest`
  2건)은 **전부 통과**.
- `npx tsc --noEmit`: 클린(에러 0). 새 라우트 `app/ledger-history.tsx`는 Expo 개발 서버를 켜지 않고
  problems/31 N3 선례대로 `router.push('/ledger-history' as never)`로 우회(§3이 이번에도 개발 서버 실행을
  금지).
- 자가 확인(§4 ①~⑤, 전부 grep/git diff로 직접 재확인):
  - ① `TransactionService`의 `list`/`get`/`create`/`update`/`linkToCollection`/`delete` 시그니처·반환형
    모두 기존과 동일(생성자에 `TransactionRestoreMapper`·`TransactionHistoryService`만 추가, `restore`는
    신규 메서드). `backend/src/main/java/com/familyos/integration/**` diff 0.
  - ② `TransactionQueryMapper.xml` diff는 `searchRows`/`findVisibleRow`의 `modifiedBy` 컬럼식 추가뿐
    (22-2 해석 참고), 그 외 변경 없음. `TelegramService.java`(정확한 경로
    `integration/telegram/service/TelegramService.java`) diff 0. `LedgerAccessFragments.xml`·
    `TransactionStatisticsMapper.xml`·`build.gradle` diff 0.
  - ③ `TransactionRestoreMapper.xml`의 4개 SQL 전부 `family_id` 직접 명시 + `MyBatisFamilyIdConventionTest`
    `KNOWN_MAPPERS`/`@ValueSource`에 등록.
  - ④ `grep -rn "log\.\|Logger\|System.out\|printStackTrace" ledger/history/` → 0건(H10 — 이력 JSON
    로그 금지).
  - ⑤ `LedgerAccessPolicy.editRole`은 `createdBy` 동일성과 `isOwnerOrFamilyParent`만 검사 —
    기존 `canManage`가 쓰는 `isCreator` 헬퍼를 참조하지 않음(H2 — 생성자 조건 없음 확인).
- 리뷰어 서브에이전트(§6.2 체크리스트 12항목): **11 PASS + 1 CONCERN**(8번 — `TransactionRestoreMapper.xml`의
  `searchHistory`에서 "60초 내 자기 실행취소 제외"가 (b)삭제-목록 분기에만 걸려 있고, (a)"남이 내
  거래를 바꿈" 분기에는 안 걸려 있어서, **계좌 소유자(작성자 아님)가 목록을 볼 때** 작성자의 실행취소
  DELETE가 그대로 보이는 구멍 발견). CONCERN은 아래 22-2에 기록하고 즉시 고쳤다. 그 외 11항목(금지영역
  diff 0·`TelegramService`/`TransactionService` 시그니처, editRole AUTHOR/OWNER/null·마스킹 행 제외,
  소유자-수정 6필드 잠금+한도/계좌재검증 스킵, 같은 트랜잭션 이력기록 6곳+no-op스킵+이름스냅샷+changed_via,
  이력 로그 금지, 복원 9단계+태그10초창, family_id+컨벤션테스트 등록, 이력조회 권한, 소유자-알림 분리
  리스너+문구+이동, `TransactionQueryMapper.xml` diff 범위, 프론트 잠금+복원무효화, V13 DDL)은 전부 PASS.
  부가 지적 2건도 고쳤다: `TransactionHistoryList.tsx`의 `formatFieldValue`가 `type`(거래유형)·
  `subjectPersonId` 케이스가 없어 작성자 본인의 유형 변경 이력이 "- → -"로 보이던 문제, `ledger-history.tsx`에서
  만료돼 `canRestore=false`인 DELETE 행을 눌러도 여전히 `/transaction/[id]`(이미 삭제된 거래라 404)로
  이동하던 문제(둘 다 `action==='DELETE'`면 상세 이동 자체를 막도록 통일).
- 허용 파일(§3) 밖 변경 없음 — `git status` 기준 수정 24개·신규 10개 파일이 §3 목록과 정확히 일치
  (표준 제외 3종 `backend/.gradle` lock·`backend/bin/`·`frontend/eslint.config.js` 제외).
  CONCERN 수정은 모두 이미 신규 파일로 포함된 `TransactionRestoreMapper.xml`·
  `TransactionHistoryIntegrationTest.java`·`TransactionHistoryList.tsx`·`ledger-history.tsx` 안에서
  끝나 §3 파일 목록이 늘지 않았다.
- CONCERN 수정 후 재검증: `./gradlew test` 236건 중 3건 실패(여전히 `GoogleSyncConflictTest`뿐),
  `./gradlew integrationTest` 83건 중 18건 실패(여전히 같은 기존 집합뿐, 신규 14건 전부 통과 —
  8번 구멍을 재현하는 새 단언 포함), `npx tsc --noEmit` 클린. 리그레션 없음.

### 22-4. 1차 재검증(problems/32) B1·B2 수정

- **B1** — `TransactionHistoryService.historyFor`가 이력 스냅샷의 `sourceAccountName`/`targetAccountName`을
  거래 상세와 같은 기준(`policy.canSee`, alive 여부)으로 가리지 않던 문제. `readJsonMasked`를 추가해
  before/after JSON을 `ObjectNode`로 파싱한 뒤 각 계좌 id를 다시 조회해 못 보면 이름만 `null`로
  덮어쓴다(id는 유지). 프론트 `TransactionHistoryList.tsx`에 `accountNameOrMasked`를 추가해 이름이
  없고 id가 있으면 "볼 수 없는 계좌"로 표시. 재현 테스트 1건 추가(`이력의_계좌이름은_볼_수_없으면_가려지고_볼_수_있으면_보인다`).
- **B2** — `TransactionEntry.buildBody()`가 소유자 수정(locked) 때 잠긴 6필드를 폼 상태로 보내 저장값과
  어긋나면 422가 나던 문제(특히 `subjectPersonId`는 폼에 입력 UI 자체가 없어 항상 보내지 않아 매번
  지워졌다). `locked`면 6필드(유형·출금·입금·공개범위·공유토글·대상인물)를 모두 `initial`(저장된 값)
  그대로 보내도록 고쳤고, `subjectPersonId`는 locked 여부와 무관하게 항상 `initial?.subjectPersonId ?? null`로
  보낸다(작성자 본인 수정에서도 조용히 지워지던 기존 결함을 함께 고쳤다). `TransactionInitial`에
  `subjectPersonId` 추가, `TransactionDetailBody`가 `t.subjectPersonId`를 넘기도록 수정.
  `domain/ledger.ts`의 `TransactionCreate.subjectPersonId`는 이미 선택 필드로 있어 변경 불필요(확인만).
- 검증: `./gradlew test` 236건 중 3건 실패(`GoogleSyncConflictTest`뿐), `./gradlew integrationTest`
  84건 중 18건 실패(기존 집합과 동일 — B1 테스트 1건 추가로 신규 15건 전부 통과), `npx tsc --noEmit` 클린.
  변경 파일은 모두 기존 §3 목록 안(새 경로 추가 없음): `TransactionHistoryService.java`,
  `TransactionHistoryIntegrationTest.java`, `TransactionHistoryList.tsx`, `TransactionEntry.tsx`,
  `TransactionDetailBody.tsx`.
- **임의 결정** — B1 재현 테스트는 problems/32 문서가 적은 그대로("엄마 PERSON 계좌 A를 아빠에게
  공유")가 아니라 A를 FAMILY(공용) 계좌로 바꿔 구성했다. `LedgerAccessPolicy.usability`의
  `transferSource`는 공용 계좌이거나 계좌 소유자 본인일 때만 허용되고 `canSpend` grant만으로는 TRANSFER의
  출금측이 될 수 없다(06-auth-design §4-5 "TRANSFER | owner, 공용, [L1]" — grantee 없음). 문서가 적은
  그대로는 애초에 `transactionService.create`가 422 `ACCOUNT_NOT_USABLE`로 막아 테스트를 만들 수 없었다.
  FAMILY 계좌로 바꾸면 "A가 FAMILY + 엄마가 부모 → 엄마는 OWNER(작성자 아님)"이라는 검증하려는 조건은
  그대로 유지되면서 실제로 거래를 만들 수 있다 — 고치려는 운영 코드(B1)는 이 구성 선택과 무관하다.

---

## 23. UX-7 완료 (2026-12-14, 알림 센터·변경 내역·거래 상세 모양 맞추기)

> 근거: `architecture/37_execution_spec_ux7_notifications_history_detail.md`. 기준 커밋 `9f0f12e`
> (S6 배포 시점, problems/32 B1·B2 포함). 목업: `개선 검토/mockup/{index.html,desktop.html,style.css}`.
> 범위: 프론트 위주 + 백엔드 작은 추가 2건(알림 응답 3필드, 변경 내역 목록 before/after). 마이그레이션
> 없음. 의존성 추가·린트·Expo 개발 서버 실행 금지. **아직 커밋하지 않음**(사용자 지시 — 구현·보고만).

### 23-1. 무엇을 만들었나

- **백엔드 §1.1(U3·U4)** — `NotificationResponse`에 `actorPersonId`·`actorName`·`detail` 추가(payload의
  `actorPersonId`/`personName`/`detail` 키를 꺼낸다, 기존 행은 키가 없어 전부 null). `NotificationService`:
  `sharedSpend`는 memo→카테고리명 순으로 `detail` 채움(새 `CategoryRepository` 의존성 추가), `limitWarning`은
  문장에서 숫자를 빼고 `detail`로(`"used / limit원"`), `grantChanged`는 `actorPersonId`만 추가,
  `transactionModifiedByOwner`는 "거래의" 삭제 + 금액이 바뀌었을 때만 `detail`("전 → 후원"). `Map.of(...)`가
  null을 못 받아 새 private `payload(...)` 헬퍼(가변 맵, null 키는 건너뜀)를 추가. `TransactionModifiedByOwnerEvent`에
  `previousAmount`(nullable) 추가 — `TransactionService.update`의 소유자-수정 발행 지점만 `before.amount()`를
  넘기고 delete 발행 지점은 null(이벤트 생성자 인자 1개씩, 2곳).
- **백엔드 §1.2(U7)** — `TransactionRestoreMapper.xml`의 `searchHistory`에 `beforeJson`/`afterJson` select
  2컬럼 추가. `LedgerHistoryRow`/`LedgerHistoryResponse`에 같은 필드 추가. `TransactionHistoryService.historyList`가
  기존 private `readJsonMasked`(problems/32 B1)로 두 JSON을 가린 뒤 응답에 넣는다(같은 클래스라 접근 제한자
  변경 불필요).
- **백엔드 테스트** — `NotificationIntegrationTest`에 3건(공유지출 actor/detail, 한도80% 문장·detail,
  소유자수정 detail·"거래의" 없음), `TransactionHistoryIntegrationTest`에 2건(목록 UPDATE 행 before/after,
  B1과 같은 계좌 이름 가림이 목록에서도 적용). 기존 `TransactionHistoryFailureIntegrationTest`의 mock 스텁
  호출에 `any()` 1개 추가(이벤트 인자 변경에 따른 연쇄 수정).
- **프론트 벨(U1)** — `AppHeader`에 `showBell`(기본 true) 추가, 순서 [actions][🔍][links][🔔][아바타].
  `AppTabBar`의 사이드바·레일 벨(`bellWrap`)과 그 import 제거. 홈의 `actions={...NotificationBell}` 제거
  (AppHeader가 그림). 가계부·캘린더의 **데스크톱 전용 머리 줄**(AppHeader를 안 쓰는 분기)에는 🔍 다음에
  `<NotificationBell/>`을 직접 추가.
- **프론트 알림(U2·U5·U6·U14·U16)** — `domain/notification.ts`에 3필드 추가. `api/notification.ts`의
  `useNotifications`를 `useInfiniteQuery`로. `NotificationList.tsx` 전면 재작성 — 오늘/어제/이전 날짜 묶음
  카드, 굵은 이름(actorName이 message 접두사와 일치할 때만), 아바타(actorPersonId 있을 때만), 시각 규칙,
  `showLinks` prop(화면 true/팝오버 false), 수정 알림도 `/ledger-history`로(U5). `NotificationPopover.tsx`
  재작성 — 오른쪽 위 고정(top 56·right 24)·폭 410·아래 [모든 알림 보기]·[알림 설정 ⚙] 버튼(둘 다 닫고 이동).
  `NotificationBell.tsx` 배지를 목업 `.iconbtn .n`(18×18·top2·right0·dangerInk·다크 글자색 보정)에 맞춤.
- **프론트 변경 내역(U7·U8·U12·U13·U14)** — 신규 `lib/historyFormat.ts`(`actionLabel`·`accountNameOrMasked`·
  `formatFieldValue`·`timeText`·`actorPrefix`, D2 카드와 F3가 공용). `domain/ledger.ts`의
  `LedgerHistoryItem`에 `before`/`after` 추가, `api/ledger.ts`의 `useLedgerHistory`를 `useInfiniteQuery`로.
  `TransactionHistoryList.tsx`를 카드 모양으로 다시 씀(접힘 없이 최신순, 6개 넘으면 5개+[전체 보기], 아이콘
  CREATE＋/UPDATE✎/DELETE🗑/RESTORE↺, "{내가\|이름가} {동작}" · 시각, 바뀐 필드 최대 3줄+외N개, HERMES
  CREATE는 "텔레그램으로 입력"). `app/ledger-history.tsx` 재작성 — 안내 한 줄, 최근 30일/이전 묶음 카드,
  삭제 행 [복원]+"M월 d일까지 복원할 수 있어요", 삭제 행은 못 누름, `useInfiniteQuery`.
- **프론트 D2(U9·U10·U11·U15·U17)** — `lib/visibleTo.ts`에 `author?` 인자 + `people[]` 결과(기존 호출은
  `author` 생략 → `me` 기준으로 전과 동일). `components/ui/SegmentedControl.tsx`·
  `components/ledger/AccountPicker.tsx`·`components/ledger/VisibilitySelector.tsx`에 `locked?` 추가(🔒 +
  opacity 0.6 + `pointerEvents="none"`, 안 넘기면 기존과 동일 — `VisibilitySelector`는 공개 범위 칩 줄만).
  `TransactionEntry.tsx`: `ownerEdit`가 `authorPersonId`·`authorRole`·`authorLedgerShared`까지 들고 다니도록
  확장, 배너에 ✎ + 둘째 문장 굵게(+subjectJosa), 세 컨트롤에 `locked` prop 전달(no-op 콜백 패턴 제거), 잠금
  안내 한 줄, edit 모드는 "볼 수 있는 사람" 카드(아바타+`people[]`)로 — create 모드는 기존 한 줄 그대로,
  children(변경 내역 카드)을 버튼 줄 위로, edit 버튼 줄 [삭제][저장] 나란히(라벨도 "저장"으로 통일).
  `TransactionDetailBody.tsx`: 접힘 토글 제거(카드가 직접 그림), 읽기 전용 안내 "쓴 사람과 계좌 주인만
  수정할 수 있어요.", "볼 수 있는 사람"을 작성자 기준(자녀면 `ledgerShared`, 본인이면 지금 설정값)으로.
  `app/transaction/[id].tsx`가 `useTransaction(id)` 캐시를 직접 읽어 제목을 "거래 수정"/"거래"로.

### 23-2. 임의로 정한 것

- **알림 응답 2건 테스트 모두 메시지 문자열을 "그대로"로 간주** — U4 표의 LIMIT_NEAR/EXCEEDED 문장 "80%"는
  실제 계산된 퍼센트가 아니라 **그 알림이 80%선을 넘었을 때만 발행되는 고정 문구**다(기존 `LimitWarning`
  코드 자체가 NEAR/EXCEEDED 두 단계뿐이라 "80%"는 상수 취급). 테스트도 이 전제로 고정 문자열을 단언했다.
- **`payload(...)` 헬퍼 도입 범위** — null이 될 수 있는 `detail`이 있는 메서드(`sharedSpend`,
  `transactionModifiedByOwner`)에만 새 헬퍼를 쓰고, `detail`이 항상 값이 있거나(`limitWarning`) 항상 없는
  (`grantChanged`) 메서드는 그대로 `Map.of(...)`를 썼다 — 불필요한 곳까지 바꾸지 않았다.
- **`ownerEdit`의 `authorPersonId`/`authorRole`은 `familyQ` 로딩 중에도 안전한 값으로 채운다** —
  `authorPersonId`는 `writer?.personId` 대신 거래 응답 자체의 `t.createdBy`를(항상 있음, family 목록 로딩과
  무관), `authorRole`은 `writer?.role ?? 'PARENT'`로 기본값(자녀 전용 로직만 영향받고 중립적으로 안전).
  가족 멤버 목록이 늦게 와도 잠금(`locked=true`) 자체는 바로 적용되고, 이름·공개 설정만 로딩 후 갱신된다.
- **"볼 수 있는 사람" 카드는 `mode==='edit'`이면 항상(소유자 수정이 아니어도) 뜬다** — 목업 D2 캡션이
  "권한 투명성을 항상 한 줄로 표시"라고 적어, 작성자 본인 수정에서도 같은 카드를 쓰기로 했다(이 경우
  `ownerEdit`가 없으므로 `visibleTo`가 자동으로 `me` 기준 — 코드 경로는 그대로, 보여지는 자리만 카드로).
- **D2 편집 버튼 라벨을 "수정"에서 "저장"으로 통일** — 스펙 §0 표가 "[삭제][저장] 나란히"라고 라벨까지
  명시했고 목업도 "저장"이라 그대로 따랐다(기능은 바뀌지 않음, create 모드는 원래도 "저장"이라 영향 없음).
- **`NotificationList`/`TransactionHistoryList`가 `@/components/ui` 배럴을 거치지 않고 개별 파일을
  직접 import** — `AppHeader.tsx`가 이제 `NotificationBell`을 직접 import하는데, `ui/index.ts` 배럴이
  `AppHeader`를 내보내므로 `NotificationList.tsx`가 그 배럴에서 `EmptyState`를 가져오면
  `ui 배럴 → AppHeader → NotificationBell → NotificationPopover → NotificationList → ui 배럴`로 순환
  import가 생긴다. `EmptyState`·`MemberAvatar`를 각자 파일 경로로 바로 import해 이 고리를 끊었다(§3 허용
  파일 안에서 import 경로만 바꾼 것 — 새 파일 추가 아님).
- **`lib/historyFormat.ts`에 `timeText`(U6 규칙)·`actorPrefix`(U6/U12/U13 공용 "내가"/"이름가")도 함께
  둠** — 스펙 §2 표는 이 파일에 `formatFieldValue`·`accountNameOrMasked`만 명시했지만, U12·U13이 "시각(U6
  규칙)"을 그대로 재사용하라고 명시해 같은 파일에 모아 D2 카드·F3 화면·알림 목록이 함께 쓰게 했다(새 파일을
  추가하지 않고 이미 허용된 파일 하나로 합침).

### 23-3. 검증

- `./gradlew test`: 236건 중 3건 실패 — 전부 기존 `GoogleSyncConflictTest`(UX-7과 무관, 이미 알려진 예외).
- `./gradlew integrationTest`: 89건 중 18건 실패 — 전부 기존 `TransactionQueryMapperIntegrationTest`·
  `TagRepositoryIntegrationTest`·`MyBatisMapperIntegrationTest`(S5부터 같은, `webEnvironment=NONE` 기존
  결함). §1.3의 신규 5건(`NotificationIntegrationTest` 3건 + `TransactionHistoryIntegrationTest` 2건)은
  **전부 통과**.
- `npx tsc --noEmit`: 클린(에러 0).
- 자가 확인(§4 ①~⑤, grep/git diff로 직접 재확인):
  - ① create 모드 `TransactionEntry` — `locked`가 항상 `false`(ownerEdit 없음)라 새 잠금·카드 분기가
    전부 no-op, "볼 수 있는 사람"도 기존 한 줄 `Text` 그대로. edit 분기 밖 diff 없음(버튼 줄만 `mode` 분기).
  - ② `visibleTo`를 `author` 없이 부르는 기존 호출(`settings.tsx`)은 `base=me`가 되어 `label`/`reasons`가
    전과 동일(새 `people` 필드만 추가, 기존 호출부는 이를 읽지 않아 영향 없음).
  - ③ `AppTabBar.tsx`에 `NotificationBell` import·렌더 모두 제거 확인(grep 0건). 탭 4개(홈·캘린더·가계부·
    이벤트) 머리 줄에 벨이 하나씩 — 홈/이벤트는 `AppHeader`(기본 `showBell`)가, 가계부·캘린더 데스크톱
    전용 머리 줄은 직접 추가한 `<NotificationBell/>`이 그린다. 모바일·데스크톱 어느 조합에도 같은 화면에
    벨이 둘 뜨는 경로 없음(분기가 상호 배타적).
  - ④ `TransactionService.java` diff = `TransactionModifiedByOwnerEvent` 호출 2곳에 `previousAmount`
    인자 1개씩 추가(`git diff` 그대로, 그 외 변경 없음).
  - ⑤ `TransactionRestoreMapper.xml` diff = `searchHistory` select에 `beforeJson`·`afterJson` 2컬럼
    추가(주석 1줄 포함), WHERE·권한·제외 조건 변경 없음.
- 허용 파일(§3) 밖 변경 없음 — `git status` 기준 수정 30개·신규 1개(`lib/historyFormat.ts`, §2 표에 명시)가
  §3 목록과 정확히 일치. 금지 영역(`integration/**`·`LedgerAccessPolicy`·`LedgerLimitService`·
  `LedgerAccessFragments.xml`·`TransactionQueryMapper.xml`·`TransactionStatisticsMapper.xml`·
  `db/migration/**`·`build.gradle`·프론트 금지 컴포넌트·`package.json`) 전부 diff 0.
- 리뷰어 서브에이전트(§6.2 체크리스트 12항목): **10 PASS + 1 CONCERN + 1 FAIL**, 전부 즉시 고쳤다.
  - **FAIL(7번, 변경 내역 화면)** — `app/ledger-history.tsx`가 백엔드가 이번에 새로 내려주는 `before`/
    `after`를 전혀 쓰지 않아, UPDATE 행에 목업의 "금액 8,000 → 8,500" 줄이 안 보였다. D2 카드와 똑같은
    방식(최대 3줄, 넘으면 "외 N개", `lib/historyFormat`의 `formatFieldValue`+구성원 목록)으로 추가했다.
  - **CONCERN(12번, 다크 모드 하드코딩)** — `NotificationBell.tsx`가 배지 배경을 `theme.dangerInk`로
    바꾸면서 다크 모드에서 글자색을 `#0b0b0b`/`#fff`로 직접 분기해, 토큰 없는 새 하드코딩 쌍이 생겼다.
    `theme.dangerInk`는 다크에서 밝은 분홍이라 흰 글자 대비가 깨지는데, 이 문제를 토큰 없이 조건 분기로
    메운 것이 원인 — 배경을 `theme.danger`(라이트·다크 동일 값, 흰 글자와 항상 대비 충분)로 바꿔 분기
    자체를 없앴다(기존에도 흰 글자 고정이었으므로 새 하드코딩이 아니다).
  - 그 외 10항목(금지영역·이벤트인자·매퍼컬럼, 벨 배치·중복없음, 알림3필드·§1.1표·previousAmount, 알림
    화면 묶음·굵은이름·아바타·시각·링크, 팝오버 위치·폭·버튼, 목록 before/after 가림, D2 배너·locked·카드·
    버튼, create 모드·visibleTo 불변, useInfiniteQuery 무효화, 조사·historyFormat)는 전부 PASS.
  - 부가 지적(순환 import 위험 — `NotificationList.tsx`가 `@/components/ui` 배럴을 거치지 않고
    `EmptyState`/`MemberAvatar`를 개별 경로로 import해 `AppHeader→NotificationBell→...→NotificationList`
    고리를 끊었음을 확인)은 이미 설계 단계에서 반영돼 있어 고칠 것이 없었다.
- CONCERN·FAIL 수정 후 재검증: `./gradlew test` 236건 중 3건 실패(동일), `./gradlew integrationTest` 89건
  중 18건 실패(동일, 신규 5건 전부 통과), `npx tsc --noEmit` 클린. 리그레션 없음.

---

## 24. C-4 완료 (2026-12-15, 텔레그램 경로 제거)

> 근거: `architecture/24_execution_spec_c4_telegram_retire.md`. 기준 커밋 `4833e11`(2026-12-15 2차
> 재확인). 범위: 백엔드(`integration/telegram` → `integration/agent` 전면 교체, M1 Hermes 호출 취소,
> M3 limit 보정, O6 `RequestContextHolder` 리졸버, O8 `GoogleSyncConflictTest` stub 수정) + MCP(토큰
> 전용화) + 프론트(텔레그램 폴링 위젯·연결화면 제거, M2, T14 문구) + compose(sender 서비스 제거). C-4.0
> (호스트 `~/.hermes` 설정 변경·게이트웨이 재기동)은 저장소 밖 작업으로 사용자 승인 후 별도 진행.
> 마이그레이션·의존성·nginx 변경 없음. `telegram-sender/` 디렉터리는 지우지 않음(컨테이너만 내림).
> 의존성 추가·린트·Expo 개발 서버 실행 금지. **아직 커밋하지 않음**(사용자 지시 — 구현·보고만).

### 24-1. 무엇을 만들었나

- **C-4.0(호스트, 저장소 밖, 사용자 승인 후 진행)** — `ledger` Hermes 프로필이 자신만의 고정 텔레그램 id
  대신 **같은 사람의 `fos-p1` 프로필과 동일한 `FAMILYOS_AGENT_TOKEN`** 을 쓰도록 전환(`~/.hermes/profiles/
  ledger/.env`·`config.yaml` 수정, 백업 `config.yaml.bak-20261215`, 값 자체는 화면·보고·커밋 어디에도
  남기지 않고 동등성만 확인). `ledger`의 `skills.external_dirs`를 `fos-p1`/`fos-p2`와 같은 모양으로
  맞추고, 전용 스킬 사본(`profiles/ledger/skills/productivity/family-os/`)은 삭제 대신
  `skills-backup-20261215/`로 이동(사용자 결정 12-15 — 공유 사본 `~/.hermes/shared-skills/family-os/`
  하나로 통합). 세 프로필(`ledger`/`fos-p1`/`fos-p2`) `config.yaml`의 `tools.include`에 `ledger_lookup`·
  `ledger_search`를 추가(원래 `ledger`에만 빠져 있었음). 세 게이트웨이 `launchctl kickstart -k`로
  재기동해 전부 "9 tools" 등록 로그 확인.
- **백엔드 패키지 이동(`git mv`)** — `integration/telegram/**` → `integration/agent/**`(메인·테스트 모두).
  `TelegramSenderProperties`·`client/TelegramSenderClient`·`controller/MeTelegramController`·
  `dto/TelegramLinkRequest`·`dto/TelegramSendRequest`·`entity/TelegramPersonMap`·
  `repository/TelegramPersonMapRepository`·`service/TelegramSenderService`(+테스트)는 삭제. 나머지는
  `Telegram*` → `Agent*`로 이름도 바꿔 이동: `TelegramController`→`AgentApiController`,
  `TelegramScheduleController`→`AgentScheduleController`, `TelegramService`→`AgentApiService`,
  `TelegramScheduleService`→`AgentScheduleService`, `TelegramActorResolver`→`AgentActorResolver`,
  DTO 4종 `Telegram*`→`Agent*`. `HermesProperties`·`AgentTokenFilter`·`HermesServiceTokenFilter`는
  이름은 그대로 두고 패키지만 옮김(`PATH_PREFIX`를 `/api/v1/integrations/agent/`로).
- **§3.1 토큰 필수** — `AgentTokenFilter`가 헤더 없으면 통과시키던(텔레그램 경로 폴백용) 기존 동작을
  없애고, 없거나 무효면 즉시 401(체인 미호출).
- **§3.4 레거시 시그니처 유지** — `AgentApiService`는 다른 도메인(`TransactionStatisticsService.statistics`
  3인자, `TimelineService.timeline` 3인자+`TimelineItem` 9인자 생성자, `TransactionService.list` 11인자,
  `AccountService.list()`, `CategoryService.list(null)`)을 **원래 시그니처 그대로** 호출한다 — 그 파일들은
  §7 허용 목록 밖이라 손대지 않는다. `AgentApiService`·`AgentActorResolver` 자신의 `telegramUserId`
  파라미터만 뺐다.
- **O6 — `AgentActorResolver` 생성자에서 `HttpServletRequest` 제거** — 대신 `resolve()` 호출 시점에
  `RequestContextHolder.currentRequestAttributes()`로 조회(요청 밖이면 `IllegalStateException`, 속성
  없으면 `null` — 둘 다 401로 매핑). `webEnvironment=NONE`으로 띄우는 통합 테스트(`TransactionQueryMapper`·
  `MyBatisMapper`·`TagRepository`)가 빈 생성 단계에서 막히던 선행 결함이 이걸로 해소됨(실측: 89건 중
  18건 실패 → 91건 중 0건 실패).
- **M1 — Hermes 호출 즉시 취소** — `HermesChatClient.stream(...)`에 `Consumer<Runnable> cancelReceiver`
  8번째 인자 추가, 블로킹 전에 동기 호출해 진짜 취소 핸들(응답 스트림 강제 종료, 응답 수립 전 취소되는
  레이스는 `AtomicBoolean cancelled`로 처리)을 건넨다. `AssistantService.runChat`은 `AtomicReference
  <Runnable> cancelHandle`을 두고, `emitter.onCompletion`/`onTimeout`/`onError`·하트비트 실패·delta 전송
  실패 5곳 전부가 공유 `onGone`(최초 1회만 발동)을 호출해 Hermes 호출을 그 즉시 끊는다 — 이전에는
  델타가 하나도 안 와 블로킹 중이면 끊김 신호가 `hermesTimeout`까지 묵혀졌다.
- **M3 — limit 보정** — `AssistantService.messages`가 `Math.clamp(limit, 1, 100)`으로 0·음수·100초과를
  조용히 보정.
- **O8** — `GoogleSyncConflictTest`가 옛 메서드명 `findByGoogleEventIdAndFamilyId`를 stub하던 테스트
  결함(실제 코드는 `037f2fd`부터 `…IncludingDeleted`) 수정 — 테스트 파일 3곳 `sed` 치환만, google 운영
  코드 diff 0.
- **MCP(`mcp/src/server.ts`)** — `Identity` 유니온·`identityQuery`/`identityBody`/`agentTokenOf` 헬퍼와
  `X-Telegram-User-Id` 폴백 분기 전부 제거. `X-Agent-Token` 없으면 401. 도구 이름·스키마 9개(`ledger_add`·
  `ledger_lookup`·`ledger_search`·`ledger_stats`·`timeline_get`·`schedule_list`·`schedule_create`·
  `schedule_update`·`schedule_delete`) 불변.
- **프론트** — 삭제: `api/hermesChat.ts`·`api/telegram.ts`·`components/standby/TelegramSendWidget.tsx`.
  `store/standby.ts`에서 `lastSeenMessageId`·`waitingForReply`·`markSent`·`markSeen` 제거(`draftText`는
  유지). `useHermesChatWidget.ts`에서 `useLegacyHermesChat` 분기 제거, `available` 상태 추가.
  `HermesChatWidget.tsx`는 `!available`이면 "아직 비서가 연결되지 않았어요" 안내 한 줄만(겉모양은
  그대로). **M2** — 전송 실패 시 `send()`가 `throw`해 기존 `onSend`의 `catch`가 입력 글을 복원, 실패한
  빈 비서 말풍선은 지움. `app/integrations.tsx`에서 텔레그램 연결/해제 섹션 전체 제거(구글 캘린더는
  그대로). **T14** — `TransactionHistoryList.tsx`의 HERMES CREATE 문구 "텔레그램으로 입력"→"비서로
  입력"(서버 enum·`TransactionSource.TELEGRAM` 값은 안 바꿈).
- **compose** — `docker-compose.yml`에서 `family-os-telegram-sender` 서비스 블록 제거(`telegram-sender/`
  디렉터리 자체는 보존, 삭제는 이번 범위 아님).
- **문서** — `docs/10-deploy-hermes-integration.md`(§3 경로·헤더, §4 "폐기됨" 표시, §10, §11.1/11.3/11.5
  갱신), `deploy/README.md`(.env 중 sender 전용 키 안내 + 재배포 순서 §8 추가), `backend/CLAUDE.md`
  (패키지명 `integration/agent`).

### 24-2. 임의로 정한 것

- **`webEnvironment=MOCK` 8개 우회를 되돌리지 않음** — O6으로 `TelegramActorResolver`(이제
  `AgentActorResolver`) 생성 문제가 해소돼 `GrantAccessIntegrationTest`·`StatisticsBasisIntegrationTest`·
  `LedgerLimitIntegrationTest`·`CollectionEventsIntegrationTest`·`NotificationIntegrationTest`·
  `NotificationListenerFailureIntegrationTest`·`TransactionHistoryIntegrationTest`·
  `TransactionHistoryFailureIntegrationTest`의 `webEnvironment=MOCK` 오버라이드는 더 이상 필요 없지만,
  스펙이 "그대로 둬도 된다(동작에 무해)"고 명시적으로 선택지를 열어뒀다(§3.5, 선택) — 되돌리는 건
  순수 축소 작업이라 이번 범위를 넓히지 않기로 했다. 4개 파일(`GrantAccessIntegrationTest` 등)의
  주석이 옛 클래스명 `TelegramActorResolver`를 그대로 참조하는 것도 같은 이유로(§7 허용 목록이 이
  파일들에서 `webEnvironment=MOCK` 줄만 열어뒀음) 고치지 않았다 — 리뷰어도 이를 "C-4 결함이 아닌
  범위상 불가피한 과거 문서 노후화"로 확인했다(24-3).
- **§9-6 grep 패턴(`hermesChat`)의 자체 오탐 보고** — 스펙이 적은 grep 문자열 `hermesChat`은
  `HermesChatClient`/`hermesChatClient`(새 앱 채팅 SSE 클라이언트, 텔레그램과 무관, 11.2 C트랙에서
  이미 만든 클래스)와도 매치된다. 이걸 "텔레그램 잔재"로 오인해 지우거나 이름을 바꾸는 대신, 매치
  결과를 하나씩 읽어 분류하는 방식으로 처리했다(검증 결과에 기록).
- **`AgentScheduleDeleteRequest`를 빈 레코드로** — 유일한 필드이던 `telegramUserId`를 빼고 나니 본문에
  실을 값이 없다. MCP 토큰 모드는 이미 `{}`만 보내고 있었으므로(기존 운영 트래픽과 100% 호환), 새
  본문 타입도 빈 `{}` 그대로 받는 레코드로 설계했다 — 동작 변화 없음.
- **문서 4개는 "역사적 기록 유지 + 현재 상태만 고침" 방식** — `docs/10-deploy-hermes-integration.md`의
  §1~§10(원래 텔레그램 모드 B 설계)은 전부 지우지 않고, 더 이상 유효하지 않은 §4(구성원별 귀속)에는
  "폐기됨(C-4)" 머리말만 추가해 §11로 안내했다. §3 표의 경로·헤더처럼 지금도 사실을 서술하는 줄은
  직접 고쳤다(그대로 두면 SSOT가 틀린 정보가 됨). 이 문서가 이미 §11을 "C트랙"으로 덧붙여 온 선례를
  따른 판단이다.

### 24-3. 검증

- `./gradlew test`: 239건 전부 통과(O8 해소로 기존 `GoogleSyncConflictTest` 3건 실패가 사라짐 — S5부터
  이어지던 유일한 실패 집합이 이번에 없어짐).
- `./gradlew integrationTest`: 91건 전부 통과(O6 해소로 기존 18건 실패 — `TransactionQueryMapper`·
  `MyBatisMapper`·`TagRepository`, `webEnvironment=NONE` 선행 결함 — 가 전부 사라짐. S5부터 알려져 있던
  기존 실패 집합이 이번에 완전히 없어진 것을 확인).
- `npx tsc --noEmit`(frontend·mcp 둘 다): 클린.
- `grep -rn "telegramUserId\|integrations/telegram\|hermesChat\|TelegramActorResolver" backend/src
  mcp/src frontend/src`: 결과는 있으나 전부 분류 확인됨 — (a) 신규 `Agent*` 클래스의 "옛 …폴백 없음"
  설명 주석, (b) `HermesChatClient`/`hermesChatClient`(24-2 기록), (c) §7 밖이라 손대지 않은 8개
  `webEnvironment=MOCK` 파일 중 4개의 옛 클래스명 주석. 진짜 잔재(동작 코드)는 0건.
- 리뷰어 서브에이전트(architecture/24 §11.2 체크리스트 11항목): **11 PASS**, FAIL·CONCERN(동작 결함)
  없음. 정보성 CONCERN 1건(§7 밖 테스트 4개의 주석이 옛 클래스명을 참조 — 24-2에서 이미 의도한 대로
  남겨둔 것과 동일 건, 수정 불필요로 확인)만 기록됐다. 확인 항목: 금지 파일(마이그레이션·의존성·
  nginx·`telegram-sender/` 디렉터리) diff 0, 토큰 없으면 401(필터 순서 포함, 실제 필터체인 테스트로
  검증), 잔재 grep 분류, `hermesChat` 오탐 확인, M1 취소가 5개 지점 전부에서 실제 HTTP 스트림을
  끊는지, 사생활 테스트 2건, `AgentActorResolver` 생성자에 `HttpServletRequest` 없음, 레거시 3/11인자
  호출 유지(다른 도메인 diff 0), O8이 stub만(google 운영 코드 diff 0), MCP 토큰 전용·도구 9개 불변,
  compose diff가 sender 블록 하나뿐.
- 허용 파일(§7) 밖 변경 없음 — `git status` 기준 수정/이동/삭제 전부가 §7 목록과 정확히 일치(표준 제외
  3종 `backend/.gradle` lock·`backend/bin/`·`frontend/eslint.config.js` 제외).

---

## 25. S4-H 완료 (2026-12-16, 비서 가계부 답변을 앱과 맞추기)

> 근거: `architecture/38_execution_spec_s4h_assistant_ledger_alignment.md`. 기준 커밋 `60b4d6f`(C-4
> 배포 시점). 선행 조건(C-4 커밋 5개 push, `origin/main=60b4d6f` 확인)은 착수 전에 완료했다. 범위:
> 백엔드(`/query`에 basis·memberId, `ledger_lookup`에 members, 404 처리기) + MCP(`ledger_stats` 입력
> 2개 추가) + 저장소 밖 공유 스킬(사용자 승인 후 적용) + 문서(`docs/05`·`docs/10`). 앱 화면은 바뀌지
> 않는다 — 비서(텔레그램·앱 채팅)의 가계부 답만 바뀐다. 사용자 결정 2개(이번 달=1일~말일, 공유 스킬
> 개인 절→일반 규칙)는 확정으로 받았다.

### 25-1. 무엇을 만들었나

- **`AgentApiService.statistics`(H2)** — 5인자 시그니처(`from,to,scope,basis,memberId`)로 바뀌었다.
  `basis`가 비어 있으면 `PersonSettingService.resolveStatsBasis(행동주체)`로 채워 5인자
  `TransactionStatisticsService.statistics(...)`를 부른다(앱과 같은 기준). `"ALL"`이면 레거시와 같은
  결과가 되도록 `basis=null, memberId=null`로 부른다(문자열 `"ALL"` 자체는 5인자 메서드에 전달하지
  않는다 — 그 메서드의 `parseBasis`는 `ACCOUNT_OWNER`/`ACTOR`만 받고 그 외는 422이기 때문). 그 밖의
  값은 `basis`·`memberId`를 그대로 넘긴다 — `memberId` 검증(부모만·가족 구성원만)은 새로 만들지 않고
  기존 `TransactionStatisticsService.resolveSubject`가 그대로 한다. 3인자 레거시 메서드와 앱의 호출부
  (`TransactionController.statistics`)는 손대지 않았다(diff 0).
- **`AgentApiController./query`** — `basis`·`memberId` 쿼리 파라미터 추가, 그대로 서비스에 전달.
- **`AgentLedgerLookupResponse`(H3)** — `members: List<Member(personId, name, role)>` 추가. 출처는
  기존 `FamilyService.getCurrentFamily().members()`(새 쿼리 아님) — 이메일 등 다른 정보는 담지 않는다.
- **`GlobalExceptionHandler`(H4/O9)** — `NoResourceFoundException` → 404(`NOT_FOUND`, 로그 없음) 처리기
  추가. 이전에는 매핑되지 않은 경로가 generic `Exception` 처리기로 떨어져 500 + ERROR 로그였다(옛 탭이
  지운 경로를 폴링하며 로그가 쌓이던 원인, problems/34 §5).
- **MCP(`mcp/src/server.ts`)** — `ledger_stats`의 `inputSchema`에 `basis`(enum)·`memberId`(number) 선택
  입력 2개 추가, description 갱신. 다른 도구·`callApi`·토큰 로직은 손대지 않았다(도구 9개 불변).
- **저장소 밖 — 공유 스킬**(`~/.hermes/shared-skills/family-os/SKILL.md`, 백업 `SKILL.md.bak-20261216`,
  사용자 승인 후 적용):
  1. 가계부 `scope` 예시에서 서버가 거부하는 `"PERSONAL"`/`"SHARED"`/`"FAMILY"`를 지우고 "보통 생략(=ALL),
     공개 범위로 거를 때만 PRIVATE/PARENTS, 그 밖은 400" 안내로 교체(일정 쪽 scope 설명은 그대로 둠).
  2. "이번 달"을 25일~다음 달 24일 규칙에서 **1일~말일(KST)** 규칙으로 교체(사용자 결정 1) — 25일 같은
     기간은 사용자가 명시할 때만.
  3. `ledger_stats` 계약에 `basis`/`memberId` 선택 기준과 응답 필드(`totalExpense`·`ownSpending`·
     `spentByOthers`·`familyAccountSpending`·`byActor`) 읽는 법 추가.
  4. `ledger_add` 계약·Workflow 8단계에 한도 경고(`warnings`) 안내 추가 — 경고가 있어도 저장은 이미
     끝난 것이므로 다시 저장하지 않는다는 점을 명시.
  5. "User Context: Sari (사리)" 절을 "User Context (공통)"으로 바꾸고, 고정 예시(`신한=3`,
     `accountId=3`)를 모두 일반 표현으로 교체(사용자 결정 2) — 기본 계좌는 "각자 비서의 메모리"를 쓰고
     없으면 묻는다고 교체.
  6. Related Tools에 `ledger_stats`의 새 입력과 `ledger_lookup`의 `members`를 반영.
- **H6(개인 기본값 이전) — 변경 없음(아래 25-2)**: `ledger`·`fos-p1` 프로필의 `memories/USER.md`를
  grep으로 확인한 결과 이미 동등한 내용이 있어 추가하지 않았다. `fos-p2`는 애초에 대상이 아니다.
- **문서** — `docs/05-api-spec.md` §8-2(옛 `/integrations/telegram/ledger-lookup` 표기를 C-4 반영해
  `/integrations/agent/**`로 정정하면서, `/query`의 basis·memberId, `ledger-lookup`의 members, 404
  처리까지 함께 기술), `docs/10-deploy-hermes-integration.md`(§3 `ledger_stats` 행에 새 입력 주석).

### 25-2. 임의로 정한 것

- **H6(USER.md 한 줄 추가)를 실행하지 않음** — `ledger`·`fos-p1` 두 프로필의 `memories/USER.md`를
  `grep -c "accountId=3\|신한"`로 확인(내용은 화면에 출력하지 않음)한 결과 둘 다 이미 일치하는 내용이
  있었다(카운트 1씩). H6 원문이 "이미 같은 내용이 있으면 추가하지 않는다"고 명시적으로 허용한
  경우라서, 중복을 만들지 않고 건너뛰었다. `fos-p2`는 둘 다 몰라도 되는 사람이라 원래부터 대상이
  아니었고 실제로도 손대지 않았다.
- **스킬 diff에서 "신한카드에서 3000원"(Account Discovery 절 예시 문장)과 "신한카드에서 3000원 커피를
  먹었어"(Workflow 절 자연어 예시)는 그대로 둠** — 이 두 문장은 "신한"이라는 은행 이름을 쓰지만
  특정 accountId와 짝지어진 개인 기본값이 아니라, 누구나 쓸 법한 자연어 입력 예시다(스펙 §3-5 "Fast
  Ledger Entry 예시의 '식비 ₩15,000'처럼 개인 정보가 아닌 표현은 그대로 둔다"와 같은 종류). 자가 확인
  ⑤의 grep 패턴(`accountId=3`, `신한 →`의 정확한 문자열)에도 이 두 문장은 걸리지 않는다 — 개인 식별
  정보(계좌 id 숫자와 짝지어진 고정 예시)만 제거하고, 은행 이름이 들어간 보통의 예문까지 지우는 건
  스펙이 요구한 범위를 넘는 과잉 수정이라고 판단했다.
- **`/query`의 "ALL" 처리를 서비스 계층에서 문자열째 막음** — `TransactionStatisticsService.parseBasis`가
  `ACCOUNT_OWNER`/`ACTOR` 외의 모든 값을 422로 거부하므로, `basis="ALL"`을 그 메서드에 그대로 넘기면
  오히려 실패한다. H2 원문이 "`'ALL'`이면 basis와 memberId를 null로 5인자를 부른다"고 정확히 이 처리를
  지시하고 있어 그대로 구현했다 — `AgentApiService`가 "ALL"을 해석하는 유일한 지점이고
  `TransactionStatisticsService` 쪽에는 "ALL"이라는 개념 자체가 없다.
- **`GlobalExceptionHandlerTest`를 WebMvc 통합 테스트가 아니라 순수 단위 테스트로 작성** — 스펙이
  "기존 테스트 방식(WebMvc 또는 단위)"이라고 선택지를 열어뒀고, `NoResourceFoundException` 처리기는
  의존성이 없는 순수 변환 로직이라 `new GlobalExceptionHandler()`를 직접 만들어 메서드를 호출하는
  단위 테스트로 충분하다고 판단했다 — 더 무거운 `MockMvc`/`@WebMvcTest` 설정 없이 같은 것을 검증한다.

### 25-3. 검증

- `./gradlew test`: 243건 전부 통과(S4-H 신규 11건 — `AgentApiServiceTest` basis 분기 3건 +
  `members` 1건 + 기존 7건, `GlobalExceptionHandlerTest` 1건 포함. 리뷰어가 `--rerun`으로 독립
  재확인).
- `./gradlew integrationTest`: 91건 전부 통과(S4-H로 추가된 통합 테스트는 없다 — 전부 단위 테스트로
  커버했다).
- `npx tsc --noEmit`(mcp): 클린.
- 자가 확인(§5 ①~⑤):
  - ① `/query`에 basis를 안 보내면 `resolveStatsBasis`를 부른다 — `AgentApiServiceTest.
    basis_없으면_resolveStatsBasis_값으로_5인자_호출한다()`로 확인.
  - ② `"ALL"`이 레거시와 같은 결과다 — `basis가_ALL이면_레거시와_같은_null_null로_5인자_호출한다()`로
    확인(5인자를 `(null,null)`로 호출, `resolveStatsBasis`는 안 부름).
  - ③ 3인자 레거시 메서드가 남아 있고 앱 호출이 안 바뀌었다 — `TransactionStatisticsService.java`·
    `TransactionController.java` diff 0(리뷰어가 `git diff --stat`으로 재확인).
  - ④ MCP diff가 `ledger_stats` 블록뿐이다 — `git diff -- mcp/src/server.ts`가 단일 hunk(해당 도구의
    description·inputSchema만).
  - ⑤ 스킬 diff에 개인 값이 안 남았다 — `grep -n "Sari\|사리\|accountId=3\|신한 →" SKILL.md.new`가
    0건(적용 전 새 파일 기준으로 확인 후 적용).
- 리뷰어 서브에이전트(architecture/38 §7.2 체크리스트 8항목): **8 PASS**, FAIL·CONCERN 없음. `basis`
  분기·"ALL" 처리·레거시 메서드 보존·`members` 필드 모양(personId·name·role만)·404 로그 없음·MCP
  diff 범위·테스트 커버리지·문서 정확성(코드와 대조 확인) 전부 확인. 독립적으로 `./gradlew test
  --rerun`·`./gradlew integrationTest --rerun`을 다시 돌려 243건/91건 모두 0 실패를 재확인했다(캐시된
  결과를 믿지 않고 새로 실행).
- 허용 파일(§4) 밖 변경 없음 — `git status` 기준 수정 9개 파일이 §4 목록과 정확히 일치(표준 제외
  3종 제외). `frontend/**`·`ledger/**`·`person/**`·`schedule/**` 운영 코드·`db/migration/**`·
  compose·nginx·`package.json`·`build.gradle` 전부 diff 0.

---

## 26. S8 완료 (2026-12-16, 코멘트 백엔드)

> 근거: `architecture/39_execution_spec_ledger_stage8_comments.md`(§1 결정 K1~K17이 설계 원문
> `개선 검토/11-가계부-권한-계좌공유-재설계.md` 13장과 다르면 스펙이 우선). 기준 커밋 `695657f`(S4-H
> 배포 시점). 범위: 백엔드만 — 이벤트·거래·일정·기록에 코멘트(@멘션·알림·수정·삭제)를 추가하고
> 기존 응답에 `commentCount`만 붙인다. 쓰고 읽는 화면은 다음 단계 UX-9에서 만든다(이번 배포로 바뀌는
> 화면은 없다). 마이그레이션: V14. 의존성 추가·린트·Expo 개발 서버 실행 금지. **아직 커밋하지
> 않음**(사용자 지시 — 구현·보고만).

### 26-1. 무엇을 만들었나

- **`comment/**`(신규 패키지)** — `entity/Comment`(`FamilyScopedEntity` 상속, `@SoftDelete`,
  visibility 컬럼 없음 — K1), `entity/CommentMention`(`notification`과 같은 축, BaseEntity
  미상속·`@SQLRestriction`), `entity/CommentTargetType`(EVENT/TRANSACTION/SCHEDULE/DIARY),
  `access/CommentAccessPolicy`(K1 — 대상 종류별 기존 정책에 위임하는 **단 하나의** 판정 메서드
  `canSee(targetType, targetId, familyId, personId)`: TRANSACTION은 `TransactionQueryMapper.
  findVisibleRow`+`!masked()`, SCHEDULE·DIARY는 새 `VisibilityGuard.canView`(아래 K2),
  EVENT는 같은 가족 존재 확인뿐), `access/CommentRejectReason`(`COMMENT_RATE_LIMITED`,
  `MENTION_NOT_ALLOWED`), `repository/CommentRepository`·`CommentMentionRepository`(GROUP BY
  개수 쿼리·레이트리밋 카운트·대화참여자 조회 포함), `service/CommentService`(K3~K8: 쓰기·목록·
  수정·삭제·멘션가능목록, 본문 1~1000자 검증, 60초/10건 레이트리밋, 멘션 재동기화),
  `controller/CommentController`(`/api/v1/comments` 5개), `dto/*`(요청·응답·카운트행·멘션가능
  멤버), `event/CommentCreatedEvent`·`CommentMentionAddedEvent`.
- **`VisibilityGuard`(K2)** — 기존 private `canView(Visible, AuthUser)`를 새 public
  `canView(Visible, Long personId, boolean isParent)`로 위임하는 순수 리팩터. 기존 3개 메서드
  (`assertCanView`·`assertCanEdit`·`assertCanEditAllowingParentOnShared`)는 동작 불변.
- **`notification/**`** — `NotificationType`에 `COMMENT_ADDED`·`COMMENT_MENTION` 추가.
  `NotificationService.commentAdded`(수신자 = 대상 작성자 + 거래면 개인(PERSON) 계좌 소유자(공용
  계좌는 제외, K9) + 이전 참여자, 작성자 본인·이번 멘션 대상 제외, 받는 시점에 `canSee`+
  `notifyComments` 재확인)·`commentMention`(멘션된 사람에게 설정과 무관하게 항상, `canSee`만
  재확인). `NotificationListener`에 전용 리스너 2개(`AFTER_COMMIT`+`REQUIRES_NEW`+try/catch,
  생성 이�트는 ADDED·MENTION 각각 독립된 catch). `NotificationResponse`에 `targetType`·
  `targetId`(payload에서, 없으면 null) 추가.
- **`person/**`** — `PersonSetting.notifyComments`(기본 true), `UpdateNotificationSettingRequest.
  notifyComments`(nullable — null이면 기존 값 유지, K15), `PersonSettingResponse.notifyComments`,
  `PersonSettingService.updateNotificationSettings` 3번째 인자 추가.
- **`commentCount`(K13·K14)** — `TransactionResponse`(목록·단건, 마스킹 행은 null, 생성은 0,
  수정·복원은 단건과 같이 재조회), `TimelineResponse.TimelineItem`(11번째 필드, 10인자·9인자
  보조 생성자 모두 유지 — 에이전트 `stripPhotos`(9인자) 무수정, 대상 종류별 최대 3번 GROUP BY),
  `CollectionResponse`(이벤트 자체의 코멘트 수, 목록·단건은 실값·생성/수정은 0 — 기존 photoCount·
  visibleExpense와 같은 관례), `ScheduleResponse`·`DiaryResponse`(단건 조회만 실값, 나머지는 null).
  모든 집계는 `CommentRepository.countByTargets`의 단일 GROUP BY(대상 id 묶음)로, N+1 없음.
- **`V14__comment.sql`** — `comment`(BaseEntity 6컬럼, V7·V11과 같은 타입·순서 관례), `comment_mention`
  (BaseEntity 미상속, `alive_uk` STORED 생성컬럼 + 유니크), `person_setting.notify_comments` 추가.
- **테스트**(`@Tag("integration")`, MOCK 우회 불필요 — C-4·O6로 NONE 컨텍스트가 뜬다) —
  `CommentIntegrationTest`(22건: 권한 4유형+형제+R3토글+마스킹+타가족, 삭제·복원, 수정·삭제 권한,
  본문검증, 레이트리밋, 멘션 3건, 알림 4건, commentCount 2건, 설정 1건), `CommentListenerFailureIntegrationTest`
  (`@MockitoBean NotificationService`로 예외 강제 — S5 `NotificationListenerFailureIntegrationTest`와
  같은 이유로 별도 클래스), `CommentCountQueryIntegrationTest`(`@MockitoSpyBean CommentRepository`로
  거래 20건 목록에서 `countByTargets` 호출이 정확히 1번임을 verify).
- **문서** — `docs/02-db-design.md`(§3-9 Comment·CommentMention 테이블, person_setting/notification
  컬럼·타입 갱신, §4 인덱스), `docs/05-api-spec.md`(§6-2 코멘트 API 5개 신설, 세부 사유 코드,
  `commentCount`를 거래/일정/기록/이벤트/타임라인 응답에, 알림 2종·`targetType`/`targetId`, 설정
  `notifyComments`).

### 26-2. 임의로 정한 것

- **`CommentAccessPolicy.canSee`에 `familyId`를 명시 인자로 둠(스펙 원문은 3개 인자로 적음)** —
  스펙 §1 K1 문장은 `canSee(targetType, targetId, personId)` 3개로 적었지만, 코드 전역에서
  family 격리는 항상 명시 전달이 원칙이고(루트 CLAUDE.md 1-2), 알림 리스너처럼 `FamilyContext`
  밖(AFTER_COMMIT)에서 다른 사람 기준으로 판정해야 하는 호출부가 실제로 있다(K-F2가 이미
  `policy.viewerFor(familyId, personId)`로 같은 패턴을 쓴다). "정책 하나로 모은다"는 K1의 진짜
  의도(권한 로직을 중복시키지 않음)는 familyId를 인자로 추가해도 전혀 어긋나지 않는다고 판단했다.
- **`webEnvironment` MOCK 우회를 쓰지 않음** — 스펙이 명시한 대로, S8 테스트는
  `AgentActorResolver`에 기대지 않는 순수 도메인 테스트라 O6(C-4) 이후 기본 NONE 컨텍스트로도
  문제없이 뜬다. S5/S6 때부터 있던 8개 파일의 기존 MOCK 오버라이드는 이번에도 건드리지 않았다
  (C-4 §25-2, S4-H 25-2에서 이미 "되돌리지 않는다"고 판단한 것과 같은 선상).
- **"리스너가 예외를 던져도 코멘트는 저장된다"(§4-7) 검증 방식** — 진짜 런타임 예외를 자연스럽게
  유발할 방법이 마땅치 않아, S5 `NotificationListenerFailureIntegrationTest` 선례를 그대로 따라
  `@MockitoBean NotificationService`로 바꿔치기한 뒤 `doThrow`로 강제했다. 다른 코멘트 테스트와
  같은 컨텍스트를 쓰면 그 테스트들의 알림도 전부 mock되어 버리므로 별도 클래스로 분리했다(같은
  이유로 "쿼리 수 1번" 검증(`@MockitoSpyBean`)도 별도 클래스로 분리).
- **쿼리 수 검증(§4-8 "Hibernate statistics나 mapper 호출 횟수 verify 중 리드가 고른다")은
  `@MockitoSpyBean`으로 호출 횟수를 verify하는 쪽을 골랐다** — Hibernate 통계를 켜려면 테스트
  설정을 추가로 바꿔야 해서(의존성 추가에 준하는 범위 확장), 이미 쓰고 있는 Mockito 스파이로
  대체했다 — 거래 20건 중 5건에만 코멘트를 남겨 "집계에 없는 id는 0"도 같은 테스트에서 함께 확인했다.
- **`TransactionService`의 commentCount를 update·restore에서도 실값으로 재조회**(create만 0) —
  K13은 "목록·단건"이라고만 적었지만, 거래는 수정·복원 후에도 과거에 달린 코멘트가 그대로 남아
  있어(코멘트는 거래를 따라 지워지지 않는다) update/restore 응답에까지 0을 돌려주면 "방금 수정한
  거래인데 코멘트가 사라진 것처럼" 보이는 오탐이 생긴다고 판단했다. 추가 쿼리 비용은 단건 1회뿐이라
  저렴하다. (반대로 `ScheduleResponse`·`DiaryResponse`·`CollectionResponse`의 create/update는
  스펙·기존 관례(photoCount·visibleExpense도 update에서 0) 그대로 null/0을 유지했다 — 거래만
  다르게 판단한 이유를 여기 남긴다.)

### 26-3. 검증

- `./gradlew test`: 243건 전부 통과(S8로 새로 추가된 단위 테스트는 없다 — 전부 통합 테스트로
  커버했다. 기존 단위 테스트 6개 파일은 새 생성자 인자만 추가되어 영향 없음).
- `./gradlew integrationTest`: 115건 전부 통과(S4-H까지의 91건 + S8 신규 24건 — `CommentIntegrationTest`
  22건 + `CommentListenerFailureIntegrationTest` 1건 + `CommentCountQueryIntegrationTest` 1건).
  리뷰어가 `--rerun`으로 독립 재확인(243/115, 0 실패).
- 자가 확인(§6-2 ①~⑤):
  - ① `TransactionService`·`ScheduleService`·`DiaryService`·`CollectionService`·`TimelineService`
    diff(각 24~44줄)는 생성자 주입 + `commentCount` 붙이기 + 그에 필요한 헬퍼 메서드뿐임을
    diff를 직접 읽어 확인(리뷰어도 항목 6에서 같은 결론).
  - ② `VisibilityGuard`의 기존 3개 메서드는 한 글자도 안 바뀌었고, 그 메서드들이 의존하던 private
    `canView(Visible, AuthUser)`만 새 public 오버로드로 위임하도록 리팩터 — 전체 테스트 스위트가
    그대로 통과해 동작 불변을 실측으로도 확인.
  - ③ 금지 파일(`LedgerAccessPolicy`·`LedgerAccessFragments.xml`·`TransactionQueryMapper.xml`·
    타임라인 매퍼 XML·V1~V13·`build.gradle`·compose·nginx·`frontend/**`·`mcp/**`·`integration/**`)
    `git diff --stat` 전부 0.
  - ④ `grep -rn "log\.\|Logger\|System.out\|printStackTrace" comment/` 0건. `NotificationListener`의
    코멘트 관련 catch 3곳도 familyId·commentId만 로그, 본문·메시지는 안 남김.
  - ⑤ GROUP BY 개수 쿼리는 목록·단건 호출마다 1번(타임라인만 대상 종류별 최대 3번) —
    `CommentCountQueryIntegrationTest`가 거래 20건 목록에서 `countByTargets` 호출 1번임을
    `@MockitoSpyBean` verify로 직접 확인.
- 리뷰어 서브에이전트(architecture/39 §7.2 체크리스트 9항목): **9 PASS**, FAIL·CONCERN 없음.
  `CommentAccessPolicy`가 유일한 판정 경로인지(코멘트·알림 코드 전체에서 중복 권한 로직 없음),
  404/400/422 규칙, 멘션 검증·재동기화(soft-delete+재생성, 되살리기 아님), 알림 수신자·중복·설정,
  commentCount 5곳 전부(마스킹 null·9인자 유지·단건전용 2곳·목록포함 1곳), VisibilityGuard 불변+
  실측 재검증, 본문 로그 없음, V14 DDL 관례 일치(V7·V11과 동일) 전부 확인. 독립적으로
  `./gradlew test --rerun`·`./gradlew integrationTest --rerun`을 다시 돌려 243건/115건 모두 0
  실패를 재확인했다.
- 허용 파일(§5) 밖 변경 없음 — `git status` 기준 수정 26개·신규 3개(패키지 1개+마이그레이션 1개+
  테스트 패키지 1개)가 §5 목록과 정확히 일치(표준 제외 3종 제외).

---

## 27. HF-1 완료 (2026-12-17, 비서 시각 핫픽스)

> 근거: `architecture/40_execution_spec_hf1_assistant_time.md`. 기준 커밋 `06dc6a8`(S8 배포 시점,
> `origin/main` 동일). 계기: 사용자 보고 — 앱 채팅 비서로 등록한 거래·일정 시각이 09:00/19:00으로
> 들어간다. 원인은 모델이 시간대 계산을 직접 하는 구조(날짜만 받고 "지금 몇 시"는 스스로 추정,
> KST→UTC 변환도 스스로 계산) — 이 계산을 모델에서 빼서 MCP가 한다. UX-9보다 먼저 하는 핫픽스.
> 범위: MCP만(백엔드·DB·앱 화면 무수정). 의존성 추가·린트·Expo 개발 서버 실행 금지. **아직 커밋하지
> 않음**(사용자 지시 — 구현·보고만).

### 27-1. 무엇을 만들었나

- **`mcp/src/time.ts`(신규, 순수 함수, 새 패키지 없음 — 고정 오프셋 산술)** —
  `normalizeInstant(v)`(H1: 오프셋 없는 `YYYY-MM-DDTHH:mm[:ss]`는 한국 시각으로 해석해 UTC로, `Z`·
  `±HH:MM`이 붙은 값은 그대로, 그 밖은 `TimeFormatError`), `normalizeOccurredAt(v, now)`(H2: 생략→지금,
  `YYYY-MM-DD`→그 날짜+지금의 한국 시:분, 그 외는 `normalizeInstant`로 위임), `toKstDeep(json)`(H3:
  재귀로 돌며 `...Z` 형식 문자열만 같은 순간의 `+09:00` 표기로, 그 외(날짜·숫자·id 등)는 그대로),
  `nowKst(now)`(H4: `{now, date, weekday, tomorrow, yesterday}`). 시간대 계산은 전부 "UTC millis에
  오프셋(분)을 더한 뒤 그 결과를 UTC getter로 읽는다"는 한 가지 트릭(고정 오프셋 산술, Intl/타임존 DB
  의존 없음) — 오프셋은 환경 변수 `FAMILYOS_TIMEZONE_OFFSET`(기본 `+09:00`)로 두되 compose는 바꾸지
  않았다(기본값으로 충분).
- **`mcp/src/server.ts`** — `ledger_add.occurredAt`을 선택 입력으로(H2), 6개 시각 필드(`ledger_add.
  occurredAt`, `ledger_search`·`ledger_stats`·`schedule_list`의 `from`/`to`, `schedule_create`·
  `schedule_update`의 `startedAt`/`endedAt`)의 zod `describe`를 "한국 시각 YYYY-MM-DDTHH:mm(오프셋
  없이)"로, 각 핸들러가 `callApi` 직전에 정규화(H1·H2). `ok()`에 `toKstDeep` 적용(JSON 파싱 실패 시
  원문 그대로, H3). 새 도구 `now_kst`(입력 없음) 등록(H4) — 9개→10개, **기존 9개 도구의 이름·인자
  이름·그 밖의 스키마는 전부 그대로**.
- **`mcp/scripts/time-check.ts`(신규, 테스트 프레임워크 없이 직접 단언)** — 26개 단언: 오프셋 없는
  KST→UTC(자정 경계 포함), 기존 `Z`·다른 오프셋 입력 호환, `occurredAt` 생략/날짜만(자정 막 지난
  경계 포함), 잘못된 형식 오류 4종, `toKstDeep` 중첩 배열·객체·날짜·숫자·id, `nowKst`의 요일(독립
  계산과 교차검증)·월말·연말 경계.
- **저장소 밖(사용자 승인 후, 백업 `*.bak-20261217`)**:
  - 공유 스킬(`~/.hermes/shared-skills/family-os/SKILL.md`, H5) — "Timezone Conversion(KST↔UTC)" 절을
    "시각은 한국 시각 그대로 보낸다(오프셋·Z 없이), 변환은 MCP가 한다"로 다시 씀. 가계부 등록 워크플로에
    "occurredAt 설정" 단계 추가(생략/날짜만/시각 세 경우). "날짜 계산 전에는 `now_kst`를 먼저 부른다"를
    여러 지점(Time Format 절, Shared Pitfalls, cron 워크플로)에 추가. 모든 예시의 `…Z`·"Subtract 9"
    직접계산을 한국 시각 표기로 교체(Ledger/Schedule Quick Start, Common Patterns, Monthly Calendar,
    Pitfalls, cron Python 예제). cron Python 예제는 수동 `timezone(timedelta(hours=9))` 계산을
    `now_kst` 호출로 교체.
  - 세 프로필(`ledger`·`fos-p1`·`fos-p2`) `config.yaml`의 `tools.include`에 `now_kst` 한 줄씩 추가
    (9→10개, H6).
- **문서** — `docs/10-deploy-hermes-integration.md`(도구 표에 `now_kst` 행 추가, "시각 규칙" 절 신설 —
  H1~H4 요약).

### 27-2. 임의로 정한 것

- **스킬의 RRULE `UNTIL` 예시와 Pitfalls의 "옛 실수" 문장에 남은 `...Z`는 고치지 않음** — 자가 확인
  ④(UTC 직접 계산 예시 0건)의 문자 그대로("Subtract 9", "T00:00:00Z")는 만족하지만, 느슨한 `00Z`
  문자열 검색으로는 2곳이 걸린다. (a) `recurrenceRule`의 `UNTIL=...Z`는 RFC 5545 관례상 원래 UTC다 —
  Family OS 시각 필드가 아니라고 그 줄에 명시했다. (b) Pitfalls의 "subtracting 9 hours and appending
  `Z`... 하지 마라"는 옛 버그를 설명하는 반례 문장이지, 하라는 지시가 아니다. 리뷰어도 같은 결론.
- **`toKstDeep`의 초 미만 정밀도는 버림** — 입력이 `...ss.SSSZ`(밀리초 포함)여도 출력은 항상
  `...ss+09:00`(초까지만)로 정규화한다. H3 예시(`06:00:00Z`→`15:00:00+09:00`)도 초 단위이고, 스펙의
  목적("모델이 시:분을 그대로 읽으면 된다")에 밀리초는 불필요하다고 판단했다.
- **`normalizeInstant`가 `Z`가 아닌 다른 오프셋(예: `-05:00`)도 그대로 통과시킨다** — H1 원문이 "`Z`나
  `±HH:MM`이 붙은 값 → 그대로 둔다"고 명시해 `+09:00` 하나만이 아니라 모든 유효 오프셋을 호환
  대상으로 읽었다. 그 결과 자가 확인 ②("callApi로 가는 시각이 모두 Z로 끝나는가")는 엄밀히는 100%가
  아니다 — 스킬이 오프셋을 보내라고 안내하는 곳이 전혀 없어 실제로는 발생하지 않는 경로이고, 리뷰어도
  "결함이 아니라 스펙을 정확히 읽은 결과"로 확인했다.
- **cron Python 예제의 요일 매핑을 `now_kst`의 한 글자 요일("수")을 완전한 한국어 명칭("수요일")으로
  바꾸는 딕셔너리로 교체** — 스펙이 요구한 범위는 아니지만, `now_kst` 응답 형식(H4의 한 글자 요일)과
  cron 예제가 쓰던 기존 변수명(`day_name_kr`, 완전한 명칭)을 그대로 유지하려면 필요한 자연스러운
  연결이라 범위 확장으로 보지 않았다.

### 27-3. 검증

- `npx tsc --noEmit`(mcp): 클린.
- `npx tsx scripts/time-check.ts`: **26건 전부 통과**.
- 자가 확인(§4-2 ①~④):
  - ① 도구 이름 = 기존 9개(`ledger_lookup`·`ledger_add`·`ledger_search`·`ledger_stats`·`timeline_get`·
    `schedule_list`·`schedule_create`·`schedule_update`·`schedule_delete`) + `now_kst` = 10개.
    `ledger_lookup`·`timeline_get`·`schedule_delete`는 diff 0.
  - ② `callApi`로 가는 시각 값은 bare-KST 입력·기존 `Z` 입력에서는 전부 `Z`로 끝난다. 정확히는: H1이
    "`Z`나 `±HH:MM`이 붙은 값은 그대로 둔다"고 명시해, 모델이 `Z`가 아닌 다른 오프셋을 직접 보내면
    그 오프셋 그대로 전달된다(위 27-2 기록) — 스킬이 그런 입력을 유도하지 않아 실제 경로는 아니다.
  - ③ `toKstDeep`은 `yyyy-MM-dd`·숫자·id·boolean·null을 건드리지 않는다 — time-check.ts ⑧로 확인.
  - ④ 스킬에 "Subtract 9"·"T00:00:00Z" 문자열은 0건(`grep` 직접 확인). 느슨한 검색으로 걸리는 2곳은
    27-2에 기록한 대로 문제 없음.
- 리뷰어 서브에이전트(architecture/40 §4-3 체크리스트 9항목): **9 PASS**, FAIL·CONCERN 없음. 금지
  파일 diff 0, 도구 인벤토리·인자 이름 불변, 시각 정규화 경로, `toKstDeep` 비시각 데이터 보존(직접
  재실행 확인), 스킬 UTC 직접계산 0건(판단 포함), 자정·연말·월말 경계 독립 재계산으로 교차검증,
  기존 `Z` 입력 호환, 토큰 관련 코드가 `time.ts`에 전혀 없음·`/mcp` 핸들러의 토큰 검증·로그 미남김
  동작 불변을 전부 확인. `npx tsc --noEmit`·`npx tsx scripts/time-check.ts`를 독립적으로 재실행해
  같은 결과(클린, 26/26)를 재확인했고, 자정 넘김·기존 Z 호환·연말 롤오버를 번들 스크립트 밖에서
  직접 재계산해 교차검증했다.
- 허용 파일(§3) 밖 변경 없음 — `git status` 기준 수정 2개(`mcp/src/server.ts`, `docs/10-...md`)·
  신규 2개(`mcp/src/time.ts`, `mcp/scripts/time-check.ts`)가 §3 목록과 정확히 일치(표준 제외 3종
  제외). `backend/**`·`frontend/**`·`mcp/package.json`(·lock)·compose·DB 마이그레이션 전부 diff 0.

### 27-4. HF-1b 추가 수정(2026-12-17, HF-1 배포 후 재발)

> 근거: `architecture/40_execution_spec_hf1_assistant_time.md` §8. 기준 커밋 `74eadf5`(HF-1 배포
> 시점). 증상: HF-1 배포 후에도 앱 채팅 등록이 09:00으로 들어갔다 — fos-p1 `agent.log` 확인 결과
> `now_kst`를 부르지 않고 바로 `ledger_add`를 호출했고(세션 `history=211`, 며칠째 이어 쓰는 오래된
> 세션), 소거법으로 남는 유일한 입력은 옛 습관대로의 `…T00:00:00Z`뿐이었다. HF-1의 H1("Z·오프셋
> 입력은 기존 호환을 위해 그대로 통과")이 이 틀린 값을 막지 못했다. 범위: `mcp/src/time.ts`·
> `mcp/scripts/time-check.ts`만(스킬·config.yaml·백엔드·프론트 무수정). **아직 커밋하지 않음**
> (사용자 지시 — 구현·보고만).

**무엇을 만들었나:**
- **H1'** — `normalizeInstant`가 `Z`나 `±HH:MM` 오프셋이 붙은 입력을 더는 통과시키지 않고
  `TimeFormatError`로 거절한다. 오류 문구는 스펙 원문 그대로: "시각에 Z나 +09:00을 붙이지 마세요.
  한국 시각 그대로 YYYY-MM-DDTHH:mm로 보내고, 시각을 모르면 occurredAt을 빼세요. 지금 시각은
  now_kst로 확인하세요." MCP를 부르는 쪽이 Hermes 모델뿐이라 호환해야 할 다른 호출자가 없다는 점이
  근거(H1 당시엔 "혹시 모를 기존 호출자 호환"을 남겨뒀던 것을 이번에 뺐다).
- **H9** — 대상 필드는 H1과 동일(`ledger_add.occurredAt`, `ledger_search`·`ledger_stats`·
  `schedule_list`의 `from`/`to`, `schedule_create`·`schedule_update`의 `startedAt`/`endedAt`).
  `normalizeOccurredAt`도 같은 규칙(Z/오프셋 입력이면 `normalizeInstant`로 위임해 같은 오류).
- **problems/37 N1** — 달력에 없는 값(`2026-13-40T10:00`, `2026-02-30T10:00` 등)이 `Date.parse`의
  네이티브 `RangeError`로 새는 대신 같은 `TimeFormatError`(형식 오류 메시지)로 거절된다.
  `isValidCalendarDateTime`(월 1~12, 일은 그 달의 실제 일수까지, 시 0~23, 분·초 0~59)을 Date 산술에
  넘기기 전에 직접 검증한다 — `Date.parse("2026-02-30T10:00Z")`가 조용히 "3월 2일"로 굴러가며
  `NaN`도 `RangeError`도 내지 않는 걸 직접 확인하고(13월·40일은 `NaN`이 되지만 2월 30일은 그렇지
  않다 — 둘이 일관되지 않다), `Date.parse`/`Date.UTC`의 검증을 신뢰하지 않기로 했다.
- **H10(불변 확인)** — 응답 변환(`toKstDeep`, H3)과 `now_kst`(H4)는 손대지 않았다. 스킬 본문은 이미
  "Z 금지"를 안내하고 있어(HF-1 H5) 다시 고치지 않았다 — 스킬 안내와 MCP 쪽 강제가 이제 같은 말을
  한다.
- **`mcp/src/server.ts`는 무수정** — 호출 시그니처(`normalizeInstant(v)`/`normalizeOccurredAt(v, now)`)가
  그대로라 호출부를 고칠 이유가 없었다. 동작 변화는 전부 `time.ts` 내부에 있다.
- **`time-check.ts`**: 기존 ③("Z·오프셋은 그대로") 단언을 "오류"로 뒤집고, `occurredAt=…Z` 거절
  2건, 달력에 없는 값 5건(13월, 2월 30일, 25시, 61분, occurredAt 날짜만 경로)을 추가 — 총 26→33건.

**임의로 정한 것:**
- **달력 오류 메시지를 새로 만들지 않고 기존 형식-오류 메시지(`FORMAT_MESSAGE`)를 재사용** — "같은
  TimeFormatError 문구로"(리드 프롬프트 표현)를 "Z 거절 메시지(H1')를 그대로 재사용"이 아니라 "기존에
  이미 쓰던 형식-오류 메시지를 그대로 재사용"으로 읽었다. Z 거절 메시지는 "Z나 +09:00을 붙이지
  말라"는 내용이라 13월·40일 같은 달력 오류에는 맞지 않는 조언이기 때문 — 형식이 비슷해 보여도
  실제로는 "유효한 YYYY-MM-DDTHH:mm가 아니다"가 맞는 설명이라고 판단했다.
- **`daysInMonth`를 `Date.UTC(year, month, 0)`로 구현** — `month`를 1-based로 받아 그 값을
  `Date.UTC`의 0-based 월 인자로 그대로 넘기면 "`month`(1-based)의 0일" = "그 전달의 마지막 날" =
  "`month`(1-based) 달의 실제 일수"가 된다(윤년도 Date 자체가 맞게 계산). 별도 윤년 공식을 손으로
  적지 않았다 — 이 산술 자체도 Date 산술이라 "타임존에는 기대지 않는다"는 제약과 다른 층위의
  얘기다(캘린더 길이 계산일 뿐, 시간대 변환이 아니다).

**검증:**
- `npx tsc --noEmit`(mcp): 클린.
- `npx tsx scripts/time-check.ts`: **33건 전부 통과**(기존 26건 + 신규 7건).
- 완료 조건(tsc 클린 + 전부 통과) 충족.

## 28. UX-9 완료 (2026-12-20, 코멘트 화면 — 프론트만)

> 근거: `architecture/41_execution_spec_ux9_comments.md`. 기준 HEAD `8e379a9`(origin/main 동일).
> 백엔드는 S8(`06dc6a8`)에서 끝났다 — 이번은 프론트엔드만. 목업: `개선 검토/mockup/index.html`
> D6·E2·E4, `desktop.html` G1·G2, `style.css` `.tabs`/`.cm`/`.composer`/`.mention-pop`/`.cmt-badge`.

**무엇을 만들었나:**
- **공용 부품(W1)**: `api/comment.ts`(`useComments`·`useCommentMentionable`·create/update/delete 뮤테이션,
  무효화는 W15 대상별 목록 그대로), `domain/comment.ts`, `lib/comment.ts`(`mentionQueryAt`·
  `applyMention`·`activeMentionIds`·`splitMentions`·`commentTimeLabel` — 5개 모두 순수 함수, 새 패키지
  없음), `components/comment/{CommentThread,CommentList,CommentItem,CommentComposer,MentionPopover}.tsx`,
  `components/ui/DetailTabs.tsx`(이벤트 상세의 기존 탭 모양을 그대로 뽑음 — `EventDetailBody`도 이걸
  쓰도록 바꿔 모양이 하나로 합쳐짐), `components/ledger/TransactionSummaryCard.tsx`(기존 읽기 전용 요약
  카드를 추출 — 읽기 전용 화면과 코멘트 탭이 같이 씀, 모양 불변).
- **탭(W2·W5)**: 거래(`TransactionDetailBody`)·일정(`app/schedule/[id].tsx`)·기록(`app/diary/[id].tsx`,
  보기 모드만)·이벤트(`EventDetailBody`) 상세에 `DetailTabs`. `tab=comments` 라우트 파라미터로 4개
  라우트 모두 코멘트 탭으로 바로 연다. 상세 탭 내용(특히 거래/일정/기록의 수정 폼)은 탭을 바꿔도
  마운트를 유지한 채 `display:none`으로 숨긴다 — 입력 중이던 내용이 탭 전환으로 날아가지 않게.
  마스킹 거래는 그대로 탭 바 없이 안내 문구만(W4).
- **멘션·입력창(W7~W14)**: `CommentComposer`가 `@` 입력 감지→멘션 팝업→선택 반영→전송 시
  `activeMentionIds`로 깨진 멘션 제거까지 전담. 웹 Enter=전송/Shift+Enter=줄바꿈(W12), 실패 시 입력
  복원 + W14 토스트 매핑(422 `COMMENT_RATE_LIMITED`/`MENTION_NOT_ALLOWED`, 404, 기타).
- **배지·알림·설정(W16~W20)**: `TxRow`·`EventTimeline`·`EventCard`·`EventMiniCard`에 `💬 n`(`EventTimeline`
  배지만 탭 가능 — `tab=comments`로 직행, 그 외는 그대로 첫 탭). `domain/notification.ts`에
  `COMMENT_ADDED`·`COMMENT_MENTION`·`targetType`·`targetId` 추가, `NotificationList.go()`에 새 분기를
  **맨 앞에 추가**(기존 6종 분기는 바이트 단위로 그대로 — diff로 확인). 설정에 "코멘트 알림" 토글 1줄,
  `useUpdateNotificationSettings` 호출마다 `notifyComments`를 항상 동봉.

**임의로 정한 것(스펙 §7 X1~X5 외, 분석 세션 보고용):**
- **거래 코멘트 탭 머리글에 "볼 수 있는 사람" 줄을 넣지 않음** — W3 문장이 요약 카드가 담는 정보로
  "볼 수 있는 사람"을 나열하지만, 그걸 카드 안에 다시 넣으면 "읽기 전용 화면 모양 그대로"(W3 명시)가
  깨진다. 목업 D6의 코멘트 탭 카드도 이 줄이 없어, 기존 박스를 그대로 뽑는 쪽을 택했다.
- **멘션 팝업의 "선택 강조 줄"을 누르기/호버 상태로만 구현** — 웹 화살표키 탐색은 스펙상 선택
  사항(W11)이라 만들지 않았고, 대신 `Pressable`의 `pressed` 상태에 `primarySurface` 배경을 줘 목업의
  강조 느낌만 재현했다.
- **알림 링크 문구를 "코멘트 보기 ›"로(화살표 포함)** — 스펙 표의 "코멘트 보기"는 문구 자체이고, 같은
  목록의 다른 5종 링크가 전부 끝에 " ›"를 붙이는 기존 관례(`linkLabel`)를 따라 맞췄다.
- **이벤트 코멘트 탭의 "맨 아래로 스크롤"을 바깥 페이지 ScrollView 기준으로** — X3(커버·통계 유지)
  때문에 코멘트 목록만 따로 스크롤 컨테이너를 두지 않고, 코멘트 탭일 때 페이지 전체를 `CommentThread`
  대신 `CommentList`+`CommentComposer`로 직접 구성(스펙 §2.4가 허용한 대안)해 그 바깥 ScrollView를
  그대로 썼다.

**검증:**
- `cd frontend && npx tsc --noEmit`: 클린(Expo 서버·린트는 돌리지 않음, 스펙 지시대로).
- §4-2 자가 확인 ①~⑥: 금지 파일 diff 0(상시 제외 3종 외), `commentCount`는 4종 도메인 타입 + 배지·탭
  라벨에서만(일정·기록은 단건 조회 값만), 기존 알림 6종 `go()` 분기 diff 무변화, `mentionPersonIds`는
  `activeMentionIds` 경로로만 구성, 마스킹 거래는 탭 바 없음, 설정 PUT은 항상 `notifyComments` 동봉.

## 29. N-A 완료 (2026-12-20, Android 내부 APK 첫 빌드 — 프론트만)

> 근거: `architecture/42_execution_spec_n_track_android_first.md` §3~§5. 기준 HEAD `1249c9a`
> (UX-9까지 배포, origin/main 동일). 백엔드·MCP·compose는 바꾸지 않는다(A9).

**무엇을 만들었나:**
- **A1** — `frontend/app.json`에 `android.package`·`ios.bundleIdentifier` 모두 `com.saristock.familyos`,
  `android.versionCode: 1`, `ios.buildNumber: "1"` 추가. `npx expo config --type public`으로 네 값 모두
  확인(자가 확인 ②).
- **A2** — `frontend/eas.json` 신규: `cli.appVersionSource: "local"`, `build.preview`
  (`distribution: internal`, `android.buildType: apk`, `env.EXPO_PUBLIC_API_BASE_URL`=운영 도메인).
  `build.production`은 만들지 않음(N-B 때). 비밀값 0건(자가 확인 ④).
- **A3(F4 수정)** — `app/_layout.tsx`의 `saveRefreshTokenAfterRouteSettles` 진입 조건을
  `Platform.OS !== 'web' || typeof window === 'undefined' || !window.location`으로 바꿔, 네이티브에서
  로그인 직후 `window.location.pathname` 접근으로 멈추던 것(F4)을 고쳤다. 웹은 기존 폴링 분기 그대로.
- **A4(§3.4 21개 파일 점검)** — 아래 표. 결론: **A3(F4) 외에는 이미 전부 `Platform.OS`로 막혀 있어
  네이티브에서 `window`/`document`에 닿는 경로가 0이었다.** 전체 레포 재검색(`grep -rl
  "window.|document.|navigator.|localStorage."`)으로도 이 6개 파일(`storage.ts`·`confirm.ts`·
  `use-online.ts`·`prefs.ts`·`pickImage.ts`·`_layout.tsx`) 밖에서는 DOM 전역을 쓰지 않음을 확인 —
  `createElement('input', ...)` 4개 파일(DatePill·TimeInput·DateInput·EventForm)도 전부
  `Platform.OS === 'web'` 분기 안.

  | 파일 | 네이티브 경로가 window/document에 닿는가 | 비고 |
  |---|---|---|
  | `lib/storage.ts` | 아니오 | `isStandbyRoute()`가 `window`를 읽지만 호출부(`saveRefreshToken` 등)가 이미 `Platform.OS==='web'`으로 감쌈 |
  | `lib/confirm.ts` | 아니오 | `window.confirm`/`alert`는 web 분기 안에만 |
  | `hooks/use-online.ts` | 아니오 | `Platform.OS!=='web'`이면 `navigator`/`window` 코드 전에 리턴 |
  | `lib/prefs.ts` | 아니오 | `localStorage`는 web 분기 안, 네이티브는 메모리 변수 |
  | `lib/pickImage.ts` | 아니오 | `Platform.OS!=='web'`이면 `document` 코드 전에 `null`/`[]` 리턴 |
  | `app/_layout.tsx` | **고쳤음(F4)** | A3로 수정 — 이전엔 네이티브에서 `TypeError`로 로그인 직후 멈춤 |
  | `lib/sse.ts` | 아니오 | window/document 참조 자체가 없음(`fetch`만) |
  | `hooks/use-breakpoint.ts` | 아니오 | window/document 참조 없음, `Platform.OS!=='web'`이면 'mobile' 즉시 리턴 |
  | `hooks/use-app-focus-refetch.ts` | 아니오 | window/document 참조 없음(AppState만), web이면 조기 리턴 |
  | `components/standby/WidgetCarousel.tsx` | 아니오 | window/document 참조 없음(Animated/제스처만) |
  | `components/ledger/DatePill.tsx` | 아니오 | `createElement('input')`은 `Platform.OS==='web'` 분기 안(WebDateInput) |
  | `components/form/TimeInput.tsx` | 아니오 | 위와 동일 패턴 |
  | `components/form/DateInput.tsx` | 아니오 | 위와 동일 패턴 |
  | `components/event/EventForm.tsx` | 아니오 | `MiniDateField`도 동일 패턴, `pickImage` 호출 없음 |
  | `components/event/EventCover.tsx` | 아니오 | window/document 참조 없음(`backgroundImage` 스타일 분기뿐) — `pickImage`도 호출하지 않음(스펙 A5 예시 "EventCover 등"과 달리 실제로는 사진 선택 기능이 없는 파일) |
  | `components/diary/NewDiaryPhotos.tsx` | 아니오 | window/document 참조 없음. `Platform.OS!=='web'`이면 "＋ 사진" 칸 자체를 렌더하지 않음(안내 문장으로 대체) — `pickImagesWeb` 호출(`app/diary/new.tsx`의 `pickMore`)이 네이티브에서 아예 도달 불가 |
  | `components/comment/CommentComposer.tsx` | 아니오 | window/document 참조 없음. 웹 전용 Enter-전송 분기만 `Platform.OS!=='web'`으로 스킵 |
  | `components/QuickAddSheet.tsx` | 아니오 | "사진만" 타일(`pickImageWeb` 호출 지점)이 `Platform.OS==='web'`일 때만 타일 목록에 포함 — 네이티브에선 타일 자체가 없음 |
  | `components/PhotoSection.tsx` | 아니오 | window/document 참조 없음. 네이티브면 추가 버튼 대신 안내 문장(`사진 추가는 앱에서 추후 지원`) |
  | `app/assistant.tsx` | 아니오 | `Platform.OS!=='web'`이면 채팅 코드 전에 "웹에서만" `EmptyState`로 리턴(F6) |
  | `api/photo.ts` | 아니오(해당 없음) | `uploadPhoto`가 `Platform.OS!=='web'`이면 즉시 에러 — 어차피 호출부(PhotoSection/QuickAddSheet)가 네이티브에서 호출 자체를 안 함 |

- **A5(미지원 기능 안내)** — 실제 `pickImageWeb`/`pickImagesWeb` 호출부를 `grep`으로 다시 찾아보니
  스펙이 예로 든 "PhotoSection, NewDiaryPhotos, EventCover 등"과 실제 호출부가 달랐다(§29-2 참고).
  코드를 다시 보니 **PhotoSection·NewDiaryPhotos·QuickAddSheet 세 곳 모두 이미 네이티브에서 그 버튼
  자체를 렌더하지 않는다**(눌러도 아무 일 없는 버튼이 아니라, 버튼이 애초에 없다) — A5가 막으려는
  "조용히 아무 일도 안 하는 버튼"이 이미 존재하지 않아 추가 수정이 필요 없었다. 실제로 손을 댄 곳은
  `app/integrations.tsx` 하나 — 네이티브에서만 "앱에서는 연결 후 직접 돌아와 주세요." 한 줄을 추가(구글
  캘린더 연결 버튼 자체의 `Linking.openURL` 동작은 그대로). 비서 채팅(F6)·StandBy(안내 불요, 스펙 명시)는
  기존 그대로.
- **A6·A9(불변 확인)** — 모든 분기는 `Platform.OS`. 웹 화면 모양·동작 변경 없음(diff로 확인 — 웹 전용
  코드 경로는 손대지 않았다). `backend/**`·`mcp/**`·compose·`package.json` diff 0.

**임의로 정한 것(§29-2):**
- **PhotoSection·NewDiaryPhotos·QuickAddSheet에 A5 토스트를 추가하지 않음** — 스펙 F5/A5는 "버튼을
  눌러도 아무 일이 없다"는 전제였지만, 지금 코드는 이미 네이티브에서 그 버튼 자체를 렌더하지 않는다
  (추가 버튼 대신 안내 문장이거나, 타일 목록에서 아예 빠짐). 똑같은 내용의 토스트를 억지로 더하면
  "버튼 보임 → 누름 → 토스트"라는, 지금보다 더 혼란스러운 흐름이 돼 오히려 퇴보라고 판단했다. 실제
  "눌러도 아무 일 없는" 경로는 하나도 못 찾았다(A4 표 참고) — 찾았다면 거기엔 토스트를 추가했을 것이다.
- **`EventCover.tsx`는 그대로 둠** — 스펙이 "pickImage 호출부" 예시로 들었지만 실제로는 사진 선택
  기능이 전혀 없는 파일(그라데이션 커버만 그림). 코드와 스펙의 사실 관계가 다른 경우로 보고, 코드
  쪽을 신뢰해 손대지 않았다.

**검증:**
- `cd frontend && npx tsc --noEmit`: 클린.
- 자가 확인 ①~④: 금지 파일 diff 0(상시 제외 3종 외), `expo config --type public`에 4개 식별자 필드
  모두 노출, A4 표에서 네이티브가 window/document에 닿는 곳 0(F4만 고쳐서 0으로 만듦), `eas.json`
  비밀값 0.

## 30. N-B 진행 (2026-12-20, iPhone TestFlight 첫 배포 — 설정만, 앱 코드 무수정)

> **보류(2026-12-20) — iPhone은 홈 화면 웹 앱(스펙 44, N-W)으로 간다.** 유료 Apple Developer
> 멤버십 없이 가는 쪽으로 계획이 바뀌어, 빌드·submit은 실행하지 않았다. 아래는 설정 변경만의 기록.

> 근거: `architecture/43_execution_spec_nb_ios_testflight.md`. 기준 HEAD `0f3134f`(N-A + EAS 프로젝트
> 연결, origin/main 동일). 계기: 사용자가 Apple Developer Program에 가입(2026-12-20). 이번엔
> `app.json`/`eas.json`/문서만 바뀐다 — `frontend/src`는 diff 0(I8, N-A에서 네이티브 공통 경로를 이미
> 점검했으므로 iOS 전용 코드 수정은 없음).

**무엇을 만들었나:**
- **I1** — `frontend/app.json`의 `ios.config.usesNonExemptEncryption: false` 추가(B5 — HTTPS만 쓰고
  자체 암호화가 없어 수출 규정 면제, 업로드마다 뜨는 질문을 없앤다).
- **I2** — `frontend/eas.json`에 `build.production` 추가: `ios`만(`android` 키 없음 — Android 정식
  배포(AAB)는 지금 만들지 않는다, APK로 충분), `distribution`은 키를 아예 안 둬서 기본값 `store`,
  `env.EXPO_PUBLIC_API_BASE_URL`은 `preview`와 같은 운영 주소.
- **I3** — `submit.production.ios`를 빈 객체로만 둠 — 첫 `eas submit`이 App Store Connect 앱을
  만들거나 고르도록 묻는다. 그때 나오는 `ascAppId`는 두 번째 커밋으로 남긴다(아직 실행 전이면 이
  문서를 갱신).
- **확인** — `npx expo config --type public`은 `ios.config` 블록 자체를 보여주지 않는다(네이티브
  빌드 전용 필드라 공개 매니페스트에서 빠짐 — 스펙 §3-1의 가정과 다름, §30-2 참고). 대신 `npx expo
  config --type prebuild`로 `ios.config.usesNonExemptEncryption: false`가 실제로 반영됨을 확인했다.
  `bundleIdentifier`·`buildNumber`는 두 명령 모두에서 보인다.

**임의로 정한 것(§30-2):**
- **자가 확인 수단을 `--type public`에서 `--type prebuild`로 바꿈** — 스펙 §3-1은 "`npx expo config
  --type public`으로 `ios.config.usesNonExemptEncryption`과 bundleIdentifier를 확인한다"고 했지만,
  실행해 보니 `--type public`은 `ios.config` 블록을 아예 내려주지 않는다(설계상 네이티브 빌드 전용
  필드는 공개 매니페스트에 포함하지 않는 것으로 보임). 같은 목적(값이 실제로 반영됐는지 읽기 전용
  확인)을 달성할 수 있는 `--type prebuild`로 바꿔 확인했다 — 둘 다 조회만 하는 명령이라 위험은 없다.

**검증:**
- `git diff`가 `frontend/app.json`·`frontend/eas.json`·문서(`deploy/README.md`,
  이 파일)뿐이다. `frontend/src` diff 0.
- `eas.json`에 비밀값 0(ascAppId·appleTeamId는 비밀값 아님 — 아직 없음. 앱 전용 암호·API 키 파일
  경로 없음).
- `usesNonExemptEncryption: false`·`buildNumber`는 `--type prebuild`로 확인.

## 31. N-W 완료 (2026-12-20, iPhone 홈 화면 웹 앱 — PWA)

> 근거: `architecture/44_execution_spec_nw_iphone_web_app.md`. 기준 HEAD `0f3134f`. §3-0(N-B 정리)은
> 이 라운드 시작 전에 끝남 — 커밋 `f8229c6`("chore: N-B iOS 빌드 설정(보류 — iPhone은 웹 앱으로)"),
> §30 머리에도 "보류" 한 줄 추가. 사용자 결정: iPhone은 유료 Apple 멤버십 없이 웹 앱으로 →
> N-B(스펙 43)는 보류, iOS 빌드·submit 없음.

**무엇을 만들었나:**
- **P1** — `frontend/src/app/+html.tsx` 신규. 지금까지 이 파일이 없어 Expo 기본 템플릿(`lang="en"`,
  `charSet`·`viewport`(`shrink-to-fit=no`, **`viewport-fit=cover`는 넣지 않음**)·`X-UA-Compatible`·
  `ScrollViewStyleReset`)을 그대로 썼다 — `npx expo export -p web`으로 바뀌기 전 산출물을 직접 확인해
  그 내용 그대로 옮겨 적었다(추측하지 않음). 거기에 iOS 홈 화면 앱 메타(`apple-mobile-web-app-capable`·
  `mobile-web-app-capable`·`apple-mobile-web-app-title="Family OS"`·
  `apple-mobile-web-app-status-bar-style="default"`(`black-translucent` 아님))·라이트/다크
  `theme-color`(각각 `#f9f9f9`/`#0b0b0b`, `Colors.light/dark.background`와 동일)·`manifest.json`·
  `apple-touch-icon.png` 링크를 추가만 했다.
- **P2·P3** — `frontend/public/manifest.json`(이름 "Family OS", `start_url`/`scope`="/",
  `display`="standalone", 아이콘 192·512 `purpose: any`) + 아이콘 3개
  (`apple-touch-icon.png` 180², `icon-192.png`, `icon-512.png`) — 전부 `sips -z`로 기존
  `assets/images/icon.png`(1024²)를 축소해 만들었다(새 패키지·새 디자인 없음, X1). `npx expo export
  -p web`을 직접 돌려 `public/`의 네 파일이 산출물 루트에 그대로 복사됨(W1·P2의 "추정"을 실측으로
  확인)과, 생성된 `index.html`의 `<head>`에 메타 태그·링크가 정확히 들어감을 확인했다.
- **P4** — `lib/storage.ts`에 `isStandaloneWebApp()` 추가(스펙 정의 그대로: `display-mode: standalone`
  미디어쿼리 또는 `navigator.standalone`). `saveRefreshToken`/`loadRefreshToken`/`clearRefreshToken`
  세 함수 모두 영속 조건을 `isStandbyRoute() || isStandaloneWebApp()`로 넓혔다 — 홈 화면 앱(standalone)
  이면 refresh 토큰이 `localStorage`에 저장돼 앱을 완전히 종료했다 다시 열어도 로그인이 유지된다.
  브라우저 탭(standalone 아님, `/standby` 아님)은 그대로 메모리만 쓴다 — 로직상 조건이 모두 `false`면
  기존 `memory[...]` 분기로 그대로 떨어진다(새 분기를 끼워 넣지 않고 기존 OR 조건에 한 항만 추가).
  `_layout.tsx`의 `/standby` 경로 폴링은 경로 판정이라 손대지 않았다(P4 지시대로).

**임의로 정한 것(§31-2):**
- 없음 — 스펙 P1~P4를 문구 그대로 구현했고, 추정("추정"이라고 적힌 부분들: `public/` 복사 동작,
  export 전 기본 템플릿 내용)은 전부 `npx expo export -p web`을 실제로 돌려 확인했다(읽기 전용 빌드,
  Expo 개발 서버 아님).

**검증:**
- `cd frontend && npx tsc --noEmit`: 클린.
- 자가 확인 ①~④: 금지 파일 diff 0(상시 제외 3종 외, `frontend/src` diff는 `storage.ts` 수정 +
  `+html.tsx` 신규뿐), `storage.ts` 로직상 브라우저 탭 경로는 기존과 동일하게 메모리만 사용, `+html.tsx`
  기본 템플릿 요소 유지(실제 export로 확인), 아이콘 3개 크기(`sips -g pixelWidth -g pixelHeight`)
  180/192/512 전부 확인.

## 32. N-4a 완료 (2026-12-20, 서버 푸시 기반 · 웹 푸시 · 08:00 오늘 일정 · 설정 — V15)

> 근거: `architecture/45_execution_spec_n4a_web_push.md`. 기준 HEAD `4c2b188`(N-W까지 배포,
> origin/main 동일). 사용자 결정: Android는 APK 앱 푸시(N-4b, 이번 범위 아님), 08:00 알림은 사람마다
> 켜고 끔(기본 켜짐), 텔레그램 봇은 푸시 확인 후 은퇴(N-4c, 이번 범위 아님 — 지금은 계속 둘 다 온다).

**무엇을 만들었나:**
- **V15**(`db/migration/V15__push.sql`): `push_subscription`(P1, 기술 테이블 — soft-delete 안 씀,
  `endpoint_hash` UNIQUE로 upsert), `notification.pushed_at`(P2, 기존 행은 전부 `NOW(6)`으로 채워
  배포 직후 몰아서 안 나가게), `person_setting.notify_daily_brief`+`daily_brief_sent_on`(P3).
- **암호화(P5, JDK만)**: `push/crypto/{EcKeys,Hkdf,Ecdsa,WebPushEncryptor,VapidJwt}` — RFC 8291
  (ECDH P-256→HKDF-SHA256 2단계→AES-128-GCM)·RFC 8292(VAPID ES256 JWT, DER↔raw r‖s 직접 변환).
  **RFC 8291 Appendix A의 실제 예시값**(ua/as 키쌍·auth_secret·salt·평문·최종 암호문 바이트까지)을
  그대로 가져와 `WebPushEncryptionTest`에서 바이트 단위로 대조 — 첫 실행에 그대로 통과했다.
- **발송기**: `PushDispatcher`(15초, P6) — `NotificationPushMarker`를 별도 빈으로 분리해 "먼저
  `pushed_at` 커밋 → 그다음 전송 시도"를 자가 호출(self-invocation) 트랜잭션 함정 없이 보장(최대 1회
  전달). `PushSendService`가 구독 전부로 보내고 실패 규칙(P8: 404/410 삭제, 그 외 `failure_count+1`,
  20회 넘으면 삭제)을 디스패처·08:00 작업·`/test`가 공유한다. `WebPushSender`는
  `java.net.http.HttpClient`만 쓴다(연결 5초·요청 10초).
- **`DailyBriefJob`**(P9·P10): 대상 선정을 `person_setting`이 아니라 **`push_subscription`에서
  시작**한다(아래 §32-2 참고 — lazy 생성 관례상 설정을 한 번도 안 건드린 사람은 `person_setting` 행
  자체가 없어서다). `AgentApiService.actingAs`와 같은 패턴으로 그 사람 권한으로
  `TimelineService.timeline`을 호출해 `SCHEDULE`만 추린다.
- **API**(P13~P16): `GET /push/config`, `POST`/`DELETE /me/push-subscriptions`, `POST
  .../test`(디스패처를 거치지 않는 즉시 전송).
- **설정**(P17): `PersonSetting`·`PersonSettingResponse`·`UpdateNotificationSettingRequest`·
  `PersonSettingService`에 `notifyDailyBrief`(nullable PUT, null=유지) 추가.
- **프론트**: `public/sw.js`(P18, fetch 핸들러 없음), `lib/push.ts`(P20, `pushSupport`·
  `getPushState`·`enablePush`·`disablePush`·`syncPushSubscription` — iOS 판정은 UA, standalone
  판정은 `lib/storage.ts`의 `isStandaloneWebApp`을 export해 재사용), `api/push.ts`,
  `app/settings.tsx`(P21 세 줄: 이 기기에서 푸시 받기·테스트 알림 보내기·아침 8시 오늘 일정, 네이티브는
  "앱 푸시는 다음 업데이트에서 지원해요" 한 줄로 대체), `api/session.ts`(P22 로그아웃 시
  `disablePush()` 선시도, P20 로그인·부트스트랩 뒤 `syncPushSubscription()`), `nginx.conf`(P19:
  `/sw.js` no-cache, 없는 정적 파일 404 — SPA HTML 폴백 금지). 리뷰어가 실제 `npx expo export -p web`
  산출물을 떠서 교차검증한 결과 벡터 아이콘 폰트(`.ttf`)가 404 규칙의 확장자 목록에 빠져 있던 걸
  찾아줬다 — 지금은 해시 경로 파일이 항상 존재해 무해하지만, 빠지면 이 기능이 막으려는 바로 그 버그
  (problems/40 O1)가 폰트 경로에서 재발할 수 있어 `ttf|woff|woff2|svg`를 추가해 고쳤다(재검증 export로
  확장자 목록 재확인 완료).

**임의로 정한 것(§32-2):**
- **`person/controller/MeSettingsController.java` 수정** — §3 허용 목록에 명시돼 있지 않지만,
  `PersonSettingService.updateNotificationSettings`에 `notifyDailyBrief` 인자를 추가(P17이 명시적으로
  요구)하면서 그 유일한 호출부인 이 컨트롤러도 기계적으로 한 줄 고쳐야만 기능이 실제로 동작한다 —
  DTO·서비스 변경의 불가피한 부수효과로 보고 함께 고쳤다.
- **기존 테스트 3개 파일 수정**(`NotificationIntegrationTest`·`CommentIntegrationTest` — `테스트`는
  §3에 명시적으로 허용됨) — `changeNotificationSettings`/`updateNotificationSettings`가 인자 1개
  늘어나며 깨진 기존 호출부에 `null`(값 유지)을 추가했을 뿐, 그 테스트들의 검증 의도는 바꾸지 않았다.
- **`DailyBriefJob`의 대상 선정을 스펙 문구와 다르게 함** — P9는 "notify_daily_brief=1이고
  ...구독이 1개 이상 있는 사람"이라고 적어 `person_setting` 테이블에서 시작하는 것처럼 읽히지만,
  `PersonSettingService` 자체 문서화된 lazy 생성 관례(설정 화면을 전혀 안 건드리면 행 자체가 없음,
  기본값으로 "응답"만 함)상 그렇게 하면 "기본값이 이미 켜짐이라 설정 화면을 아예 안 열어본 사람"이
  영원히 대상에서 빠진다. 그래서 거꾸로 `push_subscription`(구독이 있다는 사실 자체가 유일한 필수
  조건)에서 대상 personId 목록을 뽑고, 그 사람마다 설정을 조회(없으면 기본값 true)하는 순서로 짰다 —
  최종 동작은 스펙의 의도("기본 켜짐, 구독 있는 사람")와 같다.
- **`PushLinks`의 마지막 폴백을 스펙 표가 아니라 실제 프론트 코드와 맞춤** — P7 표는 "그 밖엔
  transactionId 있으면 거래 상세, 없으면 `/notifications`"라고 적었지만, UX-9에서 확인한 실제
  `NotificationList.go()`의 마지막 else는 `/notifications`가 아니라 `/ledger?seg=accounts`다. P7
  자체가 "프론트와 같은 규칙"이라고 명시했으므로 원 의도를 따라 실제 코드를 그대로 옮겼다(현재 8종
  알림 중 이 폴백 자체를 타는 경우는 없어 실질적 영향은 없다 — `PushLinksTest`에 두 경우 모두 기록).
- **`/test` 알림의 `tag`를 `"test"` 고정값으로** — P16이 tag를 명시하지 않아 임의로 정했다(브라우저가
  중복 테스트 알림을 쌓지 않고 하나로 덮어쓰게 하려는 것, 기능에 영향 없음).
- **설정 화면에 "지금은 푸시를 쓸 수 없어요"(서버 `GET /push/config`의 `enabled=false`) 상태 한 줄
  추가** — P21은 기기별 상태(미지원/iOS/권한거부) 3가지만 나열했지만, 서버에 VAPID 키가 없는 경우
  (P4)도 토글을 켤 수 없는 또 하나의 이유라 같은 자리에 안내를 보탰다.

**검증:**
- `./gradlew test`: 0 실패(기존 전부 + 신규 단위 3클래스).
- `./gradlew integrationTest`(Docker, Testcontainers MySQL): 0 실패(기존 전부 + 신규 3클래스
  16테스트 — 디스패처 6·08:00 작업 6·구독 API 4).
- `cd frontend && npx tsc --noEmit`: 클린.
- 자가 확인 ①~⑤: 금지 영역(`mcp/**`·compose·`deploy/**`·V1~V14·`package.json`) diff 0,
  `NotificationService` diff 0, 로그·응답에 개인키·`auth`/`p256dh`·알림 본문 없음(grep로 확인 —
  `WebPushSender` 로그는 endpointHost·status·예외 클래스명뿐), `.env` git status 미노출,
  `sw.js`에 `fetch` 리스너 없음.

## 33. UX-A 완료 (2026-12-20, 비서 바로 가기 — 하단 탭 + 비서 전용 홈 화면 앱)

> 근거: `architecture/46_execution_spec_ux_a_assistant_shortcut.md`. 기준 HEAD `3cd20e4`(N-4a까지
> 배포 확인 — 웹 컨테이너 레이블과 커밋 일치, origin/main 동일). 사용자 결정: 하단 탭과 비서 전용 홈
> 화면 아이콘 둘 다(U1~U6).

**무엇을 만들었나:**
- **U1**: `AppTabBar.tsx`에 "비서"(`chatbubbles-outline`, `router.push('/assistant')`)를 ＋처럼 컴포넌트가
  직접 그리는 특수 항목으로 추가. `NAV_TABS`/`(tabs)` 라우트는 건드리지 않음. 모바일은 `홈·캘린더·＋·
  가계부·이벤트·비서` 순(맨 끝), 레일·사이드바는 이벤트 다음. `Platform.OS === 'web'` 가드로 웹에서만
  보이고, 라우트가 아니라서 활성 표시는 없다. `assistantStatus`와 무관하게 항상 보인다(탭이 생겼다
  사라지는 걸 피하려는 의도 — 연결 안 됐으면 비서 화면 자체가 안내를 보임).
- **U2**: `public/manifest-assistant.json`(신규) — `id "/assistant"`, `start_url "/assistant"`,
  이름 "Family OS 비서". 기존 `manifest.json`에 `"id": "/"` 추가(두 앱 구분, 아이콘은 X1대로 동일).
- **U3**: `hooks/use-assistant-manifest.ts`(신규) — `app/assistant.tsx` 마운트 중 `link[rel=manifest]`
  href와 `meta[name=apple-mobile-web-app-title]` content를 비서 값으로 바꾸고, 언마운트 시 마운트 직전
  값으로 되돌린다. 웹 전용(훅 내부에서 `Platform.OS`·`document` 가드).
- **U5**: `manifest.json`에 `shortcuts`(Android Chrome 길게 누르기 바로 가기 "비서" → `/assistant`)
  추가.
- **U4·U6**: 코드 변경 없음(아래 "임의로 정한 것" 참고) / 목업과의 의도적 차이로 기록.

**임의로 정한 것(§33-2):**
- **U4 첫 번째 규칙("뒤로 갈 곳이 없으면 뒤로 버튼 숨김")에 코드를 추가하지 않음** — `/assistant`는
  루트 `Stack`(`headerShown:false`)의 한 화면이고, 비서 전용 앱(`start_url "/assistant"`)으로 처음
  열리면 그 화면이 스택의 첫(유일한) 항목이라 `router.canGoBack()`이 이미 false이며, expo-router/
  react-navigation은 그 경우 기본적으로 뒤로 버튼을 그리지 않는다(이전 화면이 없으므로). 스펙이 "expo-
  router 기본 동작을 확인하고, 필요할 때만 `headerLeft`를 조정한다"고 적어, 기본 동작이 이미 요구사항과
  같다고 판단해 `headerOptions`를 그대로 뒀다 — 실행 환경에서 PWA를 직접 설치해 확인하는 건 §3 사용자
  확인 절차(아래)로 넘긴다.
- **U6(목업에 없는 탭)는 문서만 갱신** — `docs/19` §5(목업과의 의도적 차이 목록)에 직접 접근하지 못해
  (§2 수정 허용 목록에 없음) 대신 이 진행 기록(§33)과 `docs/07-frontend-design.md`의 내비게이션 한 줄에
  남긴다.

**검증:**
- `cd frontend && npx tsc --noEmit`: 클린.
- 자가 확인 ①~④: 금지 파일 diff 0(§2 허용 파일만 변경 확인), 네이티브 분기(`breakpoint==='mobile'`)는
  `Platform.OS==='web'` 가드로 비서 탭 미렌더, `useAssistantManifest` cleanup이 마운트 직전 값으로
  복원(코드 검토로 확인 — `prevHref`/`prevTitle`을 클로저에 캡처), 두 매니페스트 JSON `python3 -m
  json.tool`로 유효성 확인.
- 리뷰어(폭 360·390 라벨): `mobileItem`은 `flex:1`·가운데 ＋ 는 고정 50px, 좌우 패딩 6px씩이라 360px
  기준 탭 5개(비서 포함, ＋ 제외) 몫은 `(360-12-50)/5 ≈ 59.6px`, 390px 기준 `≈65.6px` — 가장 긴 라벨
  (캘린더/가계부/이벤트, 3자) fontSize 11 기준 실측 없이 추정 폭 ~35~40px로 여유가 있어 줄바꿈·말줄임
  위험 없음(`numberOfLines={1}`은 그대로 안전망).
- web 배포: GIT_COMMIT 빌드 → up → 레이블 확인 → `curl /manifest-assistant.json` 200/JSON 확인 → push.

## 34. 알림 캡처 1단계 진행 (2026-12-27, 결제 알림 자동 연동 — 수신·기기 관리, 새 브랜치)

> 근거: `architecture/53_execution_spec_notification_capture_stage1.md`. 기준 HEAD `802ce09`(P0-3
> 반영 이후, origin/main 동일). 새 브랜치 `feat/notification-capture-stage1`에서 작업 — **push·배포는
> 하지 않는다**(원안 §0-5, 이번 단계는 로컬 커밋까지만).

**무엇을 만들었나:**
- `capture_device`/`capture_notification` 테이블(V17) + 같은 이름의 JPA 엔티티 — 둘 다 BaseEntity
  미상속(D5, 원문·스냅샷 데이터라 수정이력·소프트삭제 의미 없음). `CaptureDeviceRepository`/
  `CaptureNotificationRepository`는 MyBatis가 아니라 평범한 JPA + 모든 메서드가 `familyId`를 명시적
  파라미터로 받는다(D6, `notification`/`push_subscription` 관례와 동일).
- `POST /api/v1/ingest/notifications` — 기기 토큰(`X-Capture-Device-Token`) 인증, JSON/일반 텍스트
  본문을 받아 NFC 정규화 후 저장. 인증번호/OTP/비밀번호 키워드가 있으면 DB·로그 어디에도 남기지
  않고 202만 응답. 같은 기기·앱·내용이 60초 이내 재수신되면 DUPLICATE로 저장. 8KB 초과 413, 제목·
  본문 모두 공백 400.
- 기존 `SecurityFilterChain`에 `CaptureDeviceTokenFilter`만 추가(D1 — 새 체인을 만들지 않음).
  `OncePerRequestFilter`라 디스패치 이전에 동작해 401(토큰 없음/무효/폐기)과 429(분당 60건, 인메모리
  슬라이딩 윈도우, D3 — 새 의존성 없음)를 필터가 직접 응답한다(D7).
  `ErrorCode`에 `PAYLOAD_TOO_LARGE`/`TOO_MANY_REQUESTS` 2개만 추가, `GlobalExceptionHandler`는
  수정하지 않았다(D4 — 이미 제너릭하게 `e.getErrorCode()`를 쓴다는 걸 통합 테스트로 확인).
- `/api/v1/capture-devices`(JWT) — 기기 등록(32바이트 토큰, DB엔 SHA-256 해시만, 평문은 등록 응답
  1회만)·목록·폐기(물리 삭제 대신 `revoked_at`). `/api/v1/capture-notifications`(JWT) — 받은 알림
  목록(가족 전체, status 필터).
- 프론트: `app/capture-devices.tsx`(기기 등록·목록·폐기, 토큰 발급 모달에서 1회만 평문 노출 + 복사),
  `app/capture-notifications.tsx`(상태별 필터 목록). 아바타 메뉴에 "결제 알림 연동" 항목 추가
  (`ProfileMenu.tsx`).
- `docs/notification-ingest-mapping.md`(신규) — 원안(설계서)과 실제 코드 이름 대응표.

**임의로 정한 것:**
- 기기 토큰 헤더명을 `X-Capture-Device-Token`으로 정함(원안에 헤더명이 없었음, 기존 `X-Agent-Token`/
  `X-Service-Token` 네이밍 관례를 그대로 따름).
- §1.2가 컨트롤러·서비스를 각 2개(`CaptureDeviceController`/`Service`, `CaptureIngestController`/
  `Service`)로 못박아 둬서, "받은 알림 목록" 조회(`GET /api/v1/capture-notifications`)를 새 파일 없이
  `CaptureDeviceController`/`Service`에 추가(§1.2 파일 목록에 없던 기능이라 판단 근거를 커밋 메시지에
  남김).
- JSON 본문 필드명을 `title`/`subtitle`/`body`로 정함(DB 컬럼명과 일치, 원안에 정확한 키 이름이
  없었음). 일반 텍스트는 subtitle 없이 "첫 줄=title, 나머지=body"로만 분리.
- `V17`에 `family_id` FK(`family(id)`)를 추가함 — 원안 SQL 초안엔 없었으나 이 레포의 다른 모든
  `family_id` 보유 테이블(`notification`/`push_subscription` 등)이 이 FK를 걸므로 관례를 맞춤.
- 기기 폐기 대상 조회를 `familyId`+`personId` 둘 다로 제한 — 원안에 "본인 기기만"이라는 문구 외
  세부 규칙이 없어, 같은 가족이라도 다른 사람 기기는 폐기 못 하게 더 보수적으로 정함.

**검증:**
- `./gradlew test`(capture 패키지 신규 7클래스 포함): 0 실패(기존 전부 + 신규).
- `cd frontend && npx tsc --noEmit`: 클린.
- 자가 확인(§4-2): `withAgentSource`류 금지 영역(ledger/integration, transaction/account ALTER,
  TransactionSource/ChangedVia, GlobalExceptionHandler, mcp/compose/deploy) diff 0. `SecurityConfig`
  diff는 매처 1줄 + 필터 추가 1줄이 핵심이고 그 외는 새 빈 의존성 배선(불가피, 기존 필터 순서는
  안 바뀜). `CaptureDeviceTokenFilter`/`CaptureDeviceIdentityResolver` 둘 다 OncePerRequestFilter
  + 직접 JSON 응답 패턴 확인. 새 `ErrorCode` 2개는 `CaptureIngestAuthFilterChainTest`로 실제
  `SecurityConfig` 체인+`GlobalExceptionHandler`를 태워 413/429 상태코드를 통합 테스트로 확인.
  `CaptureDevice`/`CaptureNotification` 둘 다 BaseEntity 미상속 사유가 클래스 Javadoc에 있음(D5).
  `CaptureNotificationRepository`/`CaptureDeviceRepository` 모든 메서드가 `familyId` 명시(D6,
  신원 해석용 `findByTokenHash` 1건 제외 — 그 메서드 자체가 family를 "알아내는" 입구라 예외 사유를
  Javadoc에 남김). 인증번호 필터링은 저장·로그 코드 자체를 안 타는 조기 반환으로 구현(단위 테스트로
  "repository.save 호출 안 됨" 확인). 재수신 판별 60초 창은 단위 테스트로 확인.
- `docs/notification-ingest-mapping.md`가 §2 표 그대로 생성됨.
- **하지 않은 것**: 실제 폰(단축어/MacroDroid)에서 끝까지 보내보는 수동 확인, 실제 서버 기동 후
  브라우저로 화면 조작 확인 — 둘 다 이번 단계가 push·배포를 금지해 이 브랜치를 실제로 띄울 수 없었기
  때문(원안 §0-5). 배포 이후 §5(사용자 확인)에서 진행한다.
