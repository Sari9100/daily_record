import { useState } from 'react';
import { ScrollView, StyleSheet } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';

import { StatisticsView } from '@/components/ledger/StatisticsView';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useSettings } from '@/api/settings';

/**
 * `/statistics` 라우트(UX-3 §2.4, S4 architecture/27 §5.3) — 다른 화면에서 들어오는 링크 보존용.
 * 자체 month(이번 달) + basis=설정값으로 렌더한다. 구성원 선택·기준 토글은 없다.
 */
export default function StatisticsScreen() {
  const theme = useTheme();
  const [month] = useState(new Date());
  const settingsQ = useSettings();

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['bottom']}>
      <ScrollView contentContainerStyle={styles.scroll}>
        <StatisticsView month={month} basis={settingsQ.data?.statsDefaultBasis ?? 'ACCOUNT_OWNER'} />
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  scroll: { paddingBottom: Spacing.four },
});
