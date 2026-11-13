import { useMemo } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { endOfMonth, startOfMonth } from 'date-fns';

import { MonthGrid } from '@/components/calendar/MonthGrid';
import { MonthNav } from '@/components/calendar/MonthNav';
import { useSchedules } from '@/api/schedule';
import { useStandbyStore } from '@/store/standby';
import { StandbyColors } from './theme';

/** 월간 캘린더 — 날짜 선택/월 이동 가능(store 경유), 일정 점(주황)/할일 점(파란) 표시. */
export function CalendarWidget() {
  const viewMonth = useStandbyStore((s) => s.viewMonth);
  const selectedDate = useStandbyStore((s) => s.selectedDate);
  const selectDate = useStandbyStore((s) => s.selectDate);
  const setViewMonth = useStandbyStore((s) => s.setViewMonth);
  const resetToToday = useStandbyStore((s) => s.resetToToday);

  const range = useMemo(
    () => ({ from: startOfMonth(viewMonth).toISOString(), to: endOfMonth(viewMonth).toISOString() }),
    [viewMonth],
  );
  const { data } = useSchedules(range, { refetchInterval: 5 * 60_000, refetchOnWindowFocus: true });

  const markersByDate = useMemo(() => {
    const map: Record<string, { color: string }[]> = {};
    for (const s of data ?? []) {
      const key = s.allDay ? s.startDate : s.startedAt?.slice(0, 10);
      if (!key) continue;
      if (s.scheduleType === 'EVENT') {
        (map[key] ??= []).push({ color: StandbyColors.accent });
      } else if (!s.isDone) {
        (map[key] ??= []).push({ color: StandbyColors.info });
      }
    }
    return map;
  }, [data]);

  return (
    <View style={styles.wrap}>
      <MonthNav
        month={viewMonth}
        onMonthChange={setViewMonth}
        right={
          <Pressable onPress={resetToToday} hitSlop={8}>
            <Text style={styles.todayLabel}>오늘</Text>
          </Pressable>
        }
      />
      <MonthGrid month={viewMonth} markersByDate={markersByDate} selectedDate={selectedDate} onSelectDate={selectDate} />
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: { flex: 1, gap: 4 },
  todayLabel: { fontSize: 13, fontWeight: '600', color: StandbyColors.accent },
});
