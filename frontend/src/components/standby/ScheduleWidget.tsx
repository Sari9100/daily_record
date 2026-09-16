import { useEffect, useMemo, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { endOfDay, format, parseISO, startOfDay } from 'date-fns';

import { Card, EmptyState } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useSchedules } from '@/api/schedule';
import type { Schedule } from '@/domain/schedule';

function timeLabel(s: Schedule): string {
  if (s.allDay) return '종일';
  return s.startedAt ? format(parseISO(s.startedAt), 'HH:mm') : '';
}

export function ScheduleWidget() {
  const theme = useTheme();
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
  const events = useMemo(() => (data ?? []).filter((s) => s.scheduleType === 'EVENT'), [data]);

  return (
    <Card style={styles.card}>
      <Text style={[styles.header, { color: theme.textSecondary }]}>오늘 일정</Text>
      {isLoading ? (
        <Text style={{ color: theme.textMuted }}>불러오는 중…</Text>
      ) : events.length === 0 ? (
        <EmptyState text="오늘 일정이 없어요." />
      ) : (
        events.map((s) => (
          <View key={s.id} style={styles.row}>
            <Text style={[styles.time, { color: theme.textSecondary }]}>{timeLabel(s)}</Text>
            <Text style={[styles.title, { color: theme.text }]} numberOfLines={1}>
              {s.title}
            </Text>
          </View>
        ))
      )}
    </Card>
  );
}

const styles = StyleSheet.create({
  card: { padding: Spacing.three, gap: Spacing.two },
  header: { fontSize: 13, fontWeight: '600' },
  row: { flexDirection: 'row', gap: Spacing.two, alignItems: 'center' },
  time: { width: 44, fontSize: 13 },
  title: { flex: 1, fontSize: 15 },
});
