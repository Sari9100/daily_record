import { StyleSheet, Text, View } from 'react-native';

import { useColorScheme } from '@/hooks/use-color-scheme';
import { useTheme } from '@/hooks/use-theme';

export type BadgeVariant = 'default' | 'accent' | 'warn' | 'crit' | 'good';

// 목업 .tag.warn/.crit/.good의 color-mix(…22%/16%/16%, surface)를 RN엔 없어 고정 hex로 근사
// (surface=#fff/#191919 기준 직접 계산 — Banner의 .banner.* 는 혼합 비율이 다르므로 그 값을 재사용하지 않는다).
const TINT = {
  warn: { light: '#feeecc', dark: '#4b3b18' },
  crit: { light: '#f9e0e0', dark: '#381f1f' },
  good: { light: '#d8f2dc', dark: '#17311b' },
} as const;

/**
 * 색상 뱃지 — 타임라인 유형, 일정 동기화 상태 등.
 * 기존 `{label, color, textColor}` 직접 지정 모드(호출부가 토큰/원색을 직접 전달)는 그대로 유지하고,
 * 신규 `variant` 모드(default|accent|warn|crit|good)를 대안으로 추가한다. `color`가 있으면 `variant`는 무시.
 */
export function Badge({
  label,
  color,
  textColor,
  variant = 'default',
}: {
  label: string;
  color?: string;
  textColor?: string;
  variant?: BadgeVariant;
}) {
  const theme = useTheme();
  const isDark = useColorScheme() === 'dark';

  let bg: string = theme.grid;
  let fg: string = theme.text;
  if (!color) {
    switch (variant) {
      case 'accent':
        bg = theme.primarySurface;
        fg = theme.primaryInk;
        break;
      case 'warn':
        bg = isDark ? TINT.warn.dark : TINT.warn.light;
        fg = theme.warnInk;
        break;
      case 'crit':
        bg = isDark ? TINT.crit.dark : TINT.crit.light;
        fg = theme.dangerInk;
        break;
      case 'good':
        bg = isDark ? TINT.good.dark : TINT.good.light;
        fg = theme.successInk;
        break;
      default:
        bg = theme.grid;
        fg = theme.text;
    }
  }

  return (
    <View style={[styles.badge, { backgroundColor: color ?? bg }]}>
      <Text style={[styles.text, { color: textColor ?? fg }]}>{label}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  badge: { height: 22, paddingHorizontal: 8, borderRadius: 11, alignSelf: 'flex-start', justifyContent: 'center' },
  text: { fontSize: 12, fontWeight: '600' },
});
