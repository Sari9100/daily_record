import { useMemo } from 'react';
import {
  eachDayOfInterval,
  endOfMonth,
  endOfWeek,
  format,
  max,
  min,
  parseISO,
  startOfMonth,
  startOfWeek,
} from 'date-fns';

import { useFamilyMembers, useSchedules } from '@/api/schedule';
import { useTransactions } from '@/api/ledger';
import { useTimeline } from '@/api/timeline';
import { useCollections } from '@/api/collection';
import { MemberPalette } from '@/constants/theme';
import { useColorScheme } from '@/hooks/use-color-scheme';
import { useTheme } from '@/hooks/use-theme';
import type { Schedule } from '@/domain/schedule';
import type { Transaction } from '@/domain/ledger';
import type { Collection } from '@/domain/collection';
import type { TimelineItem } from '@/domain/types';
import type { DayMarker, MonthBar } from './MonthGrid';

export type CalendarLayers = { schedule: boolean; diary: boolean; expense: boolean };

/** `memberIds`가 비면 "전체"(필터 없음, "구성원 없음" 일정도 보인다). */
export type CalendarFilters = { layers: CalendarLayers; memberIds: number[] };

export type CalendarPhoto = {
  key: string;
  url: string;
  takenAt: string | null;
  createdBy: number | null;
  /** DIARY에서 온 사진이면 그 기록 id(누르면 이동), 단독 PHOTO면 null(반응 없음). */
  diaryId: number | null;
};

export type DayBucket = {
  date: string;
  schedules: Schedule[];
  transactions: Transaction[];
  /** 타임라인 DIARY 항목(작성자·사진 포함) — Z1, 기록 도메인 응답엔 작성자가 없어 이걸 쓴다. */
  diaries: TimelineItem[];
  /** Z14 — 레이어 칩과 무관하게 항상 채워진다(구성원 칩만 적용). */
  photos: CalendarPhoto[];
  /** 그 날짜에 걸친 이벤트(시작일 있는 것만) — 레이어·구성원 칩과 무관하게 항상 채워진다(Z7). */
  events: Collection[];
};

function emptyBucket(date: string): DayBucket {
  return { date, schedules: [], transactions: [], diaries: [], photos: [], events: [] };
}

/** 일정의 소속 날짜(로컬) 목록 — 종일 다일 일정은 걸친 날마다, 시점 일정은 그 하루. */
function scheduleDates(s: Schedule, gridStart: Date, gridEnd: Date): string[] {
  if (s.allDay && s.startDate) {
    const start = max([parseISO(s.startDate), gridStart]);
    const end = min([s.endDate ? parseISO(s.endDate) : parseISO(s.startDate), gridEnd]);
    if (start > end) return [];
    return eachDayOfInterval({ start, end }).map((d) => format(d, 'yyyy-MM-dd'));
  }
  if (s.startedAt) return [format(parseISO(s.startedAt), 'yyyy-MM-dd')];
  return [];
}

/** 이벤트가 걸친 날짜(로컬) 목록 — 시작일 없으면 빈 배열(막대·칩 모두 없음). */
function eventDates(c: Collection, gridStart: Date, gridEnd: Date): string[] {
  if (!c.startedAt) return [];
  const start = max([parseISO(c.startedAt), gridStart]);
  const end = min([c.endedAt ? parseISO(c.endedAt) : parseISO(c.startedAt), gridEnd]);
  if (start > end) return [];
  return eachDayOfInterval({ start, end }).map((d) => format(d, 'yyyy-MM-dd'));
}

function memberMatches(ids: number[], memberSet: Set<number> | null): boolean {
  if (!memberSet) return true; // 전체
  if (ids.length === 0) return false; // 구성원 지정 시 "구성원 없음" 제외(Z6)
  return ids.some((id) => memberSet.has(id));
}

/**
 * [§1, Z1~Z6] 네 조회(일정·거래·타임라인 DIARY/PHOTO·이벤트)를 한 달 그리드 범위로 모아
 * 날짜별 버킷 + 이벤트 막대 목록으로 정리한다. 레이어·구성원 필터는 입력으로 받는다 —
 * 달력·날짜 시트/패널·피드가 모두 같은 결과를 쓴다.
 */
export function useCalendarMonth(month: Date, filters: CalendarFilters) {
  const theme = useTheme();
  const familyQ = useFamilyMembers();
  const colorMode = useColorScheme() === 'dark' ? 'dark' : 'light';

  /** [Z3] 일정 색 — 첫 subject → 첫 participant → 없으면 accent. 달력 점(모바일)·칩(데스크톱)이 같이 쓴다. */
  const scheduleColor = (s: Schedule): string => {
    const personId = s.subjects[0] ?? s.participants[0] ?? null;
    const member = personId != null ? familyQ.data?.find((m) => m.personId === personId) : undefined;
    return member ? MemberPalette[member.color][colorMode].bg : theme.primaryInk;
  };

  const { gridStart, gridEnd, fromIso, toIso, fromDate, toDate } = useMemo(() => {
    const gs = startOfWeek(startOfMonth(month));
    const ge = endOfWeek(endOfMonth(month));
    return {
      gridStart: gs,
      gridEnd: ge,
      fromIso: gs.toISOString(),
      toIso: ge.toISOString(),
      fromDate: format(gs, 'yyyy-MM-dd'),
      toDate: format(ge, 'yyyy-MM-dd'),
    };
  }, [month]);

  const schedulesQ = useSchedules(useMemo(() => ({ from: fromIso, to: toIso }), [fromIso, toIso]));
  const transactionsQ = useTransactions(
    useMemo(() => ({ from: fromIso, to: toIso, page: 0, size: 200 }), [fromIso, toIso]),
  );
  const timelineQ = useTimeline(useMemo(() => ({ from: fromDate, to: toDate }), [fromDate, toDate]));
  const collectionsQ = useCollections();

  const memberSet = filters.memberIds.length > 0 ? new Set(filters.memberIds) : null;

  const buckets = useMemo(() => {
    const map = new Map<string, DayBucket>();
    const get = (date: string) => map.get(date) ?? map.set(date, emptyBucket(date)).get(date)!;

    if (filters.layers.schedule) {
      for (const s of schedulesQ.data ?? []) {
        if (!memberMatches([...s.subjects, ...s.participants], memberSet)) continue;
        for (const date of scheduleDates(s, gridStart, gridEnd)) get(date).schedules.push(s);
      }
    }

    if (filters.layers.expense) {
      for (const t of transactionsQ.data?.content ?? []) {
        if (t.masked) continue; // 캘린더에서 마스킹 거래 제외
        if (!memberMatches(t.createdBy != null ? [t.createdBy] : [], memberSet)) continue;
        const date = format(parseISO(t.occurredAt), 'yyyy-MM-dd');
        get(date).transactions.push(t);
      }
    }

    for (const day of timelineQ.data?.days ?? []) {
      for (const item of day.items) {
        if (item.type === 'DIARY') {
          const matches = memberMatches(item.createdBy != null ? [item.createdBy] : [], memberSet);
          if (!matches) continue;
          for (const photo of item.photos ?? []) {
            get(day.date).photos.push({ key: `d-${item.id}-${photo.id}`, url: photo.url, takenAt: photo.takenAt, createdBy: item.createdBy ?? null, diaryId: item.id });
          }
          if (filters.layers.diary) get(day.date).diaries.push(item);
        } else if (item.type === 'PHOTO' && item.thumbnailUrl) {
          if (!memberMatches(item.createdBy != null ? [item.createdBy] : [], memberSet)) continue;
          get(day.date).photos.push({ key: `p-${item.id}`, url: item.thumbnailUrl, takenAt: item.takenAt ?? null, createdBy: item.createdBy ?? null, diaryId: null });
        }
      }
    }

    for (const c of collectionsQ.data ?? []) {
      for (const date of eventDates(c, gridStart, gridEnd)) get(date).events.push(c);
    }

    return map;
  }, [schedulesQ.data, transactionsQ.data, timelineQ.data, collectionsQ.data, filters, memberSet, gridStart, gridEnd]);

  const bars: MonthBar[] = useMemo(
    () =>
      (collectionsQ.data ?? [])
        .filter((c) => !!c.startedAt)
        .map((c) => {
          const start = max([parseISO(c.startedAt as string), gridStart]);
          const end = min([c.endedAt ? parseISO(c.endedAt) : parseISO(c.startedAt as string), gridEnd]);
          return {
            id: `event-${c.id}`,
            label: c.name,
            // [Z7] accent-bg·accent-ink — 기존 Badge의 variant="accent"와 같은 토큰.
            color: { bg: theme.primarySurface, fg: theme.primaryInk },
            startDate: format(start, 'yyyy-MM-dd'),
            endDate: format(end, 'yyyy-MM-dd'),
          };
        })
        .filter((b) => b.startDate <= b.endDate),
    [collectionsQ.data, gridStart, gridEnd, theme],
  );

  const getBucket = (date: string): DayBucket => buckets.get(date) ?? emptyBucket(date);

  // [Z3·Z4] 모바일 달력 점 — 일정은 구성원 색(없으면 accent), 기록은 accent, 지출은 danger. 레이어가
  // 꺼져 있으면 그 종류는 버킷 자체에 안 들어있으므로(위 buckets 구성) 여기서 따로 거르지 않아도 된다.
  const markersByDate: Record<string, DayMarker[]> = {};
  for (const [date, bucket] of buckets) {
    const markers: DayMarker[] = [
      ...bucket.schedules.map((s) => ({ color: scheduleColor(s) })),
      ...bucket.diaries.map(() => ({ color: theme.primaryInk })),
      ...bucket.transactions.map(() => ({ color: theme.danger })),
    ];
    if (markers.length > 0) markersByDate[date] = markers;
  }

  return {
    gridStart,
    gridEnd,
    buckets,
    getBucket,
    bars,
    markersByDate,
    scheduleColor,
    events: collectionsQ.data ?? [],
    transactionsCapped: (transactionsQ.data?.totalElements ?? 0) > (transactionsQ.data?.content.length ?? 0),
    isLoading: schedulesQ.isLoading || transactionsQ.isLoading || timelineQ.isLoading || collectionsQ.isLoading,
    isError: schedulesQ.isError || transactionsQ.isError || timelineQ.isError || collectionsQ.isError,
    refetch: () => {
      schedulesQ.refetch();
      transactionsQ.refetch();
      timelineQ.refetch();
      collectionsQ.refetch();
    },
  };
}
