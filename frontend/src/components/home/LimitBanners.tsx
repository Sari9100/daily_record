import { Pressable, StyleSheet, Text, View } from 'react-native';
import { useRouter } from 'expo-router';

import { Banner } from '@/components/ui';
import { useAuthStore } from '@/store/auth';
import { useTheme } from '@/hooks/use-theme';
import { formatWon } from '@/lib/amount';
import { CardError } from './CardError';
import { SkeletonBlock } from './SkeletonBlock';
import { useHomeLimits, type LimitAlert } from './useHomeLimits';

function BannerLine({ alert }: { alert: LimitAlert }) {
  const theme = useTheme();
  const router = useRouter();
  const over = alert.percent >= 100;
  const fg = over ? theme.dangerInk : theme.warnInk;
  const title = over ? `${alert.name}의 이번 달 한도를 넘었어요` : `${alert.name}의 이번 달 한도 ${alert.percent}%`;

  return (
    <Banner variant={over ? 'crit' : 'warn'}>
      <View style={styles.body}>
        <Text style={[styles.title, { color: fg }]}>{title}</Text>
        <Text style={[styles.sub, { color: theme.textSecondary }]}>
          {formatWon(alert.used)} / {formatWon(alert.limit)}원 · {alert.accountName}
        </Text>
      </View>
      <Pressable onPress={() => router.push('/accounts')} hitSlop={8}>
        <Text style={[styles.link, { color: fg }]}>보기</Text>
      </Pressable>
    </Banner>
  );
}

/** 한도 경고 배너(Y5-a). 자녀 뷰어에는 없다(Y9). */
export function LimitBanners() {
  const me = useAuthStore((s) => s.me);
  const { isLoading, isError, alerts, refetch } = useHomeLimits();

  if (me?.role === 'CHILD') return null;
  if (isError) return <CardError message="한도 정보를 불러오지 못했습니다." onRetry={refetch} />;
  if (isLoading) return <SkeletonBlock height={64} />;
  if (alerts.length === 0) return null;

  return (
    <View style={styles.stack}>
      {alerts.map((a) => (
        <BannerLine key={`${a.accountId}-${a.personId}`} alert={a} />
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  stack: { gap: 10 },
  body: { flex: 1, gap: 2 },
  title: { fontSize: 14, fontWeight: '700' },
  sub: { fontSize: 12 },
  link: { fontSize: 14, fontWeight: '700' },
});
