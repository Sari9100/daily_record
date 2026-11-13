import { parseISO } from 'date-fns';
import type { Schedule } from './schedule';

export type NextEventInfo = {
  event: Schedule;
  status: 'current' | 'next';
  /** status==='current'일 때 종료까지, 'next'일 때 시작까지 남은 분. */
  minutesLeft: number;
};

/** 시점 일정(allDay 아님) 하나가 now 기준으로 지났는지/진행중인지/아직 안 왔는지. */
export function classifyTimedEvent(s: Schedule, now: Date): 'past' | 'current' | 'upcoming' {
  if (s.allDay || !s.startedAt) return 'upcoming';
  const start = parseISO(s.startedAt);
  const end = s.endedAt ? parseISO(s.endedAt) : start;
  if (now > end) return 'past';
  if (now >= start) return 'current';
  return 'upcoming';
}

/**
 * 오늘의 시점 일정(EVENT, allDay 제외) 중 "진행 중"이 있으면 그것, 없으면 가장 가까운
 * "다음" 일정을 반환. 둘 다 없으면 null(오늘 남은 일정 없음).
 */
export function findNextOrCurrentEvent(events: Schedule[], now: Date): NextEventInfo | null {
  const timed = events.filter((e) => e.scheduleType === 'EVENT' && !e.allDay && e.startedAt);

  const current = timed.find((e) => classifyTimedEvent(e, now) === 'current');
  if (current) {
    const end = current.endedAt ? parseISO(current.endedAt) : parseISO(current.startedAt!);
    return { event: current, status: 'current', minutesLeft: minutesBetween(now, end) };
  }

  const upcoming = timed
    .filter((e) => classifyTimedEvent(e, now) === 'upcoming')
    .sort((a, b) => parseISO(a.startedAt!).getTime() - parseISO(b.startedAt!).getTime());
  const nextOne = upcoming[0];
  if (!nextOne) return null;
  return { event: nextOne, status: 'next', minutesLeft: minutesBetween(now, parseISO(nextOne.startedAt!)) };
}

function minutesBetween(from: Date, to: Date): number {
  return Math.max(0, Math.round((to.getTime() - from.getTime()) / 60_000));
}
