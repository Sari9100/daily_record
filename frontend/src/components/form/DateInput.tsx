import { createElement } from 'react';
import { Platform, StyleSheet, Text, View } from 'react-native';

import { TextField } from '@/components/ui';
import { useTheme } from '@/hooks/use-theme';

/**
 * 날짜 입력(P5) — 웹은 브라우저 날짜 선택기(`<input type="date">`, `EventForm`의 `MiniDateField`와
 * 같은 방식), 네이티브는 지금처럼 `TextField` 직접 입력.
 */
export function DateInput({ label, value, onChange }: { label: string; value: string; onChange: (v: string) => void }) {
  const theme = useTheme();
  if (Platform.OS === 'web') {
    return (
      <View style={styles.field}>
        <Text style={[styles.label, { color: theme.textSecondary }]}>{label}</Text>
        {createElement('input', {
          type: 'date',
          value,
          onChange: (e: { target: { value: string } }) => onChange(e.target.value),
          style: {
            padding: 10,
            borderRadius: 8,
            border: `1px solid ${theme.ring}`,
            fontSize: 14,
            color: theme.text,
            backgroundColor: theme.surface,
            fontFamily: 'inherit',
          },
        })}
      </View>
    );
  }
  return <TextField label={label} value={value} onChangeText={onChange} placeholder="YYYY-MM-DD" autoCapitalize="none" />;
}

const styles = StyleSheet.create({
  field: { gap: 4 },
  label: { fontSize: 13, fontWeight: '600' },
});
