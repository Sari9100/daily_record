import { useMemo, useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';
import { endOfMonth, format, startOfMonth, subMonths } from 'date-fns';

import { Card, ErrorState } from '@/components/ui';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useStatistics } from '@/api/ledger';
import type { CategoryStat } from '@/domain/ledger';

function won(n: number): string {
  return Math.round(n).toLocaleString('ko-KR');
}

type MonthBar = { key: string; label: string; expense: number; isSelected: boolean };

/**
 * 통계 세그먼트 본문(UX-3 §2.4, 목업 D3). `app/statistics.tsx`와 가계부 탭 통계 세그먼트가 공유한다.
 * `month`는 호출부(가계부 탭에서는 내역과 공유, `/statistics` 라우트에서는 자체 상태)가 들고 있는다.
 * `onSelectCategory`가 있을 때만 카테고리 막대를 누를 수 있다(탭 세그먼트 전환은 호출부 몫).
 */
export function StatisticsView({
  month,
  onSelectCategory,
}: {
  month: Date;
  onSelectCategory?: (categoryId: number, name: string) => void;
}) {
  const theme = useTheme();
  const [tableOpen, setTableOpen] = useState(false);
  const [hoveredMonth, setHoveredMonth] = useState<string | null>(null);

  const params = useMemo(
    () => ({ from: startOfMonth(month).toISOString(), to: endOfMonth(month).toISOString() }),
    [month],
  );
  const { data, isLoading, isError, error, refetch } = useStatistics(params);

  const sixMonthParams = useMemo(
    () => ({ from: startOfMonth(subMonths(month, 5)).toISOString(), to: endOfMonth(month).toISOString() }),
    [month],
  );
  const sixMonthQ = useStatistics(sixMonthParams);

  const categories: CategoryStat[] = useMemo(() => {
    const list = (data?.byCategory ?? []).filter((c) => c.type === 'EXPENSE');
    return [...list].sort((a, b) => b.amount - a.amount);
  }, [data?.byCategory]);
  const maxCat = categories.reduce((m, c) => Math.max(m, c.amount), 0);

  const monthBars: MonthBar[] = useMemo(() => {
    const byMonthKey = new Map((sixMonthQ.data?.byMonth ?? []).map((m) => [m.month, m.expense]));
    const selectedKey = format(month, 'yyyy-MM');
    const bars: MonthBar[] = [];
    for (let i = 5; i >= 0; i--) {
      const d = subMonths(month, i);
      const key = format(d, 'yyyy-MM');
      bars.push({ key, label: format(d, 'M월'), expense: byMonthKey.get(key) ?? 0, isSelected: key === selectedKey });
    }
    return bars;
  }, [sixMonthQ.data?.byMonth, month]);
  const maxMonth = monthBars.reduce((m, b) => Math.max(m, b.expense), 0);

  if (isLoading) {
    return (
      <View style={styles.center}>
        <ActivityIndicator />
      </View>
    );
  }
  if (isError) {
    return <ErrorState message={error instanceof Error ? error.message : '통계를 불러오지 못했습니다.'} onRetry={refetch} />;
  }

  return (
    <View style={styles.container}>
      <Card style={styles.heroCard}>
        <Text style={[styles.h3, { color: theme.textSecondary }]}>지출</Text>
        <Text style={[styles.hero, { color: theme.text }]}>
          {won(data?.totalExpense ?? 0)}
          <Text style={[styles.heroUnit, { color: theme.textSecondary }]}>원</Text>
        </Text>
      </Card>

      <Card>
        <Text style={[styles.h3, { color: theme.textSecondary }]}>카테고리별</Text>
        {categories.length === 0 ? (
          <Text style={{ color: theme.textSecondary, fontSize: 14 }}>이번 달 지출 내역이 없어요.</Text>
        ) : (
          <>
            {categories.map((c) => {
              const pressable = c.name != null && !!onSelectCategory;
              const row = (
                <View style={styles.rankRow}>
                  <Text style={[styles.rankName, { color: theme.text }]} numberOfLines={1}>
                    {c.name ?? '미분류'}
                  </Text>
                  <View style={[styles.rankTrack, { borderLeftColor: theme.base }]}>
                    <View
                      style={[
                        styles.rankBar,
                        { backgroundColor: theme.primary, width: maxCat > 0 ? `${(c.amount / maxCat) * 100}%` : 0 },
                      ]}
                    />
                    <Text style={[styles.rankVal, { color: theme.text, fontVariant: ['tabular-nums'] }]}>{won(c.amount)}</Text>
                  </View>
                </View>
              );
              return pressable ? (
                <Pressable key={c.categoryId} onPress={() => onSelectCategory?.(c.categoryId, c.name ?? '')}>
                  {row}
                </Pressable>
              ) : (
                <View key={c.categoryId}>{row}</View>
              );
            })}
            <Text style={[styles.noteLine, { color: theme.textSecondary }]}>막대를 누르면 해당 카테고리의 내역으로 이동해요.</Text>
          </>
        )}
      </Card>

      <Card>
        <Text style={[styles.h3, { color: theme.textSecondary }]}>월별 지출 (최근 6개월)</Text>
        <View style={[styles.plot, { borderBottomColor: theme.base }]}>
          {monthBars.map((b) => {
            const height = maxMonth > 0 ? Math.max(b.expense > 0 ? 6 : 0, (b.expense / maxMonth) * 120) : 0;
            const hovered = hoveredMonth === b.key;
            return (
              <View key={b.key} style={styles.plotCol}>
                {hovered && (
                  <View style={[styles.tooltip, { backgroundColor: theme.text }]}>
                    <Text style={[styles.tooltipText, { color: theme.background }]} numberOfLines={1}>
                      {b.label} · {won(b.expense)}원
                    </Text>
                  </View>
                )}
                {b.isSelected && (
                  <Text style={[styles.plotLabel, { color: theme.text }]}>{Math.round(b.expense / 10000)}만</Text>
                )}
                <Pressable
                  onHoverIn={() => setHoveredMonth(b.key)}
                  onHoverOut={() => setHoveredMonth(null)}
                  style={[
                    styles.bar,
                    { height, backgroundColor: b.isSelected ? theme.primary : theme.barContext },
                  ]}
                />
              </View>
            );
          })}
        </View>
        <View style={styles.xlabels}>
          {monthBars.map((b) => (
            <Text key={b.key} style={[styles.xlabel, { color: theme.textSecondary }]}>
              {b.label}
            </Text>
          ))}
        </View>
      </Card>

      <Card>
        <Pressable onPress={() => setTableOpen((v) => !v)}>
          <Text style={[styles.tableToggle, { color: theme.primaryInk }]}>표로 보기</Text>
        </Pressable>
        {tableOpen && (
          <View style={styles.table}>
            <View style={[styles.tableHeadRow, { borderBottomColor: theme.grid }]}>
              <Text style={[styles.tableHeadCell, styles.tableGrow, { color: theme.textSecondary }]}>카테고리</Text>
              <Text style={[styles.tableHeadCell, { color: theme.textSecondary }]}>금액</Text>
            </View>
            {categories.map((c) => (
              <View key={c.categoryId} style={[styles.tableRow, { borderBottomColor: theme.grid }]}>
                <Text style={[styles.tableCell, styles.tableGrow, { color: theme.text }]} numberOfLines={1}>
                  {c.name ?? '미분류'}
                </Text>
                <Text style={[styles.tableCell, { color: theme.text, fontVariant: ['tabular-nums'] }]}>{won(c.amount)}</Text>
              </View>
            ))}
            <View style={[styles.tableHeadRow, { borderBottomColor: theme.grid }]}>
              <Text style={[styles.tableHeadCell, styles.tableGrow, { color: theme.textSecondary }]}>월</Text>
              <Text style={[styles.tableHeadCell, { color: theme.textSecondary }]}>지출</Text>
            </View>
            {monthBars.map((b) => (
              <View key={b.key} style={[styles.tableRow, { borderBottomColor: theme.grid }]}>
                <Text style={[styles.tableCell, styles.tableGrow, { color: theme.text }]}>{b.label}</Text>
                <Text style={[styles.tableCell, { color: theme.text, fontVariant: ['tabular-nums'] }]}>{won(b.expense)}</Text>
              </View>
            ))}
          </View>
        )}
      </Card>
    </View>
  );
}

const styles = StyleSheet.create({
  container: { padding: Spacing.three, gap: Spacing.three },
  center: { paddingVertical: 60, alignItems: 'center' },
  heroCard: { gap: 4 },
  h3: { fontSize: 14, fontWeight: '600', marginBottom: 8 },
  hero: { fontSize: 48, fontWeight: '700', letterSpacing: -0.03 },
  heroUnit: { fontSize: 22, fontWeight: '600' },
  rankRow: { flexDirection: 'row', alignItems: 'center', gap: 10, paddingVertical: 5 },
  rankName: { width: 62, fontSize: 14 },
  rankTrack: { flex: 1, flexDirection: 'row', alignItems: 'center', gap: 8, height: 20, borderLeftWidth: 1, paddingLeft: 8 },
  rankBar: { height: 16, borderTopRightRadius: 4, borderBottomRightRadius: 4 },
  rankVal: { fontSize: 13 },
  noteLine: { fontSize: 12, marginTop: 6 },
  plot: { height: 150, flexDirection: 'row', alignItems: 'flex-end', justifyContent: 'space-around', borderBottomWidth: 1, marginTop: 10 },
  plotCol: { alignItems: 'center', width: 36, justifyContent: 'flex-end', height: '100%' },
  plotLabel: { fontSize: 12, fontWeight: '700', marginBottom: 2 },
  bar: { width: 24, borderTopLeftRadius: 4, borderTopRightRadius: 4 },
  tooltip: { position: 'absolute', top: -24, paddingHorizontal: 8, paddingVertical: 4, borderRadius: 8, zIndex: 1 },
  tooltipText: { fontSize: 11, fontWeight: '600' },
  xlabels: { flexDirection: 'row', justifyContent: 'space-around', marginTop: 6 },
  xlabel: { fontSize: 12, width: 36, textAlign: 'center' },
  tableToggle: { fontSize: 14, fontWeight: '600' },
  table: { marginTop: 10, gap: 0 },
  tableHeadRow: { flexDirection: 'row', paddingVertical: 6, borderBottomWidth: 1 },
  tableRow: { flexDirection: 'row', paddingVertical: 6, borderBottomWidth: 1 },
  tableHeadCell: { fontSize: 12, fontWeight: '600', textAlign: 'right' },
  tableCell: { fontSize: 12, textAlign: 'right' },
  tableGrow: { flex: 1, textAlign: 'left' },
});
