import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { useRouter } from 'expo-router';
import { format, parse, parseISO } from 'date-fns';
import { ko } from 'date-fns/locale';

import { Button } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useQuickAddStore } from '@/store/quickAdd';
import { formatWon } from '@/lib/amount';
import { DayItemRow, type DayRowItem } from './DayItemRow';
import type { DayBucket } from './useCalendarMonth';

function GroupHead({ label }: { label: string }) {
  const theme = useTheme();
  return <Text style={[styles.groupHead, { color: theme.textSecondary }]}>{label}</Text>;
}

/** 데스크톱 날짜 패널(Z11) — 종류별 묶음(일정/지출·합계/기록/이벤트), 패널 본문은 `key={selectedDate}`로 마운트. */
export function DayPanel({ date, bucket }: { date: string; bucket: DayBucket }) {
  const theme = useTheme();
  const router = useRouter();
  const openForDate = useQuickAddStore((s) => s.openForDate);

  const schedules = [...bucket.schedules].sort((a, b) => {
    const ta = a.allDay || !a.startedAt ? '' : format(parseISO(a.startedAt), 'HH:mm');
    const tb = b.allDay || !b.startedAt ? '' : format(parseISO(b.startedAt), 'HH:mm');
    return ta.localeCompare(tb);
  });
  const expenses = bucket.transactions.filter((t) => t.transactionType === 'EXPENSE').sort((a, b) => a.occurredAt.localeCompare(b.occurredAt));
  const otherTx = bucket.transactions.filter((t) => t.transactionType !== 'EXPENSE').sort((a, b) => a.occurredAt.localeCompare(b.occurredAt));
  const expenseSum = expenses.reduce((sum, t) => sum + (t.amount ?? 0), 0);
  const diaries = [...bucket.diaries].sort((a, b) => (a.time ?? '').localeCompare(b.time ?? ''));

  const openItem = (row: DayRowItem) => {
    if (row.kind === 'SCHEDULE') router.push({ pathname: '/schedule/[id]', params: { id: row.schedule.id } });
    else if (row.kind === 'TRANSACTION') router.push({ pathname: '/transaction/[id]', params: { id: row.transaction.id } });
    else router.push({ pathname: '/diary/[id]', params: { id: row.item.id } });
  };

  const isEmpty = schedules.length === 0 && bucket.transactions.length === 0 && diaries.length === 0 && bucket.events.length === 0;
  const label = format(parse(date, 'yyyy-MM-dd', new Date()), 'M월 d일 (E)', { locale: ko });

  return (
    <View style={styles.body}>
      <View style={styles.head}>
        <Text style={[styles.title, { color: theme.text }]}>{label}</Text>
        <Button label="＋ 추가" size="sm" onPress={() => openForDate(date)} />
      </View>

      <ScrollView style={styles.scroll} contentContainerStyle={styles.scrollContent}>
      {isEmpty ? (
        <Text style={[styles.emptyText, { color: theme.textSecondary }]}>이 날짜엔 기록이 없어요.</Text>
      ) : (
        <>
          {schedules.length > 0 && (
            <View>
              <GroupHead label="일정" />
              {schedules.map((s) => (
                <DayItemRow key={s.id} item={{ kind: 'SCHEDULE', schedule: s }} onPress={() => openItem({ kind: 'SCHEDULE', schedule: s })} showFullSync />
              ))}
            </View>
          )}

          {expenses.length > 0 && (
            <View>
              <GroupHead label={`지출 · 합계 -${formatWon(expenseSum)}`} />
              {expenses.map((t) => (
                <DayItemRow key={t.id} item={{ kind: 'TRANSACTION', transaction: t }} onPress={() => openItem({ kind: 'TRANSACTION', transaction: t })} />
              ))}
            </View>
          )}
          {otherTx.length > 0 && (
            <View>
              {expenses.length === 0 && <GroupHead label="지출" />}
              {otherTx.map((t) => (
                <DayItemRow key={t.id} item={{ kind: 'TRANSACTION', transaction: t }} onPress={() => openItem({ kind: 'TRANSACTION', transaction: t })} />
              ))}
            </View>
          )}

          {diaries.length > 0 && (
            <View>
              <GroupHead label="기록" />
              {diaries.map((d) => (
                <DayItemRow key={d.id} item={{ kind: 'DIARY', item: d }} onPress={() => openItem({ kind: 'DIARY', item: d })} />
              ))}
            </View>
          )}

          {bucket.events.length > 0 && (
            <View>
              <GroupHead label="이벤트" />
              <View style={styles.eventRow}>
                {bucket.events.map((e) => (
                  <Pressable key={e.id} onPress={() => router.push({ pathname: '/collection/[id]', params: { id: e.id } })}>
                    <Text style={[styles.eventTag, { color: theme.primaryInk, backgroundColor: theme.primarySurface }]}>{e.name}</Text>
                  </Pressable>
                ))}
              </View>
            </View>
          )}
        </>
      )}
      </ScrollView>
    </View>
  );
}

const styles = StyleSheet.create({
  body: { flex: 1, padding: Spacing.three, gap: Spacing.three },
  head: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  scroll: { flex: 1 },
  scrollContent: { gap: Spacing.three, paddingBottom: Spacing.four },
  title: { fontSize: 18, fontWeight: '700' },
  emptyText: { fontSize: 14 },
  groupHead: { fontSize: 13, fontWeight: '700', marginBottom: 4 },
  eventRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  eventTag: { fontSize: 12, fontWeight: '600', paddingHorizontal: 8, height: 22, lineHeight: 22, borderRadius: 11, overflow: 'hidden' },
});
