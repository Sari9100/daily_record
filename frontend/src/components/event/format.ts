import { differenceInCalendarDays, format, isSameDay, parseISO } from 'date-fns';

import type { CollectionStatus } from '@/domain/collection';

/**
 * 기간 표기(§2.1 format.ts). 종료 없음·같은 날이면 시작일만. 연도가 올해가 아니면 "yyyy. " 접두.
 * `startedAt`/`endedAt` 은 UTC Instant(ISO) — `parseISO`+`format` 은 기기 로컬 시간대로 표시한다.
 */
export function formatEventPeriod(startedAt: string | null, endedAt: string | null): string | null {
  if (!startedAt) return null;
  const start = parseISO(startedAt);
  const end = endedAt ? parseISO(endedAt) : null;
  const yearPrefix = start.getFullYear() !== new Date().getFullYear() ? `${format(start, 'yyyy')}. ` : '';
  if (!end || isSameDay(start, end)) {
    return `${yearPrefix}${format(start, 'M/d')}`;
  }
  return `${yearPrefix}${format(start, 'M/d')} ~ ${format(end, 'M/d')}`;
}

/** 숫자 카드용 만 단위 축약(X5) — 480,000 → "48만", 1만 미만은 원 단위. */
export function formatWonShort(won: number): string {
  const n = Math.round(won);
  if (Math.abs(n) < 10000) return `${n.toLocaleString('ko-KR')}원`;
  return `${Math.round(n / 10000).toLocaleString('ko-KR')}만`;
}

/**
 * D-day 태그(X3). ONGOING: 오늘이 시작일이면 "오늘 시작", 아니면 "D+n". UPCOMING: "D-n".
 * PAST·UNDATED 는 null(태그 없음).
 */
export function formatDday(status: CollectionStatus, startedAt: string | null): string | null {
  if (!startedAt) return null;
  if (status !== 'ONGOING' && status !== 'UPCOMING') return null;
  const start = parseISO(startedAt);
  const diff = differenceInCalendarDays(new Date(), start);
  if (status === 'ONGOING') {
    return diff <= 0 ? '오늘 시작' : `D+${diff}`;
  }
  return `D-${Math.abs(diff)}`;
}
