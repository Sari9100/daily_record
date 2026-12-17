// architecture/40(HF-1) §2 — mcp/src/time.ts 단언 스크립트. 테스트 프레임워크는 추가하지 않는다.
// 실행: npx tsx scripts/time-check.ts (mcp/ 에서) 또는 npx tsx mcp/scripts/time-check.ts (레포 루트에서)

import { normalizeInstant, normalizeOccurredAt, nowKst, toKstDeep, TimeFormatError } from "../src/time.js";

let passed = 0;
let failed = 0;

function eq(actual: unknown, expected: unknown, label: string) {
  const a = JSON.stringify(actual);
  const e = JSON.stringify(expected);
  if (a === e) {
    passed++;
    console.log(`  ok - ${label}`);
  } else {
    failed++;
    console.error(`  FAIL - ${label}\n    expected: ${e}\n    actual:   ${a}`);
  }
}

function throwsTimeFormatError(fn: () => unknown, label: string) {
  try {
    fn();
    failed++;
    console.error(`  FAIL - ${label} (예외가 안 났다)`);
  } catch (e) {
    if (e instanceof TimeFormatError) {
      passed++;
      console.log(`  ok - ${label}`);
    } else {
      failed++;
      console.error(`  FAIL - ${label} (다른 예외: ${e})`);
    }
  }
}

console.log("① 오프셋 없는 KST 시각 → UTC");
eq(normalizeInstant("2026-12-16T10:00"), "2026-12-16T01:00:00.000Z", "10:00 KST → 01:00:00.000Z");

console.log("② 자정 근처 — 전날로 넘어감");
eq(normalizeInstant("2026-12-16T00:30"), "2026-12-15T15:30:00.000Z", "00:30 KST → 전날 15:30:00.000Z");

console.log("③ [HF-1b, H1'] Z·오프셋 입력은 거절(호환 중단 — 기존 '그대로' 단언을 뒤집는다)");
throwsTimeFormatError(() => normalizeInstant("2026-12-16T01:00:00Z"), "...Z는 오류");
throwsTimeFormatError(() => normalizeInstant("2026-12-16T10:00:00+09:00"), "...+09:00은 오류");
throwsTimeFormatError(() => normalizeInstant("2026-12-16T10:00:00-05:00"), "...-05:00도 오류(다른 오프셋도 거절)");
eq(normalizeInstant(undefined), undefined, "undefined는 undefined(선택 필드 자체는 그대로)");

console.log("④ occurredAt 생략 → now");
{
  const now = new Date("2026-12-16T05:00:00.000Z");
  eq(normalizeOccurredAt(undefined, now), now.toISOString(), "생략 → now.toISOString()");
}

console.log("⑤ 날짜만 → 그 날짜 + 지금의 KST 시:분 (자정 경계 포함)");
{
  // now = KST 2026-12-16 21:05:00 (= UTC 2026-12-16T12:05:00Z)
  const now = new Date("2026-12-16T12:05:00.000Z");
  eq(normalizeOccurredAt("2026-12-15", now), "2026-12-15T12:05:00.000Z", "날짜만 지정 + 지금 시:분 유지(2026-12-15 KST 21:05 → UTC)");

  // 경계: now = KST 2026-01-01T00:10:00(자정 막 지남) = UTC 2025-12-31T15:10:00Z
  const nowJustAfterMidnight = new Date("2025-12-31T15:10:00.000Z");
  eq(
    normalizeOccurredAt("2025-12-31", nowJustAfterMidnight),
    "2025-12-30T15:10:00.000Z",
    "자정 막 지난 시각(KST 00:10)에 '어제' 날짜를 넣어도 시:분이 그대로 유지된다",
  );
}

console.log("⑥ 잘못된 형식은 오류");
throwsTimeFormatError(() => normalizeInstant("2026/12/16 10:00"), "구분자가 틀린 형식");
throwsTimeFormatError(() => normalizeInstant("오늘 오후 3시"), "자연어");
throwsTimeFormatError(() => normalizeInstant("2026-12-16"), "날짜만은 normalizeInstant 에선 오류(occurredAt 전용 규칙이 아님)");
throwsTimeFormatError(() => normalizeInstant("2026-12-16T10"), "분이 없는 불완전한 시각");

console.log("⑥-b [HF-1b] occurredAt=…Z 는 오류(H9 — 대상 필드는 H1과 같은 규칙)");
throwsTimeFormatError(() => normalizeOccurredAt("2026-12-16T01:00:00Z", new Date()), "occurredAt에 Z를 붙이면 오류");
throwsTimeFormatError(() => normalizeOccurredAt("2026-12-16T10:00:00+09:00", new Date()), "occurredAt에 +09:00을 붙이면 오류");

console.log("⑥-c [HF-1b, problems/37 N1] 달력에 없는 값은 RangeError가 아니라 TimeFormatError로");
throwsTimeFormatError(() => normalizeInstant("2026-13-40T10:00"), "13월 40일 — 형식은 맞지만 달력에 없음");
throwsTimeFormatError(() => normalizeInstant("2026-02-30T10:00"), "2월 30일 — Date.parse가 조용히 3월로 굴리는 값(가장 위험한 케이스)");
throwsTimeFormatError(() => normalizeInstant("2026-12-16T25:00"), "25시");
throwsTimeFormatError(() => normalizeInstant("2026-12-16T10:61"), "61분");
throwsTimeFormatError(() => normalizeOccurredAt("2026-13-40", new Date()), "occurredAt 날짜만 경로도 달력 검증");

console.log("⑦ toKstDeep — 중첩 배열·객체");
{
  const input = {
    id: 10,
    occurredAt: "2026-12-16T06:00:00Z",
    nested: {
      items: [
        { createdAt: "2026-06-19T00:00:00Z", amount: 5000 },
        { createdAt: "2026-06-19T23:59:59Z", tags: ["a", "b"] },
      ],
    },
  };
  const result = toKstDeep(input) as typeof input;
  eq(result.occurredAt, "2026-12-16T15:00:00+09:00", "최상위 필드 변환");
  eq((result.nested.items[0] as any).createdAt, "2026-06-19T09:00:00+09:00", "중첩 배열 안 객체 필드 변환");
  eq((result.nested.items[1] as any).createdAt, "2026-06-20T08:59:59+09:00", "자정 넘김도 날짜가 바뀐다");
  eq((result.nested.items[1] as any).tags, ["a", "b"], "시각이 아닌 배열 값은 그대로");
}

console.log("⑧ toKstDeep — 날짜(yyyy-MM-dd)·숫자·id는 건드리지 않음");
{
  const input = { date: "2026-06-19", amount: 50000, id: 7, flag: true, memo: null };
  eq(toKstDeep(input), input, "날짜 문자열·숫자·id·boolean·null 그대로");
}

console.log("⑨ nowKst — 요일, 내일/어제(월말·연말 경계)");
{
  // 2026-12-31은 목요일. Date.UTC로 직접 교차검증(구현과 같은 산술에 기대지 않는다).
  const expectedWeekdayIdx = new Date(Date.UTC(2026, 11, 31)).getUTCDay();
  const WEEKDAY_KR = ["일", "월", "화", "수", "목", "금", "토"];
  // now = KST 2026-12-31T23:50:00 (연말 경계) = UTC 2026-12-31T14:50:00Z
  const yearEnd = nowKst(new Date("2026-12-31T14:50:00.000Z"));
  eq(yearEnd.date, "2026-12-31", "연말 경계 — 오늘 날짜");
  eq(yearEnd.weekday, WEEKDAY_KR[expectedWeekdayIdx], "연말 경계 — 요일(독립 계산과 교차검증)");
  eq(yearEnd.tomorrow, "2027-01-01", "연말 경계 — 내일은 다음 해 1월 1일");
  eq(yearEnd.yesterday, "2026-12-30", "연말 경계 — 어제");

  // 월말 경계: now = KST 2026-01-31T23:50 = UTC 2026-01-31T14:50:00Z
  const monthEnd = nowKst(new Date("2026-01-31T14:50:00.000Z"));
  eq(monthEnd.date, "2026-01-31", "월말 경계 — 오늘 날짜");
  eq(monthEnd.tomorrow, "2026-02-01", "월말 경계 — 내일은 다음 달 1일");
  eq(monthEnd.yesterday, "2026-01-30", "월말 경계 — 어제");

  // now 필드 자체가 +09:00 표기인지
  eq(yearEnd.now, "2026-12-31T23:50:00+09:00", "now 필드는 +09:00 표기");
}

console.log(`\n${passed} passed, ${failed} failed`);
if (failed > 0) {
  process.exit(1);
}
