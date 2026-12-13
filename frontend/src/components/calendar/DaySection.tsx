import { useMemo } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { useRouter } from 'expo-router';
import { format, parse, parseISO } from 'date-fns';
import { ko } from 'date-fns/locale';

import { EmptyState } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useQuickAddStore } from '@/store/quickAdd';
import { DayItemRow, type DayRowItem } from './DayItemRow';
import type { DayBucket } from './useCalendarMonth';

function timeKey(s: string | null): string {
  return s ?? '';
}

/** 그날 항목을 시간순으로 섞는다(종일·시각없음은 맨 앞) — `DaySection`과 `CalendarFeed`가 같이 쓴다. */
export function buildDayRows(bucket: DayBucket): { key: string; sortKey: string; row: DayRowItem }[] {
  const rows: { key: string; sortKey: string; row: DayRowItem }[] = [];
  for (const s of bucket.schedules) {
    const sortKey = s.allDay || !s.startedAt ? '' : format(parseISO(s.startedAt), 'HH:mm');
    rows.push({ key: `s-${s.id}`, sortKey, row: { kind: 'SCHEDULE', schedule: s } });
  }
  for (const t of bucket.transactions) {
    rows.push({ key: `t-${t.id}`, sortKey: format(parseISO(t.occurredAt), 'HH:mm'), row: { kind: 'TRANSACTION', transaction: t } });
  }
  for (const d of bucket.diaries) {
    rows.push({ key: `d-${d.id}`, sortKey: timeKey(d.time), row: { kind: 'DIARY', item: d } });
  }
  return rows.sort((a, b) => a.sortKey.localeCompare(b.sortKey));
}

/** 모바일 날짜 섹션(Z9) — 달력 아래 `surface` 카드(모달 아님), 그날 항목을 시간순 통합. */
export function DaySection({ date, bucket }: { date: string; bucket: DayBucket }) {
  const theme = useTheme();
  const router = useRouter();
  const openForDate = useQuickAddStore((s) => s.openForDate);

  const rows = useMemo(() => buildDayRows(bucket), [bucket]);
  const label = format(parse(date, 'yyyy-MM-dd', new Date()), 'M월 d일 (E)', { locale: ko });

  const openItem = (row: DayRowItem) => {
    if (row.kind === 'SCHEDULE') router.push({ pathname: '/schedule/[id]', params: { id: row.schedule.id } });
    else if (row.kind === 'TRANSACTION') router.push({ pathname: '/transaction/[id]', params: { id: row.transaction.id } });
    else router.push({ pathname: '/diary/[id]', params: { id: row.item.id } });
  };

  return (
    <View style={[styles.sheet, { backgroundColor: theme.surface }]}>
      <View style={styles.head}>
        <Text style={[styles.title, { color: theme.text }]}>{label}</Text>
        <Pressable onPress={() => openForDate(date)} hitSlop={8}>
          <Text style={[styles.add, { color: theme.primaryInk }]}>＋ 추가</Text>
        </Pressable>
      </View>

      {bucket.events.length > 0 && (
        <View style={styles.eventRow}>
          {bucket.events.map((e) => (
            <Pressable key={e.id} onPress={() => router.push({ pathname: '/collection/[id]', params: { id: e.id } })}>
              <Text style={[styles.eventTag, { color: theme.primaryInk, backgroundColor: theme.primarySurface }]}>{e.name}</Text>
            </Pressable>
          ))}
        </View>
      )}

      {rows.length === 0 ? (
        <EmptyState text="이 날짜엔 기록이 없어요." />
      ) : (
        rows.map(({ key, row }) => <DayItemRow key={key} item={row} onPress={() => openItem(row)} />)
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  sheet: { borderTopLeftRadius: 20, borderTopRightRadius: 20, padding: Spacing.three, gap: Spacing.one },
  head: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  title: { fontSize: 16, fontWeight: '700' },
  add: { fontSize: 14, fontWeight: '600' },
  eventRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 8, marginTop: 4, marginBottom: 4 },
  eventTag: { fontSize: 12, fontWeight: '600', paddingHorizontal: 8, height: 22, lineHeight: 22, borderRadius: 11, overflow: 'hidden' },
});
