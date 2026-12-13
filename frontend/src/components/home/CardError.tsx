import { StyleSheet, Text, View } from 'react-native';

import { Button } from '@/components/ui';
import { useTheme } from '@/hooks/use-theme';

/** 카드별 오류(Y14) — 홈 전체를 막지 않고 그 카드 자리에만 한 줄 + [다시 시도]. */
export function CardError({ message, onRetry }: { message: string; onRetry: () => void }) {
  const theme = useTheme();
  return (
    <View style={styles.row}>
      <Text style={[styles.text, { color: theme.textSecondary }]} numberOfLines={2}>
        {message}
      </Text>
      <Button label="다시 시도" size="sm" variant="outline" onPress={onRetry} />
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: 10 },
  text: { fontSize: 13, flex: 1 },
});
