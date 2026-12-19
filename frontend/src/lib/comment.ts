import { format, isSameDay, isSameYear, parseISO, subDays } from 'date-fns';

/** [W11] 멘션 팝업에서 고른(아직 전송 전) 사람 하나. */
export type PickedMention = { personId: number; name: string };

const MENTION_QUERY_RE = /@([^\s@]*)$/;

/**
 * [W11] 커서 바로 앞이 `@` + 공백 없는 글자들이면 그 글자(0자 포함)를 돌려주고, 아니면 null —
 * 멘션 팝업을 열지 말지 판정하는 데 쓴다.
 */
export function mentionQueryAt(text: string, cursor: number): string | null {
  const before = text.slice(0, cursor);
  const m = MENTION_QUERY_RE.exec(before);
  return m ? m[1] : null;
}

/** [W11] 커서 앞의 `@조각`을 `@이름 `(뒤에 공백 하나)으로 바꾸고, 새 커서 위치도 함께 돌려준다. */
export function applyMention(text: string, cursor: number, name: string): { text: string; cursor: number } {
  const before = text.slice(0, cursor);
  const after = text.slice(cursor);
  const m = MENTION_QUERY_RE.exec(before);
  if (!m) return { text, cursor };
  const start = before.length - m[0].length;
  const inserted = `@${name} `;
  return { text: before.slice(0, start) + inserted + after, cursor: start + inserted.length };
}

/**
 * [W11, problems/38 F1] 보낼 때 실제로 담을 멘션 — "고른 멘션" 중 본문에 `@이름`이 아직 그대로 남아
 * 있는 사람만. 멘션 뒤 글자를 지우거나(삭제) 이어 써서(예: "Al"을 골랐는데 뒤에 글자를 더 쳐 "Alice"가
 * 되는 경우) `@이름`이 깨지면 여기서 빠진다 — 그래서 단순 포함 검사가 아니라, 매칭 뒤 글자가 없거나
 * 글자·숫자·`_`가 아닌 경우만 "아직 그대로"로 센다(한 이름이 다른 이름의 접두어일 때의 오탐 방지).
 * "@지아, 확인해줘"·"@지아!"처럼 문장부호가 바로 붙는 흔한 경우는 살리고, "@지아야"처럼 조사가 바로
 * 붙어 다른 글자로 이어지는 경우는 빠지는 걸 받아들인다(F1 — 공백/줄바꿈/문자열 끝만 인정하던 이전
 * 버전은 이런 문장부호 뒤 멘션까지 깨뜨렸다).
 */
export function activeMentionIds(text: string, picked: PickedMention[]): number[] {
  return picked.filter((p) => hasIntactMention(text, p.name)).map((p) => p.personId);
}

const WORD_CHAR_RE = /[\p{L}\p{N}_]/u;

function hasIntactMention(text: string, name: string): boolean {
  const needle = `@${name}`;
  let idx = text.indexOf(needle);
  while (idx !== -1) {
    const after = text[idx + needle.length];
    if (after === undefined || !WORD_CHAR_RE.test(after)) return true;
    idx = text.indexOf(needle, idx + 1);
  }
  return false;
}

function escapeRegExp(s: string): string {
  return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

/** [W8] 본문을 "강조할 `@이름`"과 "그 외 글" 조각으로 나눈다 — `mentions`에 없는 `@문자열`은 나누지 않는다. */
export function splitMentions(body: string, mentions: { name: string }[]): { text: string; mention: boolean }[] {
  if (mentions.length === 0 || body === '') return [{ text: body, mention: false }];
  // 긴 이름부터 매칭해야 한 이름이 다른 이름의 접두어일 때도 올바르게 끊긴다.
  const names = [...new Set(mentions.map((m) => m.name))].sort((a, b) => b.length - a.length);
  const pattern = new RegExp(`@(?:${names.map(escapeRegExp).join('|')})`, 'g');
  const segments: { text: string; mention: boolean }[] = [];
  let lastIndex = 0;
  let match: RegExpExecArray | null;
  while ((match = pattern.exec(body)) !== null) {
    if (match.index > lastIndex) segments.push({ text: body.slice(lastIndex, match.index), mention: false });
    segments.push({ text: match[0], mention: true });
    lastIndex = match.index + match[0].length;
  }
  if (lastIndex < body.length) segments.push({ text: body.slice(lastIndex), mention: false });
  return segments.length > 0 ? segments : [{ text: body, mention: false }];
}

/**
 * [W7] 코멘트 시각 표기. 오늘이면 "오늘 HH:mm", 어제면 "어제 HH:mm", 올해면 "M월 d일 HH:mm",
 * 다른 해면 "yyyy년 M월 d일 HH:mm". `now`를 직접 받는 순수 함수 — date-fns의 `isToday` 등은 내부에서
 * 실제 현재 시각을 쓰므로 여기선 쓰지 않는다.
 */
export function commentTimeLabel(iso: string, now: Date): string {
  const d = parseISO(iso);
  const hm = format(d, 'HH:mm');
  if (isSameDay(d, now)) return `오늘 ${hm}`;
  if (isSameDay(d, subDays(now, 1))) return `어제 ${hm}`;
  if (isSameYear(d, now)) return format(d, `M월 d일 HH:mm`);
  return format(d, `yyyy년 M월 d일 HH:mm`);
}
