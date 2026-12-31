/**
 * 거래 발생 시각(occurredAt) 날짜 계산 순수 로직(UX-2 §3.3).
 * 문자열(ISO, Instant) in/out — `new Date()`로 "지금"을 읽는 것 외에는 부작용이 없다.
 *
 * 규칙:
 * - 오늘 = 현재 시각 그대로.
 * - 어제 = 현재 시각 − 1일(시:분은 그대로).
 * - 직접 선택 = 선택한 날짜 + 현재 시:분 → `withDate(today(), newDate)`로 조합한다.
 * - 편집 중 날짜만 바꿈 = 기존 occurredAt의 시:분을 보존 → `withDate(기존 occurredAt, newDate)`.
 */

/** 오늘(현재 시각) occurredAt. */
export function today(): string {
  return new Date().toISOString();
}

/** 어제(현재 시각 − 1일) occurredAt. */
export function yesterday(): string {
  const d = new Date();
  d.setDate(d.getDate() - 1);
  return d.toISOString();
}

/**
 * `occurredAtIso`의 시:분:초(로컬 기준)를 보존한 채, 날짜 부분만 `newDate`("YYYY-MM-DD", 로컬 달력 날짜)로 바꾼다.
 * "직접 선택"과 "편집 중 날짜 변경"을 이 함수 하나로 표현한다(호출부가 베이스 occurredAt을 고른다).
 * `newDate`가 형식·범위를 벗어나면(`ScheduleForm.toIso`와 같은 문자열 생성자 + `Number.isNaN` 가드) `null`을 반환한다.
 */
export function withDate(occurredAtIso: string, newDate: string): string | null {
  const base = new Date(occurredAtIso);
  const next = new Date(`${newDate}T00:00:00`);
  if (Number.isNaN(next.getTime())) return null;
  next.setHours(base.getHours(), base.getMinutes(), base.getSeconds(), base.getMilliseconds());
  return next.toISOString();
}

/** `occurredAtIso`의 로컬 날짜 부분("YYYY-MM-DD"). 날짜 칩이 현재 선택(오늘/어제/직접)을 판별할 때 쓴다. */
export function localDateString(occurredAtIso: string): string {
  const d = new Date(occurredAtIso);
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}
