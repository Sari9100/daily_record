import { useMemo } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { endOfDay, format, parseISO, startOfDay, subDays } from 'date-fns';
import { Ionicons } from '@expo/vector-icons';

import { useSchedules, useToggleDone } from '@/api/schedule';
import { useStandbyStore } from '@/store/standby';
import { StandbyColors } from './theme';

function titleFor(dateStr: string, isToday: boolean, done: number, total: number): string {
  const suffix = `${done}/${total}`;
  if (isToday) return `오늘 할일  ${suffix}`;
  const d = parseISO(dateStr);
  return `${format(d, 'M월 d일')} 할일  ${suffix}`;
}

export function TodoWidget() {
  const toggleMut = useToggleDone();
  const selectedDate = useStandbyStore((s) => s.selectedDate);
  const isToday = selectedDate === format(new Date(), 'yyyy-MM-dd');

  const range = useMemo(() => {
    const d = parseISO(selectedDate);
    return { from: startOfDay(d).toISOString(), to: endOfDay(d).toISOString() };
  }, [selectedDate]);
  const { data, isLoading } = useSchedules(range, { refetchInterval: 30_000, refetchOnWindowFocus: true });
  const todos = useMemo(
    () => (data ?? []).filter((s) => s.scheduleType === 'TODO' || s.scheduleType === 'REMINDER'),
    [data],
  );
  const doneCount = todos.filter((t) => t.isDone).length;

  // 지난 할일: 오늘 보기일 때만, 지난 30일 범위에서 아직 완료 안 된 TODO/REMINDER.
  // 30일은 "무한정 과거를 긁지 않도록" 임의로 정한 상수 — 필요하면 나중에 조정.
  const overdueRange = useMemo(() => {
    const yesterday = subDays(startOfDay(new Date()), 1);
    return { from: subDays(yesterday, 29).toISOString(), to: endOfDay(yesterday).toISOString() };
  }, []);
  const { data: overdueData } = useSchedules(overdueRange, { enabled: isToday, refetchInterval: 30_000, refetchOnWindowFocus: true });
  const overdue = useMemo(
    () =>
      (overdueData ?? []).filter(
        (s) => (s.scheduleType === 'TODO' || s.scheduleType === 'REMINDER') && !s.isDone,
      ),
    [overdueData],
  );

  return (
    <View style={styles.wrap}>
      <Text style={styles.header}>{titleFor(selectedDate, isToday, doneCount, todos.length)}</Text>
      {isLoading ? (
        <Text style={styles.muted}>불러오는 중…</Text>
      ) : todos.length === 0 && overdue.length === 0 ? (
        <Text style={styles.muted}>할일이 없어요.</Text>
      ) : (
        <>
          {[...todos]
            .sort((a, b) => Number(a.isDone) - Number(b.isDone))
            .map((t) => (
              <Pressable key={t.id} style={styles.row} onPress={() => toggleMut.mutate(t.id)} hitSlop={8}>
                <Ionicons
                  name={t.isDone ? 'checkmark-circle' : 'ellipse-outline'}
                  size={20}
                  color={t.isDone ? StandbyColors.success : StandbyColors.textMuted}
                />
                <Text style={[styles.title, t.isDone && styles.done]} numberOfLines={1}>
                  {t.title}
                </Text>
              </Pressable>
            ))}

          {isToday && overdue.length > 0 && (
            <>
              <Text style={styles.sectionHeader}>지난 할일</Text>
              {overdue.map((t) => (
                <Pressable key={t.id} style={styles.row} onPress={() => toggleMut.mutate(t.id)} hitSlop={8}>
                  <Ionicons name="ellipse-outline" size={20} color={StandbyColors.danger} />
                  <Text style={styles.title} numberOfLines={1}>
                    {t.title}
                  </Text>
                  <Text style={styles.overdueDate}>{t.startDate ?? t.startedAt?.slice(0, 10) ?? ''}</Text>
                </Pressable>
              ))}
            </>
          )}
        </>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: { flex: 1, gap: 4 },
  header: { fontSize: 13, fontWeight: '600', color: StandbyColors.textSecondary, marginBottom: 8 },
  muted: { color: StandbyColors.textMuted, fontSize: 14 },
  row: { flexDirection: 'row', gap: 8, alignItems: 'center', paddingVertical: 4 },
  title: { flex: 1, fontSize: 15, color: StandbyColors.text },
  done: { textDecorationLine: 'line-through', color: StandbyColors.textMuted },
  sectionHeader: { fontSize: 12, fontWeight: '600', color: StandbyColors.danger, marginTop: 10, marginBottom: 4 },
  overdueDate: { fontSize: 11, color: StandbyColors.textMuted },
});
