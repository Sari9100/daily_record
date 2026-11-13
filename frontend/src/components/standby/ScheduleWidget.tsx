import { useEffect, useMemo, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { endOfDay, format, parseISO, startOfDay } from 'date-fns';

import { useSchedules } from '@/api/schedule';
import type { Schedule } from '@/domain/schedule';
import { classifyTimedEvent, findNextOrCurrentEvent } from '@/domain/scheduleStatus';
import { useStandbyStore } from '@/store/standby';
import { StandbyColors } from './theme';

const WEEKDAY_LABEL = ['일', '월', '화', '수', '목', '금', '토'];

function timeLabel(s: Schedule): string {
  if (s.allDay) return '종일';
  return s.startedAt ? format(parseISO(s.startedAt), 'HH:mm') : '';
}

function titleFor(dateStr: string, isToday: boolean): string {
  if (isToday) return '오늘 일정';
  const d = parseISO(dateStr);
  return `${format(d, 'M월 d일')} (${WEEKDAY_LABEL[d.getDay()]}) 일정`;
}

export function ScheduleWidget() {
  const selectedDate = useStandbyStore((s) => s.selectedDate);
  const [now, setNow] = useState(() => new Date());
  const isToday = selectedDate === format(now, 'yyyy-MM-dd');

  useEffect(() => {
    if (!isToday) return; // 오늘이 아니면 1초 재계산이 무의미하므로 타이머를 돌리지 않음
    const timer = setInterval(() => setNow(new Date()), 1000);
    return () => clearInterval(timer);
  }, [isToday]);

  const range = useMemo(() => {
    const d = parseISO(selectedDate);
    return { from: startOfDay(d).toISOString(), to: endOfDay(d).toISOString() };
  }, [selectedDate]);
  const { data, isLoading } = useSchedules(range, { refetchInterval: 5 * 60_000, refetchOnWindowFocus: true });

  const events = useMemo(() => {
    const list = (data ?? []).filter((s) => s.scheduleType === 'EVENT');
    return [...list].sort((a, b) => {
      if (a.allDay !== b.allDay) return a.allDay ? -1 : 1;
      if (a.allDay) return 0;
      return (a.startedAt ?? '').localeCompare(b.startedAt ?? '');
    });
  }, [data]);

  const nextInfo = isToday ? findNextOrCurrentEvent(events, now) : null;

  return (
    <View style={styles.wrap}>
      <Text style={styles.header}>{titleFor(selectedDate, isToday)}</Text>
      {isLoading ? (
        <Text style={styles.muted}>불러오는 중…</Text>
      ) : events.length === 0 ? (
        <Text style={styles.muted}>{isToday ? '오늘 일정이 없어요.' : '이 날은 일정이 없어요.'}</Text>
      ) : (
        events.map((s) => {
          const status = isToday ? classifyTimedEvent(s, now) : 'upcoming';
          const isNext = nextInfo?.event.id === s.id;
          return (
            <View key={s.id} style={styles.row}>
              <Text style={[styles.time, status === 'past' && styles.dimmed]}>{timeLabel(s)}</Text>
              <Text
                style={[
                  styles.title,
                  status === 'past' && styles.dimmed,
                  (status === 'current' || isNext) && styles.highlighted,
                ]}
                numberOfLines={1}>
                {s.title}
                {status === 'current'
                  ? ` · 진행 중(종료까지 ${nextInfo!.minutesLeft}분)`
                  : isNext
                    ? ` · ${nextInfo!.minutesLeft}분 후`
                    : ''}
              </Text>
            </View>
          );
        })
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
  dimmed: { color: StandbyColors.textMuted },
  highlighted: { color: StandbyColors.accent, fontWeight: '600' },
});
