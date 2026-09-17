import { useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { format } from 'date-fns';

import { StandbyColors } from './theme';

const WEEKDAY_LABEL = ['일', '월', '화', '수', '목', '금', '토'];

export function ClockWidget() {
  const [now, setNow] = useState(() => new Date());

  useEffect(() => {
    const timer = setInterval(() => setNow(new Date()), 1000);
    return () => clearInterval(timer);
  }, []);

  return (
    <View style={styles.wrap}>
      <Text style={styles.time}>{format(now, 'HH:mm:ss')}</Text>
      <Text style={styles.date}>
        {format(now, 'yyyy-MM-dd')} ({WEEKDAY_LABEL[now.getDay()]})
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: { flex: 1, alignItems: 'center', justifyContent: 'center', gap: 8 },
  time: { fontSize: 48, fontWeight: '700', fontVariant: ['tabular-nums'], color: StandbyColors.text },
  date: { fontSize: 16, color: StandbyColors.textSecondary },
});
