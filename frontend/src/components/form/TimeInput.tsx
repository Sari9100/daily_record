import { createElement } from 'react';
import { Platform, StyleSheet, Text, View } from 'react-native';

import { TextField } from '@/components/ui';
import { useTheme } from '@/hooks/use-theme';

/**
 * 시각 입력(P5) — 웹은 브라우저 시각 선택기(`<input type="time">`), 네이티브는 지금처럼
 * `TextField` 직접 입력(HH:mm).
 */
export function TimeInput({ label, value, onChange }: { label: string; value: string; onChange: (v: string) => void }) {
  const theme = useTheme();
  if (Platform.OS === 'web') {
    return (
      <View style={styles.field}>
        <Text style={[styles.label, { color: theme.textSecondary }]}>{label}</Text>
        {createElement('input', {
          type: 'time',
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
  return <TextField label={label} value={value} onChangeText={onChange} placeholder="09:00" />;
}

const styles = StyleSheet.create({
  field: { gap: 4 },
  label: { fontSize: 13, fontWeight: '600' },
});
