import { type ReactNode } from 'react';
import { View, Text, StyleSheet, type StyleProp, type ViewStyle } from 'react-native';

import { useTheme } from '@/hooks/use-theme';

export function Card({
  children,
  style,
  title,
}: {
  children: ReactNode;
  style?: StyleProp<ViewStyle>;
  /** 카드 상단에 14/600 textSecondary로 표시되는 제목(없으면 미표시). */
  title?: string;
}) {
  const theme = useTheme();
  return (
    <View
      style={[
        styles.card,
        { borderColor: theme.ring, backgroundColor: theme.surface },
        style,
      ]}>
      {title ? <Text style={[styles.title, { color: theme.textSecondary }]}>{title}</Text> : null}
      {children}
    </View>
  );
}

const styles = StyleSheet.create({
  card: { borderWidth: 1, borderRadius: 16, paddingVertical: 14, paddingHorizontal: 16, overflow: 'hidden' },
  title: { fontSize: 14, fontWeight: '600', marginBottom: 8 },
});
