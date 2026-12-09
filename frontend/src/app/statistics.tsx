import { useState } from 'react';
import { ScrollView, StyleSheet } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';

import { StatisticsView } from '@/components/ledger/StatisticsView';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';

/** `/statistics` 라우트(UX-3 §2.4) — 다른 화면에서 들어오는 링크 보존용. 자체 month(이번 달)로 렌더한다. */
export default function StatisticsScreen() {
  const theme = useTheme();
  const [month] = useState(new Date());

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['bottom']}>
      <ScrollView contentContainerStyle={styles.scroll}>
        <StatisticsView month={month} />
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  scroll: { paddingBottom: Spacing.four },
});
