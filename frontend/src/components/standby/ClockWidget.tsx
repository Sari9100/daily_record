import { useEffect, useMemo, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { endOfDay, format, startOfDay } from 'date-fns';
import { Ionicons } from '@expo/vector-icons';

import { useSchedules } from '@/api/schedule';
import { findNextOrCurrentEvent } from '@/domain/scheduleStatus';
import { StandbyColors } from './theme';

const WEEKDAY_LABEL = ['일', '월', '화', '수', '목', '금', '토'];
const FOCUS_MINUTES = 25;
const BREAK_MINUTES = 5;

type TimerPhase = 'idle' | 'focus' | 'break';

export function ClockWidget() {
  const [now, setNow] = useState(() => new Date());

  useEffect(() => {
    const timer = setInterval(() => setNow(new Date()), 1000);
    return () => clearInterval(timer);
  }, []);

  const range = useMemo(
    () => ({ from: startOfDay(now).toISOString(), to: endOfDay(now).toISOString() }),
    [now],
  );
  const { data } = useSchedules(range, { refetchInterval: 5 * 60_000, refetchOnWindowFocus: true });
  const nextInfo = useMemo(() => findNextOrCurrentEvent(data ?? [], now), [data, now]);

  const [phase, setPhase] = useState<TimerPhase>('idle');
  const [secondsLeft, setSecondsLeft] = useState(FOCUS_MINUTES * 60);

  useEffect(() => {
    if (phase === 'idle') return;
    if (secondsLeft <= 0) {
      setPhase(phase === 'focus' ? 'break' : 'idle');
      setSecondsLeft(phase === 'focus' ? BREAK_MINUTES * 60 : FOCUS_MINUTES * 60);
      return;
    }
    const t = setTimeout(() => setSecondsLeft((s) => s - 1), 1000);
    return () => clearTimeout(t);
  }, [phase, secondsLeft]);

  const startTimer = () => {
    setPhase('focus');
    setSecondsLeft(FOCUS_MINUTES * 60);
  };
  const pauseTimer = () => setPhase('idle');
  const resetTimer = () => {
    setPhase('idle');
    setSecondsLeft(FOCUS_MINUTES * 60);
  };

  return (
    <View style={styles.wrap}>
      <Text style={styles.time}>{format(now, 'HH:mm:ss')}</Text>
      <Text style={styles.date}>
        {format(now, 'yyyy-MM-dd')} ({WEEKDAY_LABEL[now.getDay()]})
      </Text>
      <Text style={styles.nextLine} numberOfLines={1}>
        {nextLineText(nextInfo)}
      </Text>

      <View style={styles.timerRow}>
        {phase === 'idle' ? (
          <Pressable onPress={startTimer} hitSlop={8} style={styles.timerBtn}>
            <Ionicons name="play-circle-outline" size={20} color={StandbyColors.textSecondary} />
          </Pressable>
        ) : (
          <>
            <Text style={styles.timerLabel}>
              {phase === 'focus' ? '집중' : '휴식'} {formatMMSS(secondsLeft)}
            </Text>
            <Pressable onPress={pauseTimer} hitSlop={8} style={styles.timerBtn}>
              <Ionicons name="pause-circle-outline" size={18} color={StandbyColors.textSecondary} />
            </Pressable>
            <Pressable onPress={resetTimer} hitSlop={8} style={styles.timerBtn}>
              <Ionicons name="refresh-circle-outline" size={18} color={StandbyColors.textSecondary} />
            </Pressable>
          </>
        )}
      </View>
    </View>
  );
}

function nextLineText(info: ReturnType<typeof findNextOrCurrentEvent>): string {
  if (!info) return '오늘 남은 일정 없음';
  if (info.status === 'current') return `진행 중: ${info.event.title} · 종료까지 ${info.minutesLeft}분`;
  const timeStr = info.event.startedAt ? format(new Date(info.event.startedAt), 'HH:mm') : '';
  return `다음: ${timeStr} ${info.event.title} · ${info.minutesLeft}분 후`;
}

function formatMMSS(totalSeconds: number): string {
  const m = Math.floor(totalSeconds / 60);
  const s = totalSeconds % 60;
  return `${m}:${s.toString().padStart(2, '0')}`;
}

const styles = StyleSheet.create({
  wrap: { flex: 1, alignItems: 'center', justifyContent: 'center', gap: 8 },
  time: { fontSize: 48, fontWeight: '700', fontVariant: ['tabular-nums'], color: StandbyColors.text },
  date: { fontSize: 16, color: StandbyColors.textSecondary },
  nextLine: { fontSize: 13, color: StandbyColors.textMuted, marginTop: 4 },
  timerRow: { flexDirection: 'row', alignItems: 'center', gap: 6, marginTop: 10 },
  timerBtn: { padding: 2 },
  timerLabel: { fontSize: 13, color: StandbyColors.textSecondary, fontVariant: ['tabular-nums'] },
});
