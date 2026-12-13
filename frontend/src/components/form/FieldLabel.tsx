import { StyleSheet, Text } from 'react-native';

import { useTheme } from '@/hooks/use-theme';

/** 필드 라벨(목업 `.field-label` 12/600/text2, §2.2). */
export function FieldLabel({ children }: { children: string }) {
  const theme = useTheme();
  return <Text style={[styles.text, { color: theme.textSecondary }]}>{children}</Text>;
}

const styles = StyleSheet.create({
  text: { fontSize: 12, fontWeight: '600', marginBottom: 4 },
});
