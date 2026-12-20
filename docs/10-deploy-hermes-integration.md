# 10 — 배포 · Hermes/MCP 연동 · 텔레그램 설계 (SSOT)

> 기존 `stock-account-v2` 스택에 **가계부+일정을 Family OS 로 대체**하고, 운영 중 Hermes(텔레그램 봇)에 신규 연동을 붙이는 배포·통합 설계.
> 기준: 실측(stock-account-v2 compose, mcp-server 소스, ~/.hermes Hermes 설정) + docs 08(외부연동)·09(인프라).
> 확정 결정: 가계부+일정 → Family OS 대체 / **데이터 이관 없음(fresh)** / **전용 MCP 분리** / **구성원별 귀속(모드 B)** / 별도 compose + stock-network-v2 공유 / 봇 일정 생성·수정까지 / 인프라(mysql·nginx·Cloudflare) 재사용.

---

## 1. 현행 운영 환경 (실측)

`stock-account-v2/docker-compose.yml` (네트워크 `stock-network-v2`, bridge):

| 컨테이너 | 역할 | 처리 |
|----------|------|------|
| mysql-server-v2 (mysql:8.0) | DB (stockdb_v2) | **재사용** — family_os 스키마 추가 |
| stock-app-v2 | 주식+가계부 백엔드 (내부 8080, /mcp 보유) | 주식 유지, 가계부 도구 비활성 |
| stock-invest-ui-v2 | 주식 프론트 | 유지 |
| stock-ledger-ui-v2 | 가계부 프론트 | **Family OS web 로 대체** |
| schedule-service (8085) | 일정 서비스 | **폐기** (일정→Family OS) |
| mcp-server (8086→8083) | MCP 게이트웨이 | 주식 전용으로 축소 |
| stock-nginx-v2 (80) | 리버스 프록시 (`/Volumes/ServerData/config/nginx-v2.conf`) | **재사용** — 가계부 도메인 라우팅 교체 |

- 사진/DB 볼륨 관례: `/Volumes/ServerData/docker/...`. config: `/Volumes/ServerData/config/`.
- Cloudflare: 도메인 `*.saristock.com`. 가계부 도메인 = `ledger.saristock.com`. (cloudflared 컨테이너 없음 — 오리진=nginx)

### Hermes (실측: `~/.hermes`)
- **별도 외부 봇** — `hermes-agent`(Python, launchd). 프로필별 게이트웨이: default/ledger/schedule (`--profile`, 프로필별 HERMES_HOME·텔레그램 봇·MCP 설정).
- MCP 연결: `mcp_servers.<name>.url: http://host:port/mcp` = **Streamable HTTP**. 다중 서버 + 서버별 `tools.include` 화이트리스트 지원. 헤더는 **`${ENV_VAR}` 치환만**(동적 발신자 주입 불가).
- 현재 ledger 프로필 → `:8082`(stock-app-v2), schedule 프로필 → `:8086`(mcp-server).
- stock-app-v2 `/mcp` 는 **단일 고정 사용자**(SARI_USER_NO=2, JWT 없음, Tailscale 신뢰망).
- 교체 대상 도구: 가계부 `add_ledger`/`get_recent_ledger`/`analyze_spending_with_claude`(stock-app-v2), 일정 `schedule_*`(mcp-server→schedule-service). **주식 도구는 유지.**

---

## 2. 목표 아키텍처

```
[텔레그램] → [Hermes Agent] (구성원별 프로필+봇) ←→ Claude (Anthropic)
       │ Tailscale 신뢰망 / MCP 다중 등록
       ├─ MCP#1 → 기존 mcp-server(:8086) → stock-app-v2  (주식 전용, 거의 그대로)
       └─ MCP#2 → ★ family-os-mcp(:8088)  [헤더 X-Telegram-User-Id = 멤버 고정]
                       │ REST + X-Service-Token + telegramUserId
                       ▼  stock-network-v2 (docker)
[Cloudflare ledger.saristock.com] → [stock-nginx-v2]
       ├─ /api/  → [family-os-api:8080] ─ [mysql-server-v2: family_os DB]
       └─ /      → [family-os-web:80 (expo static)]
```
신뢰 경계 3겹: Hermes→MCP = **Tailscale** / family-os-mcp→family-os-api = **X-Service-Token** / api↔db = **docker network**.

신규 컨테이너 3개: **family-os-api · family-os-web · family-os-mcp** (별도 compose, stock-network-v2 external 공유).

---

## 3. MCP 토폴로지 — 전용 분리 (결정)

기존 mcp-server(`com.hermes.mcp`)는 주식 도메인에 결합. Family OS는 별도 제품·레포·배포 수명주기 → **전용 `family-os-mcp` 분리**.
- 관심사/소유/버전 분리, 장애 격리, Cloud-Portable, 기존 stock 거의 무수정.
- Hermes가 MCP 다중 등록을 지원하므로 분리 단점 없음.
- 스택: **공식 MCP SDK (TypeScript), Streamable HTTP `/mcp`**. (기존 게이트웨이와 전송 호환)

family-os-mcp 도구(Family OS REST 매핑, **C-4(2026-12-15) 이후 경로** — `/integrations/telegram/**`는
`/integrations/agent/**`로 이름이 바뀌었다. 도구 이름·스키마 자체는 그대로다):
| 도구 | → family-os-api |
|------|------|
| `ledger_add` | POST `/integrations/agent/transactions` |
| `ledger_lookup` (2026-12 가계부 재설계 S1 추가) | GET `/integrations/agent/ledger-lookup` — 계좌·카테고리 조회(입력 없음). 거래 등록 전 "계좌 이름 → accountId" 매핑에 사용, accountId 추측(1,2,3…) 금지. `ledger_add` 등록보다 **먼저** 호출 |
| `ledger_stats`(2026-12 S4-H로 `basis`·`memberId` 입력 추가 — 생략 시 앱과 같은 사용자 설정 기준, `"ALL"`은 우리 집 전체) | GET `/integrations/agent/query` |
| `timeline_get` | GET `/integrations/agent/timeline` |
| `schedule_list` | GET `/integrations/agent/schedules` |
| `schedule_create/update/delete` | POST/PUT/DELETE `/integrations/agent/schedules` ✅ 구현됨(AgentScheduleController/Service) |
| `now_kst`(2026-12 HF-1 추가, 입력 없음) | family-os-api 호출 없음 — MCP가 자체 계산. 지금 한국 시각·날짜·요일·내일·어제를 반환. "오늘/내일/어제/이번 주/요일" 계산 전에 항상 먼저 부르도록 스킬이 안내 |

요청마다 헤더 `X-Agent-Token` 필수(없거나 틀리면 401 fail-closed) — 토큰→Person 환원은
`AgentActorResolver`가 처리. 아웃바운드 `X-Service-Token`. (C-4 이전에는 `X-Telegram-User-Id` →
`telegramUserId` 주입 방식이었다 — §4·§11 참고.)

### 시각 규칙(2026-12 HF-1 — architecture/40)
비서(Hermes)가 보내는/받는 시각은 전부 **한국 시각(KST, 서머타임 없음)**으로 MCP가 직접 정규화한다 —
모델이 시간대 계산을 하지 않는다(이전엔 모델이 직접 UTC 변환을 하다가 09:00/19:00으로 잘못 들어가는
버그가 있었다).
- 입력(`ledger_add.occurredAt`, `ledger_search`·`ledger_stats`·`schedule_list`의 `from`/`to`,
  `schedule_create`·`schedule_update`의 `startedAt`/`endedAt`): 오프셋 없는 `YYYY-MM-DDTHH:mm`은
  한국 시각으로 해석해 MCP가 UTC로 바꾼다. `Z`나 `±HH:MM`이 붙어 있으면 **도구 오류로 거절**한다(HF-1b,
  2026-12-17 — 오래된 세션이 옛 습관대로 `Z`를 붙여 보내는 것까지 막는다. MCP를 부르는 쪽은 Hermes
  모델뿐이라 호환해야 할 다른 호출자가 없다). 달력에 없는 값(13월·40일 등)도 같은 오류.
- `ledger_add.occurredAt`은 선택 입력 — 생략하면 지금 시각, `YYYY-MM-DD`(날짜만)이면 그 날짜 + 지금의
  한국 시:분.
- 응답: 모든 도구 응답의 `...Z` 시각은 MCP가 같은 순간의 `+09:00` 표기로 바꿔서 돌려준다(정보 손실 없음,
  날짜·금액·id는 그대로).
- 시간대는 환경 변수 `FAMILYOS_TIMEZONE_OFFSET`(기본 `+09:00`)로 둔다 — compose는 바꾸지 않는다.
- 구현: `mcp/src/time.ts`(고정 오프셋 산술, 새 패키지 없음). 백엔드·DB는 그대로(백엔드는 항상 UTC
  `...Z`만 받는다).

---

## 4. 구성원별 귀속 (모드 B) — ⚠️ **폐기됨(C-4, 2026-12-15)**

> 이 절은 텔레그램 정적 헤더(`X-Telegram-User-Id`) 기반 귀속 방식의 **역사적 기록**이다. C-4로
> `telegram_person_map`·연결 화면·이 헤더 경로가 모두 제거되고, §11의 `X-Agent-Token` 방식(사람마다
> Hermes 프로필 + 고정 토큰)으로 완전히 대체됐다. ledger 프로필도 이제 자신의 `fos-p{personId}`
> 프로필과 동일한 토큰을 쓴다(§11.5). 아래 내용은 더 이상 유효하지 않다 — 새 구성원 연결은 §11.4
> (C-0 호스트 준비)를 따른다.

목표: 텔레그램 발신자마다 본인 Person 으로 기록·visibility 분리.

제약: Hermes는 메시지별 발신자 id를 MCP 헤더에 **동적 주입 불가**(env 치환만).
→ 결정: **구성원별 프로필+봇 (정적 헤더)**.
- 멤버마다 Hermes 프로필 1개 + 전용 텔레그램 봇.
- 프로필 `.env` 에 멤버 텔레그램 id 보관 → mcp_servers `headers: X-Telegram-User-Id: "${FAMILYOS_TG_UID}"`.
- family-os-mcp 가 그 값을 telegramUserId 로 family-os-api 에 전달. Hermes 코어 무수정.
- 멤버는 앱 텔레그램 연결 UI(구현됨) 또는 `POST /me/telegram` 로 본인 id 1회 등록(telegram_person_map). 미매핑 id → 404.

Hermes 멤버 프로필 `mcp_servers` 예:
```yaml
mcp_servers:
  family-os:
    url: http://localhost:8088/mcp
    enabled: true
    headers:
      X-Telegram-User-Id: "${FAMILYOS_TG_UID}"   # 프로필 .env
    tools:
      include: [ledger_add, ledger_lookup, ledger_stats, timeline_get, schedule_list, schedule_create, schedule_update, schedule_delete]
```

---

## 5. 인프라 (별도 compose + stock-network-v2 공유)

- **MySQL**: mysql-server-v2 에 `family_os` DB + 전용 user(`family_os`, family_os.* 한정). Flyway(V1__init.sql)가 테이블 생성, `ddl-auto=validate`.
- **네트워크**: `stock-network-v2` (external). family-os-api↔mysql, nginx↔api/web, family-os-mcp↔api 모두 컨테이너명 resolve.
- **nginx**: 서버 `nginx-v2.conf` 가계부 도메인 server 블록 upstream → `/api/`=family-os-api:8080, `/`=family-os-web:80. (`deploy/nginx-family-os.conf` 참고). 롤백=원복+reload. Cloudflare 무변경.
- **포트**: family-os-api 내부 8080(nginx 라우팅) / family-os-mcp 호스트 8088→컨테이너 3000(Hermes 접근, Tailscale).
- **볼륨**: 사진 `/Volumes/ServerData/docker/family-os/photos:/data/photos`(`STORAGE_LOCAL_ROOT=/data/photos`).
- **헬스체크**: actuator 미포함 → TCP/HTTP 단순 체크(또는 actuator 추가는 선택).
- 도메인: `ledger.saristock.com`. 프론트 빌드 시 `EXPO_PUBLIC_API_BASE_URL=https://ledger.saristock.com/api/v1` 주입.

---

## 6. 본 레포 신규 파일 (생성 완료)
```
daily_record/
├── .env.example / .gitignore
├── docker-compose.yml                 (별도 compose, external network)
├── backend/Dockerfile, .dockerignore  (멀티스테이지 bootJar)
├── frontend/Dockerfile, nginx.conf    (expo export static → nginx)
├── mcp/                               (family-os-mcp, 공식 SDK/TS/Streamable HTTP)
│   ├── package.json, tsconfig.json, Dockerfile, .dockerignore
│   └── src/server.ts
├── scripts/family-os-init.sql         (family_os DB/계정)
├── scripts/provision-member.sh        (구성원 자동 프로비저닝)
└── deploy/nginx-family-os.conf, README.md
```
> 실제 `.env`(시크릿)는 커밋 금지(.gitignore). DB 비번은 init.sql 에 박지 않고 .env 에서 주입.

---

## 7. 구현 순서 (10 Phase, 무중단 원칙)
기존 stock 시스템은 Phase 9 전까지 영향 0. 가계부 사용자 전환은 Phase 5(도메인 컷오버) 1회(롤백 즉시).

1. family_os DB/계정 (mysql-server-v2)
2. family-os-api 컨테이너 기동(격리) → Flyway·부트스트랩·로그인 스모크
3. **(백엔드 신규)** 텔레그램 일정 쓰기 엔드포인트(POST/PUT/DELETE `/integrations/telegram/schedules`)
4. family-os-web 빌드
5. **nginx 가계부 도메인 컷오버** (롤백=원복+reload)
6. family-os-mcp 구현·기동(Streamable HTTP, 헤더→telegramUserId, fail-closed)
7. 구성원 telegram_person_map 등록
8. Hermes 멤버 프로필 연결(`provision-member.sh`) + 구성원별 귀속 검증
9. stock 측 정리(가계부/일정 도구 비활성, schedule-service·ledger UI 폐기)
10. (나중) 구글 캘린더 — 폴링부터, 푸시는 공개 URL 갖춘 뒤

의존성: 1→2→(3,4)→5 / 3→6→8 / 7→8 / 8→9 / 10 독립.

---

## 8. 구성원 자동 프로비저닝

봇 생성(BotFather)은 자동화 불가(공개 API 없음) → **봇만 수동, 나머지 자동**.
`scripts/provision-member.sh <member_key> <bot_token> <tg_user_id> <login_id> <password>`:
1. `~/.hermes/profiles/member-template` 복제 → `profiles/<member>` (모델 자격·mcp_servers 구조 상속)
2. `.env` 작성(TELEGRAM_BOT_TOKEN, FAMILYOS_TG_UID)
3. launchd plist 생성 + `launchctl bootstrap` (게이트웨이 기동)
4. 멤버 자격 로그인 → `POST /me/telegram` 매핑

호스트(Mac Mini) 실행 필수(컨테이너는 호스트 launchctl 접근 불가). 사전: `member-template` 프로필 1회 정비.

---

## 9. 후속/미완
- ✅ Hermes 스킬 — 계좌 공유(grant) 반영(2026-12 가계부 재설계 S3, architecture/25 §3.6, **적용·게이트웨이 재기동 완료**):
  `~/.hermes/shared-skills/family-os/SKILL.md`, `~/.hermes/profiles/ledger/skills/productivity/family-os/SKILL.md`
  두 사본에 동일하게 적용(백업: `SKILL.md.bak-20261208`).
  - "Account & Category Discovery" 절에 8번 추가: 배우자/다른 구성원 소유 계좌로 **수입**을 기록하거나 그 계좌에서
    **이체 출금**을 시도하면 `ACCOUNT_NOT_USABLE`이 된다("지출 허용" grant는 지출만 허용) — 이 오류를 보면 계좌를
    바꾸지 말고 "본인 계좌로 기록할지" 사용자에게 묻는다.
  - 같은 절에 "Account relation" 설명 추가: `ledger_lookup` 계좌 목록의 `relation: "GRANTEE"`는 공유받은 계좌(과거
    `LEGACY_SHARED`가 폐지되고 이 값으로 대체됨) — 한국어로 "공유받은 계좌"라고 부르고 "배우자 계좌"라고 부르지 않는다.
  - `ledger_search` API 계약에 마스킹 행 안내 추가: 결과에 `masked: true` 행이 섞이면 금액·날짜 외 아무 정보도 없으므로
    합산·추측하지 말고 "비공개 거래 N건"으로만 말한다.
  - 적용 뒤 fos-p1, fos-p2, ledger 게이트웨이 3개를 `launchctl kickstart -k`로 재기동, 각각 `MCP: registered 7 tool(s)`
    로그로 재등록 확인.
- ⏳ Hermes 스킬 — 계좌·카테고리 매핑 절차 교체(2026-12 가계부 재설계 S1, **diff 작성 완료·적용 전**):
  `~/.hermes/profiles/ledger/skills/productivity/family-os/SKILL.md`
  "Account & Category Discovery" 절. accountId 1, 2, 3… 추측 탐색(기존 "trying accountId 1, 2, 3...")을
  **제거**하고 `ledger_lookup` 호출 후 계좌명으로 매칭하도록 교체 — 매칭 대상은 거래 유형별
  `usable.{expense,income,transferSource,transferTarget}.ok`가 `true`인 계좌만. 매칭 결과는 사용자 메모리에
  저장(예: `계좌 매핑: 신한→3`)해 다음부터 재사용. `ledger_add`가 422 `details.reason = "ACCOUNT_NOT_USABLE"`을
  돌려주면 저장된 매핑이 stale 하거나 본인 계좌가 아니라는 뜻 — 매핑을 버리고 `ledger_lookup`로 재확인한 뒤
  **사람 확인 없이 계좌를 바꿔 재시도하지 않는다**(잘못된 계좌 기록 방지). 카테고리도 `ledger_lookup`의
  `categories`에서 `type`이 거래 유형과 같은 것 중 이름 유사도로 추론, 모호하면 `categoryId` 생략(허용).
  스킬 파일 수정은 백업(`SKILL.md.bak-YYYYMMDD`) 후 diff 승인을 받아 적용하고, `~/.hermes`의 `sessions/`·
  메모리 파일은 열지 않는다.
- **Phase 3 백엔드 일정 쓰기 엔드포인트** — ✅ 구현 완료(추가 파일만, 기존 무수정): `TelegramScheduleController`(POST/PUT/DELETE `/integrations/telegram/schedules`) + `TelegramScheduleService`(actingAs 패턴) + DTO 2종. 검증은 기존 `ScheduleService` 가 그대로 적용(family 격리·alive 422·VisibilityGuard 404·종일/시점 이원화). 컴파일 확인됨. (권한/격리 테스트 추가는 후속)
- ✅ stock 측 정리(D4) 완료 — **stock 소스/컨테이너 무수정**으로 수행(rebuild 회피):
  - 가계부 도구 비활성: stock-app-v2 `@Component` 대신 **Hermes default 프로필 `tools.include` 에서 가계부 6종 제외**(stock-account 12 selected). stock-app-v2 `/mcp` 자체는 그대로 두되 LLM 에 미노출.
  - schedule Hermes 프로필 폐기(launchctl bootout, plist/프로필 보존이름변경).
  - 잉여 컨테이너 폐기: schedule-service · mcp-server(8086, 사용처 없음) · ledger-app-v2 · (구)stock-ledger-ui → `restart=no`+stop, stock compose 에서 서비스 제거(백업).
  - nginx stock 블록 `/ledger/`·`ledger-app-v2` upstream 제거(백업, restart).
  - 롤백: 각 백업(.bak.familyos-*) 복원 + 컨테이너 재기동.
- 구글 캘린더(docs 08): 폴링 우선, 푸시 webhook 은 공개 URL·Cloudflare 예외 후.

### 구글 캘린더 설정 (컨테이너 — 실서비스 시 필수)
컨테이너 `.env` 에 `GOOGLE_*` 누락 시: sync → **"토큰 복호화 실패"**(빈 `GOOGLE_TOKEN_ENC_KEY`), connect → OAuth URL 생성 불가(빈 `GOOGLE_CLIENT_ID`).
필요 값: `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GOOGLE_TOKEN_ENC_KEY`(Base64 32B), `GOOGLE_REDIRECT_URI=https://ledger.saristock.com/api/v1/integrations/google/callback`.
- ★ `GOOGLE_REDIRECT_URI` 는 **Google Cloud Console > 사용자 인증 정보 > OAuth 클라이언트 > "승인된 리디렉션 URI"** 에 **전체 URL(https+경로) 그대로** 등록해야 함. 안 하면 `redirect_uri_mismatch`(400).
- ⚠️ consent 화면의 **"승인된 도메인"** 칸은 `saristock.com` 만(스키마/경로 금지) — 리디렉션 URI 칸과 혼동 주의.
- 연동 해제 시 `refresh_token_enc=NULL` → 재연결 필요. 재연결 후 폴링(15분)·수동 sync 정상.

## 10. 보안/시크릿
- `.env` 커밋 금지(.gitignore). 시크릿 `openssl rand -hex 32`. JWT 2종/STORAGE_URL_SECRET/서비스토큰/DB비번 = 기계 생성.
- `HERMES_SERVICE_TOKEN` == `FAMILYOS_SERVICE_TOKEN`(api↔mcp 동일). family-os-mcp 는 X-Agent-Token
  없으면 401(C-4 — 텔레그램 폴백 제거, §11.1).
- 부트스트랩 비번은 첫 로그인용 — 초기값 사용 후 변경 권장.

---

## 11. 구성원별 직접 연결(C트랙, 2026-12) — architecture/23

텔레그램(§4의 모드 B)을 거치지 않고 **앱 ↔ 사람별 Hermes 프로필을 직접** 연결한다(구성원별 프로필
자체는 유지, 텔레그램만 뺀다). 텔레그램 경로(§3~9)는 C-4까지 그대로 둔다 — 두 경로는 병행된다.

```
앱(채팅 화면/StandBy) ─JWT→ family-os-api /me/assistant/* ─(agent.base-url, Bearer api-key)→
Hermes 프로필 fos-p{personId}(호스트, api_server 켬, 텔레그램 없음)
  └ MCP 호출 시 헤더 X-Agent-Token(.env 값) → family-os-mcp(127.0.0.1:8088, LAN 차단) → family-os-api
    /integrations/telegram/** (경로명은 C-4 전까지 유지) — 토큰으로 신원 결정, telegramUserId 는 무시
```

### 11.1 신원 — X-Agent-Token (C-4 이후: **유일한** 경로)
- `family-os-api`: `familyos.assistant.agents[]`(.env `FAMILYOS_ASSISTANT_AGENTS_{N}_PERSON_ID/BASE_URL/API_KEY/MCP_TOKEN`).
  `AgentIdentityResolver`가 상수시간 비교로 토큰→Person 환원, 중복 토큰/존재하지 않는 person-id 항목은
  경고 로그 후 무시(기동은 막지 않음). `/integrations/agent/**`(C-4 전 경로명은 `/integrations/telegram/**`)
  요청은 `X-Agent-Token`이 **반드시** 있어야 한다 — 없으면 401(폴백 없음, §3.1). 서비스 토큰
  (`X-Service-Token`)은 그대로 먼저 필수. (C-4 전에는 헤더가 없을 때 `telegramUserId` 경로로 폴백했으나,
  그 경로와 `telegram_person_map` 테이블·연결 화면이 C-4로 모두 제거됐다.)
- `family-os-mcp`: `POST /mcp`가 `X-Agent-Token`을 요구(없으면 401). `X-Telegram-User-Id` 폴백은 C-4로
  제거— 토큰 외 인자 없이 헤더만 전달.
- `docker-compose.yml`의 `family-os-mcp` 포트를 `127.0.0.1:8088:3000`으로 좁혔다(§3 발견 C2 — 인증 없는
  MCP가 LAN/Tailscale 전체에 열려 있던 문제). Hermes는 같은 호스트라 영향 없음.

### 11.2 채팅 API — `/api/v1/me/assistant/*`(JWT)
`assistant_conversation`/`assistant_message`(V6, soft delete 없음 — 삭제 API 자체가 없음). 메시지는
**본인만** 조회(부모 권한도 예외 없음 — 모든 조회에 `person_id = 로그인 사람`). `/chat`은 Spring
`SseEmitter` + JDK `HttpClient`(`BodyHandlers.ofLines()`)로 Hermes `POST {base-url}/v1/chat/completions`
(stream)를 중계한다. 세션 이어 말하기는 `X-Hermes-Session-Id`(응답 헤더 → 대화에 저장 → 다음 요청에
재전송). nginx/Cloudflare 버퍼링·유휴 끊김 대응: 응답 헤더 `X-Accel-Buffering: no` + 15초 `: ping`
하트비트(nginx 설정 자체는 안 바꿈). 5분 타임아웃·앱 연결 끊김 시 Hermes 쪽 요청을 취소하고 그때까지
모은 텍스트를 ERROR/INTERRUPTED로 저장. 사람별 동시 1건(메모리 내 잠금, 409 `ASSISTANT_BUSY`).
설정 없는 사람은 409 `ASSISTANT_NOT_CONFIGURED`.

### 11.3 프론트 — 채팅 화면
`app/assistant.tsx`(탭 밖 Stack, "Hermes 비서") — 아바타 메뉴에 `available`일 때만 노출. 스트리밍
클라이언트 `lib/sse.ts`는 `fetch`+`ReadableStream`(axios는 스트리밍 미지원) — **웹 전용**(네이티브는
N-7). StandBy `HermesChatWidget`은 `available`이면 앱 채팅 경로(폴링 없음), 아니면 "아직 비서가
연결되지 않았어요" 안내만 보인다 — 텔레그램 발신/수신 폴링 경로는 C-4로 완전히 제거됐다.
`useHermesChatWidget` 훅이 분기를 책임지고 위젯 겉모양은 그대로다.

### 11.4 C-0 — 호스트 준비(사람마다 반복)
1. 비밀값 2개(`openssl rand -hex 32`): `API_KEY_{pid}`, `AGENT_TOKEN_{pid}`.
2. `hermes profile create fos-p{pid} --clone-from ledger`(= `--clone` 원본 ledger).
3. 새 프로필 `.env`: `TELEGRAM_BOT_TOKEN`/`TELEGRAM_ALLOWED_USERS`/`TELEGRAM_HOME_CHANNEL` 삭제,
   `API_SERVER_ENABLED=true`/`API_SERVER_HOST=127.0.0.1`/`API_SERVER_PORT={port}`/`API_SERVER_KEY`/
   `API_SERVER_MODEL_NAME=hermes-agent`/`FAMILYOS_AGENT_TOKEN` 추가.
4. `config.yaml`의 `mcp_servers.family-os.headers`를 `X-Agent-Token: "${FAMILYOS_AGENT_TOKEN}"`로.
5. `family-os` 스킬은 `~/.hermes/shared-skills/family-os/`로 한 벌 공유(각 프로필의 clone 복사본은
   삭제, `skills.external_dirs`에 등록). SKILL.md의 텔레그램 전용 서술만 일반화.
6. cron은 비움(08:00 알림 중복 방지 — 사람별 알림은 C-4에서 정함).
7. `ai.hermes.gateway-fos-p{pid}.plist`(ledger plist 복제, 프로필명/로그경로만 교체) → `launchctl
   bootstrap gui/<uid>`.
8. 확인: 호스트 `curl http://127.0.0.1:{port}/health`(200), 컨테이너에서 `curl
   http://host.docker.internal:{port}/health`(Docker Desktop은 127.0.0.1 바인딩 호스트 포트에도
   도달 — 실측 확인됨, `API_SERVER_HOST=0.0.0.0` 폴백 불필요).
9. 루트 `.env`에 `FAMILYOS_ASSISTANT_AGENTS_{N}_PERSON_ID/BASE_URL/API_KEY/MCP_TOKEN` 추가(같은 값을
   Hermes 프로필 `.env`와 맞춤 — 값은 노출하지 않고 해시 비교 등으로 동등성만 확인).

운영 비용: 사람당 게이트웨이 1개 추가(≈165MB). `ANTHROPIC_API_KEY`는 clone 으로 그대로 공유.

### 11.5 C-4(완료, 2026-12-15) — 텔레그램 제거
직접 연결(§11.1~11.4) 1주 병행 확인 후 시행. 완료된 변경:
- `ledger` Hermes 프로필이 자신만의 고정 텔레그램 id 대신, **같은 사람의 `fos-p{personId}` 프로필과
  동일한 `FAMILYOS_AGENT_TOKEN`** 을 쓰도록 전환(호스트 `~/.hermes/profiles/ledger/.env`·`config.yaml`
  수정, 값 자체는 어디에도 출력하지 않고 동등성만 확인). `ledger` 전용 스킬 사본은 삭제하지 않고
  `skills-backup-20261215/`로 이동, `~/.hermes/shared-skills/family-os/` 공유 사본 하나만 쓰도록 통합.
- 백엔드: `/integrations/telegram/**` → `/integrations/agent/**`, 패키지 `integration.telegram` →
  `integration.agent`, `Telegram*` 클래스 → `Agent*`(예: `TelegramController`→`AgentApiController`).
  `telegram_person_map` 테이블 의존 코드·`TelegramSenderService`·`/me/telegram` 연결 엔드포인트 전부
  제거. `X-Agent-Token` 없으면 401(폴백 없음, §3.1·§11.1). `AgentActorResolver`는 생성자에
  `HttpServletRequest`를 받지 않고 `RequestContextHolder`로 요청마다 조회(O6 — `webEnvironment=NONE`
  통합 테스트에서도 빈 안정적으로 생성되게 함).
- MCP: `X-Telegram-User-Id` 폴백·`telegramUserId` 인자 주입 완전 제거. `ledger_lookup`/`ledger_search`를
  Hermes 프로필 3개(`ledger`/`fos-p1`/`fos-p2`) 모두의 `tools.include`에 추가(원래 `ledger`에만 없었음).
- 프론트: 텔레그램 발신/수신 폴링 위젯·연결 화면(`app/integrations.tsx`의 텔레그램 절)·관련 훅/스토어
  필드 제거. StandBy 위젯은 `available=false`면 안내 한 줄만 보임(§11.3). 비서로 만든 거래 내역 문구는
  "텔레그램으로 입력" → "비서로 입력"(T14 — 텔레그램 봇과 앱 채팅이 같은 Hermes 경로라 서버가 둘을
  구분 못 함. 서버 enum 값 자체는 안 바뀜).
- `docker-compose.yml`에서 `family-os-telegram-sender` 서비스 블록 제거(`telegram-sender/` 디렉터리
  자체는 보존).
- 배포 순서는 `README.md`(deploy/) 참고 — 호스트(C-4.0) → 컨테이너 3개 재빌드 → `--remove-orphans` →
  게이트웨이 3개 재기동 → 각 9 tools 로그 확인.

## 12. N-4c 텔레그램 은퇴 메모 (2026-12-20, architecture/47)

C-4가 봇 토큰·`telegram_person_map`·연결 화면 등 "텔레그램 전용 입력 경로"를 걷어낸 뒤에도, `ledger`
Hermes 프로필과 그 게이트웨이(텔레그램 발신·cron 알림)는 N-4a 웹 푸시가 같은 내용(08:00 오늘 일정)을
대신할 때까지 남아 있었다. N-4a 확인 후 이 단계에서 정리:

- 호스트: `ledger` 게이트웨이(launchd `ai.hermes.gateway-ledger`) 중지·plist
  `.disabled-20261220`, cron job `2a880d5c60b8` pause, 워치독(`check_gateway.sh`) 대상에서 ledger
  제거(`default`만), `~/start_hermes.sh`의 ledger tmux 블록 삭제, 프로필/래퍼는 삭제가 아니라
  `*.retired-20261220`으로 보관(§1.1의 `schedule` 은퇴 선례와 같은 방식).
- 리포: `telegram-sender/` 디렉터리 전체 삭제(C-4에서 compose 구성에서는 이미 빠져 있었음),
  `telegram_person_map` 테이블 `DROP`(V16). `fos-p1`/`fos-p2` 두 게이트웨이와 프론트 비서 탭/대화
  경로는 영향 없음.
- 레거시 오버로드 3개(`TransactionRequest` 13-arg, `TimelineService.timeline` 3-arg,
  `TransactionStatisticsService.statistics` 3-arg)는 **코드는 그대로 유지** — 실제 호출자가
  `TelegramService`가 아니라 에이전트 경로(`AgentApiService`)·`DailyBriefJob`·레거시 테스트임을
  설명하도록 주석만 고쳤다.
