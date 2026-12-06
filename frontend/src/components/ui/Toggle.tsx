import { Switch } from 'react-native';

import { useTheme } from '@/hooks/use-theme';

/** RN `Switch`의 얇은 래퍼 — 트랙/썸 색을 테마 토큰으로 고정한다(목업 `.toggle`). */
export function Toggle({
  value,
  onValueChange,
  disabled,
  accessibilityLabel,
}: {
  value: boolean;
  onValueChange: (value: boolean) => void;
  disabled?: boolean;
  accessibilityLabel?: string;
}) {
  const theme = useTheme();
  return (
    <Switch
      value={value}
      onValueChange={onValueChange}
      disabled={disabled}
      accessibilityLabel={accessibilityLabel}
      trackColor={{ false: theme.base, true: theme.primary }}
      thumbColor="#fff"
    />
  );
}
