import { type ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { useTheme } from '@/hooks/use-theme';

/**
 * 단일 선택형 칩. `components/ChipGroup.tsx`가 이 컴포넌트를 여러 개 배치한다.
 * `variant='pill'`(기본) — 한 줄 알약형. `variant='card'` — 두 줄 카드형(계좌 선택 등).
 */
export function Chip({
  label,
  selected,
  onPress,
  disabled,
  hint,
  leading,
  onDisabledPress,
  variant = 'pill',
}: {
  label: string;
  selected: boolean;
  onPress: () => void;
  disabled?: boolean;
  hint?: string;
  leading?: ReactNode;
  onDisabledPress?: () => void;
  variant?: 'pill' | 'card';
}) {
  const theme = useTheme();

  if (variant === 'card') {
    return (
      <Pressable
        onPress={disabled ? onDisabledPress : onPress}
        style={[
          styles.card,
          disabled
            ? { backgroundColor: theme.grid, borderWidth: 0 }
            : selected
              ? { backgroundColor: theme.primarySurface, borderWidth: 2, borderColor: theme.primary }
              : { backgroundColor: theme.surface, borderWidth: 1, borderColor: theme.ring },
        ]}
        accessibilityState={{ selected, disabled }}>
        {leading}
        <Text
          style={[styles.cardTitle, { color: disabled ? theme.textSecondary : theme.text }]}
          numberOfLines={1}>
          {label}
        </Text>
        {hint ? (
          <Text style={[styles.cardHint, { color: theme.textSecondary }]} numberOfLines={1}>
            {hint}
          </Text>
        ) : null}
      </Pressable>
    );
  }

  return (
    <Pressable
      // 비활성이어도 누름 자체는 막지 않고 콜백만 바꾼다(2.7).
      onPress={disabled ? onDisabledPress : onPress}
      style={[
        styles.chip,
        {
          borderColor: selected ? theme.primary : theme.ring,
          borderWidth: selected ? 1.5 : 1,
          backgroundColor: selected ? theme.primarySurface : theme.surface,
          opacity: disabled ? 0.6 : 1,
        },
      ]}
      accessibilityState={{ selected, disabled }}>
      {leading}
      <View>
        <Text
          style={[
            styles.label,
            { color: disabled ? theme.textSecondary : selected ? theme.primaryInk : theme.text, fontWeight: selected ? '600' : '400' },
          ]}>
          {label}
        </Text>
        {hint && (
          <Text style={[styles.hint, { color: disabled ? theme.textSecondary : selected ? theme.primaryInk : theme.textSecondary }]}>
            {hint}
          </Text>
        )}
      </View>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  chip: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
    height: 40,
    paddingHorizontal: 12,
    borderRadius: 17,
  },
  label: { fontSize: 14 },
  hint: { fontSize: 11 },
  card: {
    flexDirection: 'column',
    gap: 2,
    paddingVertical: 8,
    paddingHorizontal: 12,
    borderRadius: 12,
    minWidth: 112,
  },
  cardTitle: { fontSize: 14 },
  cardHint: { fontSize: 11 },
});
