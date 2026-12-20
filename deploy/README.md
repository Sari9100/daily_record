# Family OS — 배포 / Hermes 연동 운영 가이드 (초안)

> 기존 stock-account-v2 스택에 **가계부+일정을 Family OS 로 대체**하는 배포.
> 상세 설계는 작업 중 산출물(scratchpad)의 다음 문서 참조 → 최종 확정 시 `docs/` 로 이관 예정:
> deploy-integration-plan.md / implementation-order.md / phase-drafts.md / member-provisioning.md / readiness.md

## 구성 요약
- 신규 컨테이너 3개: `family-os-api`(Spring Boot), `family-os-web`(Expo web static), `family-os-mcp`(MCP, Streamable HTTP)
- 재사용: `mysql-server-v2`(family_os 스키마), `stock-nginx-v2`(가계부 도메인 라우팅 교체), Cloudflare(무변경)
- 네트워크: 기존 `stock-network-v2`(external) 공유
- MCP 토폴로지: 전용 `family-os-mcp` 분리. Hermes 는 사람마다 프로필(`fos-p{personId}`)을
  두고 고정 헤더 `X-Agent-Token` 로 귀속한다(C-4, 2026-12-15 — 옛 `X-Telegram-User-Id` 정적 헤더 방식은
  제거됨, `telegram-sender` 컨테이너도 내림). 텔레그램 전용 `ledger` 프로필·게이트웨이는 N-4c
  (2026-12-20, architecture/47)에서 은퇴했다 — 두 게이트웨이 `fos-p1`/`fos-p2`만 남는다.

## 배포 순서 (요약 — implementation-order.md 의 10 Phase)
1. family_os DB/계정 생성 (mysql-server-v2) — 비번은 .env 에서 주입:
   `set -a; . ./.env; set +a; sed "s/__DB_PASSWORD__/$DB_PASSWORD/" scripts/family-os-init.sql | docker exec -i mysql-server-v2 mysql -uroot -p<ROOT_PW>`
2. `cp .env.example .env` 후 값 채우기 → `docker compose up -d family-os-api` (Flyway 마이그레이션·부트스트랩 시드)
3. (백엔드) 텔레그램 일정 쓰기 엔드포인트 추가 — Phase 3, 별도 구현
4. `docker compose up -d family-os-web` (Expo web)
5. 서버 `nginx-v2.conf` 가계부 도메인 → family-os 로 교체(`deploy/nginx-family-os.conf` 참고) → reload
6. `docker compose up -d family-os-mcp` (호스트 localhost:8088 노출, Tailscale 로 Hermes 접근)
7. 구성원 텔레그램 매핑 + Hermes 프로필: `scripts/provision-member.sh`
8. Hermes 멤버 프로필 동작 확인(구성원별 귀속)
9. stock 측 정리: 가계부/일정 도구 비활성, schedule-service·ledger UI 폐기

## 포트
- family-os-api: 내부 8080 (nginx 라우팅; 디버그 시 8087 노출)
- family-os-mcp: 호스트 8088 → 컨테이너 3000 (Hermes 접근)

## 재빌드 (커밋 해시 라벨링 포함)

```bash
GIT_COMMIT=$(git rev-parse HEAD) docker compose build family-os-api family-os-web
docker compose up -d family-os-api family-os-web
```

확인: `docker inspect --format '{{index .Config.Labels "org.opencontainers.image.revision"}}' family-os-api`

## 환경 설정 — .env 2 컨텍스트 (혼동 주의)

이 레포에는 **목적이 다른 .env 가 둘** 있다. 섞지 말 것.

| 파일 | 용도 | 실행 | DB 접속 | API base |
|------|------|------|---------|----------|
| **루트 `.env`** (← `.env.example`) | **docker-compose 배포** | `docker compose up` | `DB_HOST=mysql-server-v2:3306` (컨테이너명) | 도메인 `https://ledger.saristock.com/api/v1` |
| **`backend/.env`** (← `backend/.env.example`) | **로컬 dev** | `./gradlew bootRun` | `localhost:3308` (호스트 노출 포트) | `localhost:8080` |

- 컨테이너 내부에선 MySQL 을 **컨테이너명(mysql-server-v2)·내부포트(3306)** 로, 호스트 dev 에선 **localhost·노출포트(3308)** 로 접근한다(같은 DB, 경로만 다름).
- 두 .env 모두 **커밋 금지**(.gitignore). 시크릿(JWT·STORAGE·서비스토큰)은 컨텍스트별로 따로 둔다.
- `family-os-mcp` 는 컨테이너 내부에서 `FAMILYOS_API_BASE_URL=http://family-os-api:8080/api/v1` 로 api 를 부른다(루트 .env / compose). 로컬 dev 로 MCP 를 띄워 검증할 땐 `FAMILYOS_API_BASE_URL=http://localhost:8080/api/v1`.

## 주의
- `.env` 는 커밋 금지(.gitignore 처리). 시크릿은 `openssl rand -hex 32`.
- `HERMES_SERVICE_TOKEN` == `FAMILYOS_SERVICE_TOKEN` (api ↔ mcp 동일값).
- 일정 쓰기(schedule_create/update/delete)는 백엔드 Phase 3 엔드포인트 추가 후 동작.
- (C-4 → N-4c에서 삭제) `family-os-telegram-sender` 컨테이너는 C-4에서 compose 구성에서 빠졌고,
  `telegram-sender/` 소스 디렉터리 자체는 N-4c(2026-12-20, architecture/47)에서 삭제됐다. 루트
  `.env`의 sender 전용 키(`TELEGRAM_API_ID`/`TELEGRAM_API_HASH`/`TELEGRAM_SESSION_STRING`/
  `TELEGRAM_SENDER_SERVICE_TOKEN`/`TELEGRAM_SENDER_OWNER_PERSON_ID`/`HERMES_BOT_USERNAME`)와 MTProto
  세션 파일은 더 이상 쓰이지 않는다 — 지우는 건 값을 다루는 사람이 직접(이 문서·커밋 어디에도 값은
  남기지 않는다).

## 재배포 순서 (C-4 이후 — B1 재발 방지, architecture/24 §8)
> N-4c(2026-12-20)에서 `ledger` 게이트웨이가 은퇴해, 아래 "세 게이트웨이"는 현재
> 두 게이트웨이 `fos-p1`/`fos-p2`로 줄었다(이 절은 C-4 당시 기록이라 그대로 둔다).
1. C-4.0(호스트, `~/.hermes` 프로필 설정) 완료 → `agent.log`에서 세 게이트웨이(`ledger`/`fos-p1`/
   `fos-p2`) 모두 "9 tools" 등록 확인.
2. (사용자 승인 후) `GIT_COMMIT=$(git rev-parse HEAD) docker compose build family-os-api family-os-mcp family-os-web`
   → `docker compose up -d --remove-orphans family-os-api family-os-mcp family-os-web`
   (`--remove-orphans`가 `family-os-telegram-sender`를 내린다 — 실행 전 무엇이 내려가는지 먼저 보여준다)
3. 세 게이트웨이 재기동(`launchctl kickstart -k`) → `MCP: registered 9 tool(s)` 재확인.
4. 사용자 확인(텔레그램 "오늘 지출 알려줘", 다음날 08:00 알림, 앱 채팅 ledger_lookup/ledger_search,
   StandBy 미연결 안내, `docker ps`에 sender 컨테이너 없음 등).

## 앱 빌드 — Android 내부 APK (N-A, architecture/42)
- 앱 식별자: `android.package`/`ios.bundleIdentifier` 모두 `com.saristock.familyos`(`frontend/app.json`).
  **첫 설치 뒤에는 바꾸기 어려우므로 임의로 바꾸지 않는다.**
- 빌드 도구는 EAS 클라우드(로컬에 Android SDK 불필요). 전역 설치·`package.json` 의존성 추가 없이
  그때그때 `npx eas-cli@latest`로 실행한다.
- `frontend/eas.json`(`preview` 프로필): `distribution: internal`, `android.buildType: apk`,
  `env.EXPO_PUBLIC_API_BASE_URL`은 운영 도메인(`https://ledger.saristock.com/api/v1`) — 비밀값은
  넣지 않는다(API 주소는 공개 값).
- 순서:
  1. `expo.dev`에서 무료 계정 생성 → 로컬 터미널에서 `cd frontend && npx eas-cli@latest login`
  2. `npx eas-cli@latest build -p android --profile preview`
  3. 처음 실행하면 EAS 프로젝트 연결(`eas init`)을 묻는다 — 수락하면 `app.json`에
     `extra.eas.projectId`가 추가된다. 이 변경은 별도 커밋(`chore: N-A EAS 프로젝트 연결`)으로 남긴다.
  4. Android 서명 키는 EAS가 만들어 보관하도록 둔다(직접 관리하지 않는다).
  5. 빌드가 끝나면 EAS가 주는 설치 링크(또는 QR)로 APK를 내려받는다. 휴대폰에서 "출처를 알 수 없는 앱
     설치"를 허용해야 한다.
- 운영 API 도메인이 Cloudflare Access 로그인 뒤에 있으면 앱(네이티브 WebView가 아닌 네이티브 HTTP
  요청)이 막힐 수 있다 — 실기기 확인 시 함께 점검한다.
- iOS는 유료 Apple Developer 멤버십 없이 **홈 화면 웹 앱(PWA, N-W)** 으로 간다 — 아래 절 참고.

## iPhone 홈 화면 웹 앱 — PWA (N-W, architecture/44)
- 유료 Apple Developer 멤버십 없이 iPhone에서 쓰는 방법. Safari "홈 화면에 추가"로 설치하는 주소창
  없는 전체 화면 앱 — App Store/TestFlight를 거치지 않는다. Android는 그대로 APK(N-A)를 쓴다.
- 바뀐 파일: `frontend/src/app/+html.tsx`(신규, Expo Router 루트 HTML에 PWA 메타 태그·매니페스트·
  아이콘 링크 추가 — 기존 Expo 기본 템플릿 요소는 그대로 둠), `frontend/public/manifest.json`(신규),
  `frontend/public/{apple-touch-icon,icon-192,icon-512}.png`(신규 — 기존 `assets/images/icon.png`를
  macOS `sips`로 축소. **새 아이콘 디자인은 아니다**, 지금은 Expo 기본 아이콘), `frontend/src/lib/
  storage.ts`(P4).
- **홈 화면 앱 로그인 유지**: `lib/storage.ts`의 refresh 토큰 영속 조건을 `isStandbyRoute() ||
  isStandaloneWebApp()`로 넓혔다. `isStandaloneWebApp()`은 `display-mode: standalone` 미디어쿼리
  (Android Chrome 등) 또는 `navigator.standalone`(iOS Safari)으로 판정 — 경로와 무관하다. 홈 화면
  앱으로 열면 refresh 토큰이 `localStorage`에 저장돼, 앱을 완전히 종료했다 다시 열어도 로그인이
  유지된다(14일, W4). **브라우저 탭에서 쓸 때는 그대로 메모리에만 둔다**(XSS 대비 — 이 확장은 StandBy
  때 이미 받아들인 트레이드오프의 범위를 standalone으로만 넓힌 것).
- 서비스 워커·오프라인 캐시·웹 푸시는 이번에 넣지 않는다(낡은 캐시로 배포가 안 먹히는 위험을 피하려는
  것 — 푸시는 N-4 때 같이 본다).
- iOS 홈 화면 앱은 Safari와 저장소가 분리돼 있어 **처음 한 번은 홈 화면 앱에서 다시 로그인**해야 한다.
- 사용 방법: Safari에서 운영 주소를 열고 공유 버튼 → "홈 화면에 추가"("Family OS"로 표시) → 홈 화면
  아이콘으로 실행.
- 배포 확인(읽기 전용): `curl -sI https://ledger.saristock.com/manifest.json`이 200/`application/json`
  계열, `/apple-touch-icon.png`가 200, `curl -s https://ledger.saristock.com/ | grep -c
  apple-mobile-web-app`가 1 이상.

## 앱 빌드 — iOS TestFlight (N-B, architecture/43)
> **보류(2026-12-20) — iPhone은 홈 화면 웹 앱(스펙 44, N-W)으로 간다.** 유료 Apple Developer
> 멤버십 없이 가는 쪽으로 계획이 바뀌어, 아래 빌드·submit 단계는 실행하지 않는다. 설정(`app.json`·
> `eas.json`)만 남겨 둔다 — 나중에 재개할 수도 있다.
- 전제: Apple Developer Program 가입·승인 완료(최대 48시간 소요 — 승인 전에는 서명이 실패한다, B6).
- `frontend/app.json`의 `ios.config.usesNonExemptEncryption: false`(I1) — 앱이 HTTPS만 쓰고 자체
  암호화가 없어 수출 규정 면제 대상이라, 업로드마다 뜨는 질문을 없앤다. (`npx expo config --type
  public`은 이 필드를 보여주지 않는다 — 네이티브 빌드 전용이라 공개 매니페스트에서 빠진다. 확인하려면
  `npx expo config --type prebuild`를 쓴다.)
- `frontend/eas.json`에 `build.production`(`ios`만, `distribution`은 기본값 `store`) 추가 — Android의
  `preview`(internal/APK)와 달리 TestFlight는 App Store 배포용 빌드가 필요하다(ad hoc은 기기 UDID를
  하나씩 등록해야 해서 맞지 않음, B3). `submit.production.ios`는 처음엔 비워 두고, 첫 `eas submit`이
  App Store Connect 앱을 묻거나 만들게 한다 — 그때 생기는 `ascAppId`를 채우고 별도 커밋으로 남긴다.
- 인증서·프로비저닝은 EAS가 만들어 보관한다. Apple ID 로그인·2단계 인증은 **사용자가 직접** 터미널에서
  한다 — 비밀번호·인증 코드·앱 전용 암호는 세션이 출력하거나 저장하지 않는다(I5).
- 순서:
  1. `cd frontend && npx eas-cli@latest build -p ios --profile production`(Apple ID 로그인 프롬프트에
     사용자가 직접 응답)
  2. `npx eas-cli@latest submit -p ios --latest` — App Store Connect 앱이 없으면 새로 만든다.
  3. 테스터는 **내부 테스트 그룹**(Apple 베타 심사 불필요, 최대 100명, B4) — App Store Connect "사용자
     및 액세스"에서 Apple ID를 초대하고(사용자가 웹에서 직접) TestFlight 내부 그룹에 추가한다.
  4. 업로드 처리(Apple 쪽 10~30분)가 끝나면 iPhone에 TestFlight 앱을 설치하고 초대를 수락한다.
- 다음 업로드부터는 `ios.buildNumber`를 직접 올려 커밋한다(`appVersionSource: "local"` 유지).
- 정식 심사 제출·스토어 설명·스크린샷·개인정보 처리방침 URL은 이번 범위가 아니다 — TestFlight 내부
  테스트에는 필요 없다(I7).

## 구성원별 직접 연결(C트랙, docs/10 §11)
- `family-os-mcp` 포트는 `127.0.0.1:8088:3000`(호스트 전용 — LAN/Tailscale 노출 차단). Hermes는
  같은 호스트라 영향 없다.
- 루트 `.env`에 사람마다 4개 키 추가(0부터 순번, `AssistantProperties` 가 읽음):
  ```
  FAMILYOS_ASSISTANT_AGENTS_0_PERSON_ID=<person.id>
  FAMILYOS_ASSISTANT_AGENTS_0_BASE_URL=http://host.docker.internal:<Hermes API 서버 포트>
  FAMILYOS_ASSISTANT_AGENTS_0_API_KEY=<Hermes 프로필 .env API_SERVER_KEY 와 동일값>
  FAMILYOS_ASSISTANT_AGENTS_0_MCP_TOKEN=<Hermes 프로필 .env FAMILYOS_AGENT_TOKEN 과 동일값>
  ```
  두 번째 사람은 `_1_`, ... 비어 있어도 기동은 정상(채팅만 "사용 불가"). 값은 `~/.hermes/profiles/
  fos-p{personId}/.env`(C-0)와 반드시 동일해야 하며, 둘 다 커밋 금지.
- 중복된 `MCP_TOKEN`이나 존재하지 않는 `PERSON_ID`는 기동 로그에 경고만 남고 그 항목은 무시된다
  (`[assistant] ... 무시합니다`) — 기동 후 로그를 한 번 확인할 것.
