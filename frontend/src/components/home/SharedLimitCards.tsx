import { StyleSheet, Text, View } from 'react-native';

import { Card } from '@/components/ui';
import { LimitMeter, limitPct } from '@/components/ledger/LimitMeter';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { formatWon } from '@/lib/amount';
import { CardError } from './CardError';
import { CardHeading } from './CardHeading';
import { SkeletonBlock } from './SkeletonBlock';
import { useHomeLimits } from './useHomeLimits';

/** 공유받은 계좌 카드(Y6) — 역할과 무관하게 보인다(자녀도 보임, Y9). */
export function SharedLimitCards() {
  const theme = useTheme();
  const { isLoading, isError, sharedCards, refetch } = useHomeLimits();

  if (isError) {
    return (
      <Card>
        <CardError message="공유받은 계좌 한도를 불러오지 못했습니다." onRetry={refetch} />
      </Card>
    );
  }
  if (isLoading) {
    return (
      <Card>
        <SkeletonBlock width="50%" height={16} />
        <SkeletonBlock width="80%" height={12} style={styles.skeletonGap} />
      </Card>
    );
  }
  if (sharedCards.length === 0) return null;

  return (
    <>
      {sharedCards.map((c) => {
        const pct = limitPct(c.used, c.limit) ?? 0;
        return (
          <Card key={c.accountId}>
            <CardHeading>{`공유받은 계좌 · ${c.ownerName} ${c.accountName}`}</CardHeading>
            <View style={styles.row}>
              <Text style={[styles.label, { color: theme.text }]}>남은 한도</Text>
              <Text style={[styles.value, { color: theme.text }]}>
                {formatWon(c.remaining)}원 <Text style={[styles.unit, { color: theme.textSecondary }]}>/ 월 {formatWon(c.limit)}원</Text>
              </Text>
            </View>
            <View style={styles.meterGap}>
              <LimitMeter used={c.used} limit={c.limit} label={`${c.accountName} 사용률 ${pct}%`} />
            </View>
            <Text style={[styles.pct, { color: theme.textSecondary }]}>{pct}% 사용</Text>
          </Card>
        );
      })}
    </>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  label: { fontSize: 14 },
  value: { fontSize: 15, fontWeight: '700' },
  unit: { fontSize: 13, fontWeight: '400' },
  meterGap: { marginTop: Spacing.two },
  pct: { fontSize: 11, marginTop: 4 },
  skeletonGap: { marginTop: 12 },
});
