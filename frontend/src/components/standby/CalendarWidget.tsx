import { useEffect, useMemo, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { endOfMonth, format, startOfMonth } from 'date-fns';

import { MonthGrid } from '@/components/calendar/MonthGrid';
import { useSchedules } from '@/api/schedule';
import { StandbyColors } from './theme';

/** 월간 캘린더(읽기 전용) — 오늘 날짜가 항상 선택 표시된다. 날짜 탭은 무시(상세 진입 없음). */
export function CalendarWidget() {
  const [month, setMonth] = useState(() => new Date());

  useEffect(() => {
    const timer = setInterval(() => setMonth(new Date()), 60_000);
    return () => clearInterval(timer);
  }, []);

  const range = useMemo(
    () => ({ from: startOfMonth(month).toISOString(), to: endOfMonth(month).toISOString() }),
    [month],
  );
  const { data } = useSchedules(range);

  const markersByDate = useMemo(() => {
    const map: Record<string, { color: string }[]> = {};
    for (const s of data ?? []) {
      const key = s.allDay ? s.startDate : s.startedAt?.slice(0, 10);
      if (!key) continue;
      (map[key] ??= []).push({ color: StandbyColors.accent });
    }
    return map;
  }, [data]);

  const todayStr = format(new Date(), 'yyyy-MM-dd');

  return (
    <View style={styles.wrap}>
      <Text style={styles.header}>{format(month, 'yyyy년 M월')}</Text>
      <MonthGrid month={month} markersByDate={markersByDate} selectedDate={todayStr} onSelectDate={() => {}} />
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: { flex: 1, gap: 8 },
  header: { fontSize: 14, fontWeight: '700', color: StandbyColors.text },
});
