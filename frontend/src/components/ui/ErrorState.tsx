import { StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

import { useTheme } from '@/hooks/use-theme';
import { Button } from './Button';

/** 목록/화면 오류 상태(목업 H3) — 아이콘 + 이유 문장 + "다시 시도" 버튼(sm). */
export function ErrorState({
  message,
  onRetry,
  retryLabel = '다시 시도',
}: {
  message: string;
  onRetry?: () => void;
  retryLabel?: string;
}) {
  const theme = useTheme();
  return (
    <View style={styles.box}>
      <Ionicons name="alert-circle-outline" size={32} color={theme.dangerInk} style={styles.icon} />
      <Text style={[styles.message, { color: theme.textSecondary }]}>{message}</Text>
      {onRetry && <Button label={retryLabel} size="sm" variant="outline" onPress={onRetry} />}
    </View>
  );
}

const styles = StyleSheet.create({
  box: { alignItems: 'center', justifyContent: 'center', paddingVertical: 56, paddingHorizontal: 16, gap: 10 },
  icon: { marginBottom: 2 },
  message: { fontSize: 14, textAlign: 'center' },
});
