import { Pressable, StyleSheet, Text, View } from 'react-native';
import {
  differenceInCalendarDays,
  eachDayOfInterval,
  endOfMonth,
  endOfWeek,
  format,
  isSameDay,
  isSameMonth,
  parseISO,
  startOfMonth,
  startOfWeek,
} from 'date-fns';

import { Radius } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { formatWon } from '@/lib/amount';
import type { Collection } from '@/domain/collection';
import type { Schedule } from '@/domain/schedule';
import type { CalendarLayers, DayBucket } from './useCalendarMonth';
import type { MonthBar } from './MonthGrid';

const WEEKDAYS = ['일', '월', '화', '수', '목', '금', '토'];
const MAX_CHIPS = 3;

type Chip = { key: string; label: string; color: string; time?: string };
type PlacedBar = MonthBar & { startCol: number; span: number; lane: number };

function scheduleTime(s: Schedule): string | undefined {
  if (s.allDay) return undefined;
  return s.startedAt ? format(parseISO(s.startedAt), 'HH:mm') : undefined;
}

function placeBarsForWeek(bars: MonthBar[], weekKeys: string[]): PlacedBar[] {
  const weekStart = weekKeys[0];
  const weekEnd = weekKeys[6];
  const clipped = bars
    .map((b) => {
      const s = b.startDate < weekStart ? weekStart : b.startDate;
      const e = b.endDate > weekEnd ? weekEnd : b.endDate;
      if (s > e) return null;
      const startCol = weekKeys.indexOf(s);
      const endCol = weekKeys.indexOf(e);
      if (startCol === -1 || endCol === -1) return null;
      return { ...b, startCol, span: endCol - startCol + 1 };
    })
    .filter((b): b is MonthBar & { startCol: number; span: number } => b != null)
    .sort((a, b) => a.startCol - b.startCol || b.span - a.span);

  const laneEndCol: number[] = [];
  return clipped.map((b) => {
    let lane = laneEndCol.findIndex((end) => end < b.startCol);
    if (lane === -1) {
      lane = laneEndCol.length;
      laneEndCol.push(b.startCol + b.span - 1);
    } else {
      laneEndCol[lane] = b.startCol + b.span - 1;
    }
    return { ...b, lane };
  });
}

/** 데스크톱 큰 칸(Z10) — 일정·기록 칩 + 지출 합계. 가계부·StandBy의 `MonthGrid`와 별개(모바일 전용). */
export function BigMonthGrid({
  month,
  getBucket,
  bars,
  events,
  layers,
  scheduleColor,
  selectedDate,
  onSelectDate,
  onPressBar,
  onPressEvent,
}: {
  month: Date;
  getBucket: (date: string) => DayBucket;
  bars: MonthBar[];
  events: Collection[];
  layers: CalendarLayers;
  /** [Z3] 일정 색(첫 subject→participant→accent) — `useCalendarMonth`가 모바일 점과 같은 규칙으로 계산한다. */
  scheduleColor: (s: Schedule) => string;
  selectedDate: string | null;
  onSelectDate: (date: string) => void;
  onPressBar: (id: string) => void;
  onPressEvent: (id: number) => void;
}) {
  const theme = useTheme();

  const gridStart = startOfWeek(startOfMonth(month));
  const gridEnd = endOfWeek(endOfMonth(month));
  const days = eachDayOfInterval({ start: gridStart, end: gridEnd });
  const weeks: Date[][] = [];
  for (let i = 0; i < days.length; i += 7) weeks.push(days.slice(i, i + 7));

  const eventDday = (eventId: string): string | null => {
    const id = Number(eventId.replace('event-', ''));
    const c = events.find((e) => e.id === id);
    if (!c || c.status !== 'ONGOING' || !c.startedAt) return null;
    const diff = differenceInCalendarDays(new Date(), parseISO(c.startedAt));
    return diff <= 0 ? '(오늘 시작)' : `(D+${diff})`;
  };

  return (
    <View>
      <View style={styles.weekdayRow}>
        {WEEKDAYS.map((w) => (
          <Text key={w} style={[styles.weekday, { color: theme.textMuted }]}>
            {w}
          </Text>
        ))}
      </View>

      {weeks.map((week, wi) => {
        const weekKeys = week.map((d) => format(d, 'yyyy-MM-dd'));
        const placed = placeBarsForWeek(bars, weekKeys);

        return (
          <View key={wi}>
            <View style={styles.row}>
              {week.map((day) => {
                const key = format(day, 'yyyy-MM-dd');
                const inMonth = isSameMonth(day, month);
                const selected = selectedDate === key;
                const today = isSameDay(day, new Date());
                const bucket = getBucket(key);

                const scheduleChips: Chip[] = layers.schedule
                  ? bucket.schedules.map((s) => ({
                      key: `s-${s.id}`,
                      label: s.title,
                      color: scheduleColor(s),
                      time: scheduleTime(s),
                    }))
                  : [];
                const diaryChips: Chip[] =
                  layers.diary && bucket.diaries.length > 0
                    ? [
                        {
                          key: 'd',
                          label: bucket.diaries.length === 1 ? `📷 ${bucket.diaries[0].title ?? '기록'}` : `📷 기록 ${bucket.diaries.length}`,
                          color: theme.primaryInk,
                        },
                      ]
                    : [];
                const chips = [...scheduleChips, ...diaryChips];
                const shownChips = chips.slice(0, MAX_CHIPS);
                const extra = chips.length - shownChips.length;

                const expenseSum = layers.expense
                  ? bucket.transactions.filter((t) => t.transactionType === 'EXPENSE').reduce((sum, t) => sum + (t.amount ?? 0), 0)
                  : 0;

                return (
                  <Pressable key={key} style={[styles.cell, { borderColor: theme.grid }, selected && { borderColor: theme.primary, borderWidth: 2 }]} onPress={() => onSelectDate(key)}>
                    <View style={[styles.dayNum, today && { backgroundColor: theme.primary, borderRadius: 10 }]}>
                      <Text style={[styles.dayNumText, { color: today ? '#fff' : inMonth ? theme.text : theme.textMuted }]}>{format(day, 'd')}</Text>
                    </View>
                    {shownChips.map((c) => (
                      <View key={c.key} style={[styles.chip, { borderLeftColor: c.color }]}>
                        <Text numberOfLines={1} style={[styles.chipText, { color: theme.text }]}>
                          {c.label}
                          {c.time ? ` ${c.time}` : ''}
                        </Text>
                      </View>
                    ))}
                    {extra > 0 && <Text style={[styles.extra, { color: theme.textSecondary }]}>+{extra}</Text>}
                    {expenseSum > 0 && <Text style={[styles.sum, { color: theme.danger }]}>-{formatWon(expenseSum)}</Text>}
                  </Pressable>
                );
              })}
            </View>

            {placed.map((bar) => {
              const bg = typeof bar.color === 'string' ? bar.color : bar.color.bg;
              const fg = typeof bar.color === 'string' ? '#fff' : bar.color.fg;
              const dday = eventDday(bar.id);
              return (
                <View key={bar.id} style={styles.barRow}>
                  <View style={{ marginLeft: `${(bar.startCol / 7) * 100}%`, width: `${(bar.span / 7) * 100}%` }}>
                    <Pressable onPress={() => onPressBar(bar.id)} style={[styles.bar, { backgroundColor: bg }]}>
                      <Text numberOfLines={1} style={[styles.barLabel, { color: fg }]}>
                        {bar.label}
                        {dday ? ` ${dday}` : ''}
                      </Text>
                    </Pressable>
                  </View>
                </View>
              );
            })}
          </View>
        );
      })}
    </View>
  );
}

const styles = StyleSheet.create({
  weekdayRow: { flexDirection: 'row' },
  weekday: { flex: 1, textAlign: 'center', fontSize: 12, fontWeight: '600', paddingVertical: 4 },
  row: { flexDirection: 'row' },
  cell: { flex: 1, minHeight: 92, borderWidth: 1, padding: 4, gap: 2 },
  dayNum: { width: 20, height: 20, alignItems: 'center', justifyContent: 'center' },
  dayNumText: { fontSize: 13, fontWeight: '600' },
  chip: { borderLeftWidth: 3, paddingLeft: 4 },
  chipText: { fontSize: 11 },
  extra: { fontSize: 10 },
  sum: { fontSize: 11, fontWeight: '700', marginTop: 'auto' },
  barRow: { height: 18, marginTop: -4 },
  bar: { height: 15, borderRadius: Radius.sm / 2, justifyContent: 'center', paddingHorizontal: 4 },
  barLabel: { fontSize: 10, fontWeight: '600' },
});
