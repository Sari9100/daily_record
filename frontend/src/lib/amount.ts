/**
 * 금액 입력 순수 로직(UX-2 §3.2). 상태는 "원 단위 정수 문자열"이다('' 또는 '0'은 미입력).
 * React/플랫폼에 의존하지 않는다 — `components/ledger/AmountInput.tsx`가 이 함수들을 호출해 렌더링한다.
 */

const MAX_DIGITS = 12;
const MAX_VALUE = 10 ** MAX_DIGITS - 1;

function onlyDigits(s: string): string {
  return s.replace(/[^0-9]/g, '');
}

/** 선행 0을 없앤다('0'만 남으면 그대로 '0'). */
function stripLeadingZeros(s: string): string {
  const stripped = s.replace(/^0+(?=\d)/, '');
  return stripped === '' ? '0' : stripped;
}

/**
 * 숫자 패드 입력. `digit`은 "0".."9" 또는 "00". 12자리를 넘어가면 무시(현재 값 유지).
 * 현재 값이 ''(미입력) 또는 '0'이면 새 입력으로 대체한다(앞에 0이 붙지 않도록).
 */
export function appendDigit(current: string, digit: string): string {
  const d = onlyDigits(digit);
  if (!d) return current;
  const base = current === '' || current === '0' ? '' : current;
  const next = stripLeadingZeros(base + d);
  if (next.length > MAX_DIGITS) return current;
  return next;
}

/** 마지막 한 글자를 지운다. 빈 문자열이 되면 그대로 ''(미입력)을 반환한다. */
export function backspace(current: string): string {
  if (!current) return '';
  return current.slice(0, -1);
}

/** 현재 값에 delta(원)를 더한다. 음수로 내려가지 않고, 12자리 한도를 넘지 않는다. */
export function addAmount(current: string, delta: number): string {
  const base = current ? Number(current) : 0;
  let next = base + delta;
  if (!Number.isFinite(next) || next < 0) next = 0;
  if (next > MAX_VALUE) next = MAX_VALUE;
  return String(Math.trunc(next));
}

/** 원 단위 숫자를 "12,500" 형태의 쉼표 문자열로 포맷한다(₩·원 접미사는 호출부가 붙인다). */
export function formatWon(won: number): string {
  return Math.round(won).toLocaleString('ko-KR');
}

/** 자유 입력 텍스트(붙여넣기 포함)에서 숫자만 남겨 정수로 변환한다. 숫자가 없으면 0. */
export function parseWon(text: string): number {
  const digits = onlyDigits(text);
  return digits ? Number(digits) : 0;
}
