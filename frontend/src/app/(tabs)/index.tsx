import { useMemo, useState } from 'react';
import { RefreshControl, ScrollView, StyleSheet, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useQueryClient } from '@tanstack/react-query';
import { endOfMonth, format, startOfMonth } from 'date-fns';

import { AppHeader } from '@/components/ui';
import { HeroCard } from '@/components/home/HeroCard';
import { HomeEmpty } from '@/components/home/HomeEmpty';
import { LastYearCard } from '@/components/home/LastYearCard';
import { LimitBanners } from '@/components/home/LimitBanners';
import { OngoingEvents } from '@/components/home/OngoingEvents';
import { RecentPhotosCard } from '@/components/home/RecentPhotosCard';
import { SharedLimitCards } from '@/components/home/SharedLimitCards';
import { TodayCard } from '@/components/home/TodayCard';
import { useMonthlyStatsEnabled } from '@/components/home/useMonthlyStats';
import { NotificationBell } from '@/components/notification/NotificationBell';
import { useCollections } from '@/api/collection';
import { useSettings } from '@/api/settings';
import { useTimeline } from '@/api/timeline';
import { Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { useAuthStore } from '@/store/auth';

/**
 * 홈 탭(UX-6a, 스펙 32). 재작성 — 레이아웃·새로고침·빈 상태(H2) 판정만 여기서 하고, 각 카드는
 * `components/home/*`가 스스로 쿼리한다(독립 로딩·오류, Y12·Y14).
 */
export default function HomeScreen() {
  const theme = useTheme();
  const breakpoint = useBreakpoint();
  const isDesktopLike = breakpoint === 'desktop' || breakpoint === 'wide';
  const me = useAuthStore((s) => s.me);
  const qc = useQueryClient();
  const [refreshing, setRefreshing] = useState(false);

  const settingsQ = useSettings();
  const basis = settingsQ.data?.statsDefaultBasis;
  const { from, to } = useMemo(() => {
    const now = new Date();
    return { from: startOfMonth(now).toISOString(), to: endOfMonth(now).toISOString() };
  }, []);
  const statsQ = useMonthlyStatsEnabled(from, to, basis);

  const today = useMemo(() => format(new Date(), 'yyyy-MM-dd'), []);
  const todayTimelineQ = useTimeline(useMemo(() => ({ date: today }), [today]));
  const collectionsQ = useCollections();

  // [Y13] 세 조회가 모두 성공한 뒤에만 판정(로딩 중 깜박임 방지).
  const allLoaded = statsQ.isSuccess && todayTimelineQ.isSuccess && collectionsQ.isSuccess;
  const todayScheduleCount = todayTimelineQ.data?.days.flatMap((d) => d.items).filter((i) => i.type === 'SCHEDULE').length ?? 0;
  const isEmpty =
    allLoaded &&
    (statsQ.data?.totalIncome ?? 0) + (statsQ.data?.totalExpense ?? 0) === 0 &&
    (collectionsQ.data ?? []).length === 0 &&
    todayScheduleCount === 0;

  const refresh = async () => {
    setRefreshing(true);
    try {
      await Promise.all([
        qc.invalidateQueries({ queryKey: ['statistics'] }),
        qc.invalidateQueries({ queryKey: ['dailyExpense'] }),
        qc.invalidateQueries({ queryKey: ['timeline'] }),
        qc.invalidateQueries({ queryKey: ['collections'] }),
        qc.invalidateQueries({ queryKey: ['accounts'] }),
        qc.invalidateQueries({ queryKey: ['accountLimits'] }),
        qc.invalidateQueries({ queryKey: ['settings'] }),
      ]);
    } finally {
      setRefreshing(false);
    }
  };

  const greeting = me?.role === 'CHILD' ? `안녕, ${me.name}` : `안녕하세요, ${me?.name ?? ''}`;

  const leftColumn = (
    <>
      <HeroCard />
      <SharedLimitCards />
      <LimitBanners />
      <TodayCard />
      {!isDesktopLike && <OngoingEvents />}
      {!isDesktopLike && <LastYearCard />}
      <RecentPhotosCard />
    </>
  );
  const rightColumn = (
    <>
      <OngoingEvents />
      <LastYearCard />
    </>
  );

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['top']}>
      <AppHeader title={greeting} actions={breakpoint === 'mobile' ? <NotificationBell /> : undefined} />
      <ScrollView
        contentContainerStyle={styles.scroll}
        refreshControl={<RefreshControl refreshing={refreshing} onRefresh={refresh} />}>
        {isEmpty ? (
          <View style={styles.center}>
            <HomeEmpty />
          </View>
        ) : isDesktopLike ? (
          <View style={styles.desktopWrap}>
            <View style={styles.desktopCol}>{leftColumn}</View>
            <View style={styles.desktopCol}>{rightColumn}</View>
          </View>
        ) : (
          <View style={styles.mobileStack}>{leftColumn}</View>
        )}
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  scroll: { padding: Spacing.three, paddingBottom: 96 },
  center: { maxWidth: 480, width: '100%', alignSelf: 'center' },
  mobileStack: { gap: Spacing.three },
  desktopWrap: { flexDirection: 'row', gap: Spacing.three, maxWidth: 1080, width: '100%', alignSelf: 'center' },
  desktopCol: { flex: 1, gap: Spacing.three },
});
