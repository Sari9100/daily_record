import { useEffect, useMemo, useState } from 'react';
import { Pressable, StyleSheet, Text } from 'react-native';
import { endOfDay, startOfDay } from 'date-fns';
import { Ionicons } from '@expo/vector-icons';

import { Card, EmptyState } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useSchedules, useToggleDone } from '@/api/schedule';

export function TodoWidget() {
  const theme = useTheme();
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
    <Card style={styles.card}>
      <Text style={[styles.header, { color: theme.textSecondary }]}>오늘 할일</Text>
      {isLoading ? (
        <Text style={{ color: theme.textMuted }}>불러오는 중…</Text>
      ) : todos.length === 0 ? (
        <EmptyState text="오늘 할일이 없어요." />
      ) : (
        todos.map((t) => (
          <Pressable key={t.id} style={styles.row} onPress={() => toggleMut.mutate(t.id)} hitSlop={8}>
            <Ionicons
              name={t.isDone ? 'checkmark-circle' : 'ellipse-outline'}
              size={20}
              color={t.isDone ? theme.success : theme.textMuted}
            />
            <Text
              style={[
                styles.title,
                { color: theme.text },
                t.isDone && { textDecorationLine: 'line-through', color: theme.textMuted },
              ]}
              numberOfLines={1}>
              {t.title}
            </Text>
          </Pressable>
        ))
      )}
    </Card>
  );
}

const styles = StyleSheet.create({
  card: { padding: Spacing.three, gap: Spacing.two },
  header: { fontSize: 13, fontWeight: '600' },
  row: { flexDirection: 'row', gap: Spacing.two, alignItems: 'center', paddingVertical: 4 },
  title: { flex: 1, fontSize: 15 },
});
