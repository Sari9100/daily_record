import { useMemo } from 'react';
import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { useRouter } from 'expo-router';
import { format, isSameMonth, parse, parseISO } from 'date-fns';
import { ko } from 'date-fns/locale';

import { EmptyState } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { buildDayRows } from './DaySection';
import { DayItemRow, type DayRowItem } from './DayItemRow';
import type { DayBucket } from './useCalendarMonth';

/** [Z13] 그 달 일정·지출·기록을 날짜별로 통합(예전 홈 타임라인 + 일정 목록 대체). 기본 오름차순. */
export function CalendarFeed({
  month,
  buckets,
  sortOrder,
  transactionsCapped,
}: {
  month: Date;
  buckets: Map<string, DayBucket>;
  sortOrder: 'asc' | 'desc';
  transactionsCapped: boolean;
}) {
  const theme = useTheme();
  const router = useRouter();

  const days = useMemo(() => {
    const inMonth = [...buckets.values()]
      .filter((b) => isSameMonth(parse(b.date, 'yyyy-MM-dd', new Date()), month))
      .filter((b) => b.schedules.length > 0 || b.transactions.length > 0 || b.diaries.length > 0 || b.events.length > 0);
    return [...inMonth].sort((a, b) => (sortOrder === 'asc' ? a.date.localeCompare(b.date) : b.date.localeCompare(a.date)));
  }, [buckets, month, sortOrder]);

  const openItem = (row: DayRowItem) => {
    if (row.kind === 'SCHEDULE') router.push({ pathname: '/schedule/[id]', params: { id: row.schedule.id } });
    else if (row.kind === 'TRANSACTION') router.push({ pathname: '/transaction/[id]', params: { id: row.transaction.id } });
    else router.push({ pathname: '/diary/[id]', params: { id: row.item.id } });
  };

  if (days.length === 0) {
    return <EmptyState text={'이번 달 기록이 없어요. ＋로 추가해 보세요.'} />;
  }

  return (
    <ScrollView contentContainerStyle={styles.list}>
      {days.map((bucket) => {
        const rows = buildDayRows(bucket);
        const startEvents = bucket.events.filter((e) => e.startedAt && format(parseISO(e.startedAt), 'yyyy-MM-dd') === bucket.date);
        return (
          <View key={bucket.date} style={styles.dayBlock}>
            <Text style={[styles.dayHeader, { color: theme.text }]}>
              {format(parse(bucket.date, 'yyyy-MM-dd', new Date()), 'M월 d일 (E)', { locale: ko })}
            </Text>
            {startEvents.length > 0 && (
              <View style={styles.eventRow}>
                {startEvents.map((e) => (
                  <Pressable key={e.id} onPress={() => router.push({ pathname: '/collection/[id]', params: { id: e.id } })}>
                    <Text style={[styles.eventTag, { color: theme.primaryInk, backgroundColor: theme.primarySurface }]}>{e.name}</Text>
                  </Pressable>
                ))}
              </View>
            )}
            {rows.map(({ key, row }) => (
              <DayItemRow key={key} item={row} onPress={() => openItem(row)} />
            ))}
          </View>
        );
      })}
      {transactionsCapped && (
        <Pressable onPress={() => router.push('/ledger')}>
          <Text style={[styles.cappedNote, { color: theme.textSecondary }]}>
            이번 달 거래가 많아 200건까지만 보여요 · 가계부에서 전체 보기 ›
          </Text>
        </Pressable>
      )}
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  list: { padding: Spacing.three, gap: Spacing.three, paddingBottom: 96 },
  dayBlock: { gap: 2 },
  dayHeader: { fontSize: 15, fontWeight: '700', marginBottom: 2 },
  eventRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 8, marginBottom: 4 },
  eventTag: { fontSize: 12, fontWeight: '600', paddingHorizontal: 8, height: 22, lineHeight: 22, borderRadius: 11, overflow: 'hidden' },
  cappedNote: { fontSize: 12, textAlign: 'center', paddingVertical: Spacing.two },
});
