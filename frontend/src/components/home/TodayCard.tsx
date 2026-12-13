import { useMemo } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { useRouter } from 'expo-router';
import { format } from 'date-fns';
import { ko } from 'date-fns/locale';

import { Card, MemberAvatar } from '@/components/ui';
import { useDailyExpense } from '@/api/ledger';
import { useSettings } from '@/api/settings';
import { useTimeline } from '@/api/timeline';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { formatWon } from '@/lib/amount';
import type { TimelineItem } from '@/domain/types';
import { CardError } from './CardError';
import { CardHeading } from './CardHeading';
import { SkeletonBlock } from './SkeletonBlock';

const MAX_LINES = 3;

/** 오늘 카드(Y7) — 오늘 일정(최대 3줄, 넘으면 "외 n개") + "오늘 지출"(Y1과 같은 기준). */
export function TodayCard() {
  const theme = useTheme();
  const router = useRouter();
  const settingsQ = useSettings();
  const basis = settingsQ.data?.statsDefaultBasis;
  const today = useMemo(() => format(new Date(), 'yyyy-MM-dd'), []);

  const timelineQ = useTimeline(useMemo(() => ({ date: today }), [today]));
  const dailyQ = useDailyExpense(today, today, basis, basis != null);

  if (timelineQ.isError) {
    return (
      <Card>
        <CardError message={timelineQ.error instanceof Error ? timelineQ.error.message : '오늘 일정을 불러오지 못했습니다.'} onRetry={() => timelineQ.refetch()} />
      </Card>
    );
  }

  if (!timelineQ.data) {
    return (
      <Card>
        <SkeletonBlock width="36%" height={12} />
        <SkeletonBlock width="70%" height={16} style={styles.skeletonGap} />
      </Card>
    );
  }

  const schedules: TimelineItem[] = timelineQ.data.days.flatMap((d) => d.items).filter((i) => i.type === 'SCHEDULE');
  const shown = schedules.slice(0, MAX_LINES);
  const extra = schedules.length - shown.length;
  const title = `오늘 · ${format(new Date(), 'M월 d일 (E)', { locale: ko })}`;
  const todayExpense = dailyQ.data?.[0]?.expense ?? 0;

  return (
    <Card>
      <CardHeading>{title}</CardHeading>

      {shown.length === 0 ? (
        <Text style={[styles.emptyLine, { color: theme.textSecondary }]}>오늘 일정이 없어요</Text>
      ) : (
        shown.map((item) => (
          <Pressable
            key={item.id}
            style={styles.row}
            onPress={() => router.push({ pathname: '/schedule/[id]', params: { id: item.id } })}>
            {item.createdBy != null && <MemberAvatar personId={item.createdBy} size="sm" />}
            <Text style={[styles.rowTitle, { color: theme.text }]} numberOfLines={1}>
              {item.time ?? '종일'} {item.title ?? '(비공개)'}
            </Text>
            <Text style={[styles.rowTag, { color: theme.textMuted }]}>일정</Text>
          </Pressable>
        ))
      )}
      {extra > 0 && <Text style={[styles.extraLine, { color: theme.textSecondary }]}>외 {extra}개</Text>}

      <Pressable style={styles.expenseRow} onPress={() => router.push('/ledger')}>
        <View style={[styles.swatch, { backgroundColor: theme.primary }]} />
        <Text style={[styles.rowTitle, { color: theme.text }]}>오늘 지출</Text>
        <Text style={[styles.expenseValue, { color: theme.text }]}>
          {basis == null || !dailyQ.data ? '—' : `${formatWon(todayExpense)}원`}
        </Text>
      </Pressable>
    </Card>
  );
}

const styles = StyleSheet.create({
  emptyLine: { fontSize: 14 },
  row: { flexDirection: 'row', alignItems: 'center', gap: 8, paddingVertical: 5 },
  rowTitle: { flex: 1, fontSize: 14 },
  rowTag: { fontSize: 12 },
  extraLine: { fontSize: 12, marginTop: 2 },
  expenseRow: { flexDirection: 'row', alignItems: 'center', gap: 8, marginTop: Spacing.two, paddingTop: Spacing.two },
  swatch: { width: 8, height: 8, borderRadius: 4 },
  expenseValue: { fontSize: 15, fontWeight: '700' },
  skeletonGap: { marginTop: 10 },
});
