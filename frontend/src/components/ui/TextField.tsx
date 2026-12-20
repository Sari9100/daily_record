import { Platform, StyleSheet, Text, TextInput, View, type TextInputProps } from 'react-native';

import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';

// UX-B B10(architecture/48): 웹은 16(iOS Safari가 16 미만 입력칸에 초점이 가면 화면을 자동
// 확대하는 걸 막는다). 네이티브는 그 문제가 없어 기존 15 그대로 둔다.
const INPUT_FONT_SIZE = Platform.OS === 'web' ? 16 : 15;

export function TextField({
  label,
  error,
  style,
  ...inputProps
}: TextInputProps & { label: string; error?: string | null }) {
  const theme = useTheme();
  return (
    <View style={styles.field}>
      <Text style={[styles.label, { color: theme.textSecondary }]}>{label}</Text>
      <TextInput
        style={[
          styles.input,
          { backgroundColor: theme.surface, borderColor: theme.ring, color: theme.text, fontSize: INPUT_FONT_SIZE },
          style,
        ]}
        placeholderTextColor={theme.textMuted}
        {...inputProps}
      />
      {error ? <Text style={[styles.error, { color: theme.danger }]}>{error}</Text> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  field: { gap: Spacing.two },
  label: { fontSize: 12, fontWeight: '600' },
  input: {
    borderWidth: 1,
    borderRadius: 12,
    paddingHorizontal: 14,
    paddingVertical: 12,
  },
  error: { fontSize: 12 },
});
