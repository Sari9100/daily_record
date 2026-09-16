import { useEffect, useState } from 'react';
import { StyleSheet, Text } from 'react-native';
import { format } from 'date-fns';

import { Card } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';

const WEEKDAY_LABEL = ['일', '월', '화', '수', '목', '금', '토'];

export function ClockWidget() {
  const theme = useTheme();
  const [now, setNow] = useState(() => new Date());

  useEffect(() => {
    const timer = setInterval(() => setNow(new Date()), 1000);
    return () => clearInterval(timer);
  }, []);

  return (
    <Card style={styles.card}>
      <Text style={[styles.time, { color: theme.text }]}>{format(now, 'HH:mm:ss')}</Text>
      <Text style={[styles.date, { color: theme.textSecondary }]}>
        {format(now, 'yyyy-MM-dd')} ({WEEKDAY_LABEL[now.getDay()]})
      </Text>
    </Card>
  );
}

const styles = StyleSheet.create({
  card: { padding: Spacing.four, alignItems: 'center', gap: Spacing.one },
  time: { fontSize: 48, fontWeight: '700', fontVariant: ['tabular-nums'] },
  date: { fontSize: 16 },
});
