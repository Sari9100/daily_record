import { type ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { Radius } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';

/** 단일 선택형 칩. `components/ChipGroup.tsx`가 이 컴포넌트를 여러 개 배치한다. */
export function Chip({
  label,
  selected,
  onPress,
  disabled,
  hint,
  leading,
  onDisabledPress,
}: {
  label: string;
  selected: boolean;
  onPress: () => void;
  disabled?: boolean;
  hint?: string;
  leading?: ReactNode;
  onDisabledPress?: () => void;
}) {
  const theme = useTheme();
  return (
    <Pressable
      // 비활성이어도 누름 자체는 막지 않고 콜백만 바꾼다(2.7).
      onPress={disabled ? onDisabledPress : onPress}
      style={[
        styles.chip,
        {
          borderColor: selected ? theme.primary : theme.border,
          backgroundColor: selected ? theme.primary : theme.background,
          opacity: disabled ? 0.45 : 1,
        },
      ]}
      accessibilityState={{ selected, disabled }}>
      {leading}
      <View>
        <Text style={[styles.label, { color: selected ? '#fff' : theme.textSecondary, fontWeight: selected ? '600' : '400' }]}>
          {label}
        </Text>
        {hint && <Text style={[styles.hint, { color: selected ? '#fff' : theme.textMuted }]}>{hint}</Text>}
      </View>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  chip: { flexDirection: 'row', alignItems: 'center', gap: 6, paddingHorizontal: 14, paddingVertical: 9, borderRadius: Radius.pill, borderWidth: 1 },
  label: { fontSize: 14 },
  hint: { fontSize: 11 },
});
