import { useEffect, useMemo, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { endOfDay, format, parseISO, startOfDay } from 'date-fns';

import { useSchedules } from '@/api/schedule';
import type { Schedule } from '@/domain/schedule';
import { StandbyColors } from './theme';

function timeLabel(s: Schedule): string {
  if (s.allDay) return '종일';
  return s.startedAt ? format(parseISO(s.startedAt), 'HH:mm') : '';
}

export function ScheduleWidget() {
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
    <View style={styles.wrap}>
      <Text style={styles.header}>오늘 일정</Text>
      {isLoading ? (
        <Text style={styles.muted}>불러오는 중…</Text>
      ) : events.length === 0 ? (
        <Text style={styles.muted}>오늘 일정이 없어요.</Text>
      ) : (
        events.map((s) => (
          <View key={s.id} style={styles.row}>
            <Text style={styles.time}>{timeLabel(s)}</Text>
            <Text style={styles.title} numberOfLines={1}>
              {s.title}
            </Text>
          </View>
        ))
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: { flex: 1, gap: 8 },
  header: { fontSize: 13, fontWeight: '600', color: StandbyColors.textSecondary },
  muted: { color: StandbyColors.textMuted, fontSize: 14 },
  row: { flexDirection: 'row', gap: 8, alignItems: 'center' },
  time: { width: 44, fontSize: 13, color: StandbyColors.textSecondary },
  title: { flex: 1, fontSize: 15, color: StandbyColors.text },
});
