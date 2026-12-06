import { ActivityIndicator, Pressable, StyleSheet, Text, type StyleProp, type ViewStyle } from 'react-native';

import { useTheme } from '@/hooks/use-theme';

export type ButtonVariant = 'primary' | 'danger' | 'outline';
export type ButtonSize = 'md' | 'sm';

export function Button({
  label,
  onPress,
  variant = 'primary',
  size = 'md',
  disabled,
  loading,
  style,
}: {
  label: string;
  onPress: () => void;
  variant?: ButtonVariant;
  size?: ButtonSize;
  disabled?: boolean;
  loading?: boolean;
  style?: StyleProp<ViewStyle>;
}) {
  const theme = useTheme();
  const isDisabled = disabled || loading;

  // 'outline' = 스펙의 "기본" 변형. bg surface + ring 외곽, 글자 text.
  const bg = variant === 'primary' ? theme.primary : theme.surface;
  const borderColor = variant === 'primary' ? 'transparent' : theme.ring;
  const textColor = variant === 'primary' ? '#fff' : variant === 'danger' ? theme.dangerInk : theme.text;

  return (
    <Pressable
      disabled={isDisabled}
      onPress={onPress}
      style={[
        styles.base,
        size === 'sm' ? styles.sm : styles.md,
        { backgroundColor: bg, borderColor, opacity: isDisabled ? 0.6 : 1 },
        style,
      ]}>
      {loading ? (
        <ActivityIndicator color={variant === 'primary' ? '#fff' : theme.primaryInk} />
      ) : (
        <Text style={[size === 'sm' ? styles.labelSm : styles.label, { color: textColor }]}>{label}</Text>
      )}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  base: {
    borderWidth: 1,
    alignItems: 'center',
    justifyContent: 'center',
  },
  md: { height: 48, paddingHorizontal: 18, borderRadius: 14 },
  sm: { height: 40, paddingHorizontal: 14, borderRadius: 10 },
  label: { fontSize: 16, fontWeight: '600' },
  labelSm: { fontSize: 14, fontWeight: '600' },
});
