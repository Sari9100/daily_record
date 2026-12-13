import { useMemo } from 'react';
import { Pressable, StyleSheet, Text } from 'react-native';
import { useRouter } from 'expo-router';
import { endOfMonth, startOfMonth } from 'date-fns';

import { Card } from '@/components/ui';
import { useFamilyMembers } from '@/api/schedule';
import { useSettings } from '@/api/settings';
import { useAuthStore } from '@/store/auth';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { formatWon } from '@/lib/amount';
import type { ActorStat } from '@/domain/ledger';
import type { FamilyMember } from '@/domain/schedule';
import { CardError } from './CardError';
import { CardHeading } from './CardHeading';
import { SkeletonBlock } from './SkeletonBlock';
import { useMonthlyStatsEnabled } from './useMonthlyStats';

/** [Y2] 나 아닌 사람의 이름 — `ActorStat.name` → `useFamilyMembers()` → "다른 사람". */
function otherActorNames(byActor: ActorStat[], myPersonId: number | undefined, members: FamilyMember[] | undefined): string {
  const others = byActor.filter((a) => a.personId !== myPersonId);
  if (others.length === 0) return '다른 사람';
  return others.map((a) => a.name ?? members?.find((m) => m.personId === a.personId)?.name ?? '다른 사람').join(', ');
}

/** 히어로 카드(Y1~Y4) — 이번 달 지출 + 둘째 줄(다른 사람 사용) + 가족 공용 줄. */
export function HeroCard() {
  const theme = useTheme();
  const router = useRouter();
  const me = useAuthStore((s) => s.me);
  const settingsQ = useSettings();
  const familyQ = useFamilyMembers();
  const basis = settingsQ.data?.statsDefaultBasis;

  const { from, to } = useMemo(() => {
    const now = new Date();
    return { from: startOfMonth(now).toISOString(), to: endOfMonth(now).toISOString() };
  }, []);
  const statsQ = useMonthlyStatsEnabled(from, to, basis);

  if (statsQ.isError) {
    return (
      <Card>
        <CardError
          message={statsQ.error instanceof Error ? statsQ.error.message : '이번 달 지출을 불러오지 못했습니다.'}
          onRetry={() => statsQ.refetch()}
        />
      </Card>
    );
  }

  if (basis == null || !statsQ.data) {
    return (
      <Card>
        <SkeletonBlock width="46%" height={12} />
        <SkeletonBlock width="62%" height={40} style={styles.skeletonGap} />
        <SkeletonBlock width="84%" height={12} style={styles.skeletonGap} />
      </Card>
    );
  }

  const data = statsQ.data;
  const title = basis === 'ACCOUNT_OWNER' ? '이번 달 지출 · 내 계좌 기준' : '이번 달 지출 · 내가 쓴 금액';
  // [Y9] 자녀는 둘째·공용 줄이 없다 — basis만 보면 자녀가 설정에서 기준을 ACCOUNT_OWNER로 직접
  // 바꿨을 때도 두 줄이 다시 보이므로, 역할을 함께 확인한다(LimitBanners·OngoingEvents와 같은 방식).
  const isChild = me?.role === 'CHILD';
  const showSecondLine = !isChild && basis === 'ACCOUNT_OWNER' && (data.spentByOthers ?? 0) > 0;
  const showFamilyLine = !isChild && basis === 'ACCOUNT_OWNER' && data.familyAccountSpending > 0;
  const otherNames = showSecondLine ? otherActorNames(data.byActor, me?.personId, familyQ.data) : '';

  return (
    <Card>
      <Pressable onPress={() => router.push('/ledger')}>
        <CardHeading>{title}</CardHeading>
        <Text style={[styles.hero, { color: theme.text }]}>
          {formatWon(data.totalExpense)}
          <Text style={[styles.heroUnit, { color: theme.textSecondary }]}>원</Text>
        </Text>
        {showSecondLine && (
          <Text style={[styles.line, { color: theme.textSecondary }]}>
            내가 쓴 것 {formatWon(data.ownSpending ?? 0)}원 · {otherNames} 사용 {formatWon(data.spentByOthers ?? 0)}원
          </Text>
        )}
      </Pressable>
      {showFamilyLine && (
        <Pressable onPress={() => router.push('/ledger?seg=stats' as never)}>
          <Text style={[styles.line, styles.familyLine, { color: theme.textSecondary }]}>
            가족 공용 계좌 지출 {formatWon(data.familyAccountSpending)}원 (합계에는 불포함) ›
          </Text>
        </Pressable>
      )}
    </Card>
  );
}

const styles = StyleSheet.create({
  hero: { fontSize: 48, fontWeight: '700', letterSpacing: -0.03 },
  heroUnit: { fontSize: 22, fontWeight: '600' },
  line: { fontSize: 13, marginTop: Spacing.two },
  familyLine: { marginTop: 4 },
  skeletonGap: { marginTop: 12 },
});
