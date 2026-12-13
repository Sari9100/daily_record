import { StyleSheet, Text } from 'react-native';

import { useTheme } from '@/hooks/use-theme';

/** 카드 제목(§2.2 목업 `.card h3` = 13/600 textSecondary). `Card`의 내장 `title` prop은 14px이라 쓰지 않는다. */
export function CardHeading({ children }: { children: string }) {
  const theme = useTheme();
  return <Text style={[styles.text, { color: theme.textSecondary }]}>{children}</Text>;
}

const styles = StyleSheet.create({
  text: { fontSize: 13, fontWeight: '600', marginBottom: 8 },
});
