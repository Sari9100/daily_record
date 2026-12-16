// architecture/40(HF-1) — 비서가 보내는/받는 시각을 전부 한국 시각(KST, 서머타임 없음) 기준으로
// MCP가 직접 정규화한다. 모델이 시간대 계산을 하지 않게 하는 것이 목적이다(§0).
//
// 시간대 계산은 전부 "고정 오프셋 산술"이다 — Intl/타임존 DB에 기대지 않는다(새 패키지 금지, §2).
// 트릭: UTC 인스턴트에 오프셋(분)을 더한 뒤 그 결과를 "UTC getter로 읽으면" 그게 그대로 KST
// 벽시계 값이다(Date 자체는 항상 UTC millis만 들고 있으므로 이 산술에 Node 프로세스의 TZ나
// Intl 타임존 데이터가 전혀 관여하지 않는다).

const DEFAULT_OFFSET = "+09:00";
const OFFSET_MINUTES = parseOffsetMinutes(process.env.FAMILYOS_TIMEZONE_OFFSET ?? DEFAULT_OFFSET);

const HAS_TZ_RE = /(Z|[+-]\d{2}:\d{2})$/;
const BARE_DATETIME_RE = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2}(\.\d+)?)?$/;
const DATE_ONLY_RE = /^\d{4}-\d{2}-\d{2}$/;
const UTC_Z_RE = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2}(\.\d+)?)?Z$/;

const WEEKDAY_KR = ["일", "월", "화", "수", "목", "금", "토"];

export class TimeFormatError extends Error {}

function parseOffsetMinutes(offset: string): number {
  const m = /^([+-])(\d{2}):(\d{2})$/.exec(offset);
  if (!m) return 540; // +09:00 폴백
  const sign = m[1] === "-" ? -1 : 1;
  return sign * (Number(m[2]) * 60 + Number(m[3]));
}

function offsetSuffix(): string {
  const sign = OFFSET_MINUTES >= 0 ? "+" : "-";
  const abs = Math.abs(OFFSET_MINUTES);
  const hh = String(Math.floor(abs / 60)).padStart(2, "0");
  const mm = String(abs % 60).padStart(2, "0");
  return `${sign}${hh}:${mm}`;
}

function pad2(n: number): string {
  return String(n).padStart(2, "0");
}

function pad4(n: number): string {
  return String(n).padStart(4, "0");
}

/** UTC millis → 그 순간의 KST(또는 설정된 오프셋) 벽시계 성분. */
function kstPartsFromUtcMillis(utcMillis: number) {
  const shifted = new Date(utcMillis + OFFSET_MINUTES * 60_000);
  return {
    year: shifted.getUTCFullYear(),
    month: shifted.getUTCMonth() + 1,
    day: shifted.getUTCDate(),
    hour: shifted.getUTCHours(),
    minute: shifted.getUTCMinutes(),
    second: shifted.getUTCSeconds(),
    weekdayIndex: shifted.getUTCDay(), // 0=일 ... 6=토
  };
}

/** `YYYY-MM-DDTHH:mm[:ss]`(오프셋 없음, 한국 시각으로 해석) → UTC ISO(`...Z`). */
function bareKstToUtcIso(v: string): string {
  // v 의 숫자를 "그대로 UTC"로 해석한 뒤, 오프셋만큼 빼면 실제 UTC 인스턴트가 된다.
  const asIfUtcMillis = Date.parse(v + "Z");
  const realUtcMillis = asIfUtcMillis - OFFSET_MINUTES * 60_000;
  return new Date(realUtcMillis).toISOString();
}

/** 캘린더 날짜(YYYY-MM-DD)를 n일 이동. 월말·연말 경계는 Date 자체의 캘린더 계산에 맡긴다. */
function shiftDateStr(p: { year: number; month: number; day: number }, deltaDays: number): string {
  const base = Date.UTC(p.year, p.month - 1, p.day);
  const shifted = new Date(base + deltaDays * 86_400_000);
  return `${pad4(shifted.getUTCFullYear())}-${pad2(shifted.getUTCMonth() + 1)}-${pad2(shifted.getUTCDate())}`;
}

/**
 * [H1] 시각 필드 하나를 정규화한다.
 * - `Z`나 `±HH:MM` 오프셋이 붙어 있으면 그대로 둔다(기존 호환).
 * - 오프셋 없는 `YYYY-MM-DDTHH:mm[:ss]`는 한국 시각으로 해석해 UTC로 바꾼다.
 * - 그 밖의 형식은 TimeFormatError.
 * - `undefined`는 `undefined`(선택 필드 — 호출부가 필수 여부를 판단).
 */
export function normalizeInstant(v: string | undefined): string | undefined {
  if (v === undefined) return undefined;
  if (HAS_TZ_RE.test(v)) return v;
  if (!BARE_DATETIME_RE.test(v)) {
    throw new TimeFormatError("시각은 YYYY-MM-DDTHH:mm(한국 시각) 형식으로 주세요");
  }
  return bareKstToUtcIso(v);
}

/**
 * [H2] `ledger_add.occurredAt` 전용 — 생략/날짜만/시각까지 세 경우를 모두 받는다.
 * - 생략(`undefined`) → 지금 시각(UTC).
 * - `YYYY-MM-DD`(날짜만) → 그 날짜 + 지금의 한국 시:분(초는 0) — 앱 `lib/occurredAt.ts`의
 *   "어제 = 지금 − 1일, 시:분 유지"와 같은 규칙.
 * - 그 밖은 `normalizeInstant`로 위임(바른 시각 형식 또는 오류).
 */
export function normalizeOccurredAt(v: string | undefined, now: Date): string {
  if (v === undefined) {
    return now.toISOString();
  }
  if (DATE_ONLY_RE.test(v)) {
    const p = kstPartsFromUtcMillis(now.getTime());
    const combined = `${v}T${pad2(p.hour)}:${pad2(p.minute)}:${pad2(p.second)}`;
    return bareKstToUtcIso(combined);
  }
  return normalizeInstant(v) as string;
}

/**
 * [H3] 도구 응답 JSON을 재귀로 돌며, `...Z` 형식 ISO 시각 문자열만 같은 순간의 `+09:00` 표기로
 * 바꾼다. `yyyy-MM-dd` 날짜·숫자·그 밖의 문자열은 건드리지 않는다. 입력을 변형하지 않고 새 값을
 * 돌려준다(순수 함수).
 */
export function toKstDeep(value: unknown): unknown {
  if (Array.isArray(value)) {
    return value.map(toKstDeep);
  }
  if (value !== null && typeof value === "object") {
    const result: Record<string, unknown> = {};
    for (const [k, v] of Object.entries(value as Record<string, unknown>)) {
      result[k] = toKstDeep(v);
    }
    return result;
  }
  if (typeof value === "string" && UTC_Z_RE.test(value)) {
    const d = new Date(value);
    const p = kstPartsFromUtcMillis(d.getTime());
    return `${pad4(p.year)}-${pad2(p.month)}-${pad2(p.day)}T${pad2(p.hour)}:${pad2(p.minute)}:${pad2(p.second)}${offsetSuffix()}`;
  }
  return value;
}

/** [H4] `now_kst` 도구 본문. */
export function nowKst(now: Date): { now: string; date: string; weekday: string; tomorrow: string; yesterday: string } {
  const p = kstPartsFromUtcMillis(now.getTime());
  const date = `${pad4(p.year)}-${pad2(p.month)}-${pad2(p.day)}`;
  const nowStr = `${date}T${pad2(p.hour)}:${pad2(p.minute)}:${pad2(p.second)}${offsetSuffix()}`;
  return {
    now: nowStr,
    date,
    weekday: WEEKDAY_KR[p.weekdayIndex],
    tomorrow: shiftDateStr(p, 1),
    yesterday: shiftDateStr(p, -1),
  };
}
