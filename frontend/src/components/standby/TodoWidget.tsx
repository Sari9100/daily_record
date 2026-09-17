import { useEffect, useMemo, useState } from 'react';
import { Pressable, StyleSheet, Text } from 'react-native';
import { endOfDay, startOfDay } from 'date-fns';
import { Ionicons } from '@expo/vector-icons';

import { useSchedules, useToggleDone } from '@/api/schedule';
import { StandbyColors } from './theme';

export function TodoWidget() {
  const toggleMut = useToggleDone();
  const [today, setToday] = useState(() => new Date());

  useEffect(() => {
    const timer = setInterval(() => setToday(new Date()), 60_000);
    return () => clearInterval(timer);
  }, []);

  const range = useMemo(
    () => ({ from: startOfDay(today).toISOString(), to: endOfDay(today).toISOString() }),
    [today],
  );
  const { data, isLoading } = useSchedules(range);
  const todos = useMemo(
    () => (data ?? []).filter((s) => s.scheduleType === 'TODO' || s.scheduleType === 'REMINDER'),
    [data],
  );

  return (
    <>
      <Text style={styles.header}>오늘 할일</Text>
      {isLoading ? (
        <Text style={styles.muted}>불러오는 중…</Text>
      ) : todos.length === 0 ? (
        <Text style={styles.muted}>오늘 할일이 없어요.</Text>
      ) : (
        todos.map((t) => (
          <Pressable key={t.id} style={styles.row} onPress={() => toggleMut.mutate(t.id)} hitSlop={8}>
            <Ionicons
              name={t.isDone ? 'checkmark-circle' : 'ellipse-outline'}
              size={20}
              color={t.isDone ? StandbyColors.success : StandbyColors.textMuted}
            />
            <Text
              style={[styles.title, t.isDone && { textDecorationLine: 'line-through', color: StandbyColors.textMuted }]}
              numberOfLines={1}>
              {t.title}
            </Text>
          </Pressable>
        ))
      )}
    </>
  );
}

const styles = StyleSheet.create({
  header: { fontSize: 13, fontWeight: '600', color: StandbyColors.textSecondary, marginBottom: 8 },
  muted: { color: StandbyColors.textMuted, fontSize: 14 },
  row: { flexDirection: 'row', gap: 8, alignItems: 'center', paddingVertical: 4 },
  title: { flex: 1, fontSize: 15, color: StandbyColors.text },
});
