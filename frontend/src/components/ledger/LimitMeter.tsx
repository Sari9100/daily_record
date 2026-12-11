import { StyleSheet, View } from 'react-native';

import { useTheme } from '@/hooks/use-theme';

/**
 * 한도 사용률 막대(UX-4 §2.1) — S7의 `TransactionEntry`/`AccountsView` 중복 막대를 한 곳으로 모은다.
 * 동작은 S7과 같다: 80% 미만 primary, 80~100% warn, 초과 danger.
 */
/** 사용률(%) — 호출부가 숫자·⚠ 문구를 직접 그릴 때도 같은 계산을 쓴다. */
export function limitPct(used: number, limit: number | null): number | null {
  if (limit == null) return null;
  return limit > 0 ? Math.round((used / limit) * 100) : 0;
}

export function LimitMeter({ used, limit, label }: { used: number; limit: number | null; label?: string }) {
  const theme = useTheme();
  if (limit == null) return null;
  const pct = limitPct(used, limit) ?? 0;
  return (
    <View style={[styles.track, { backgroundColor: theme.grid }]} accessibilityLabel={label}>
      <View style={[styles.fill, { width: `${Math.min(Math.max(pct, 0), 100)}%`, backgroundColor: meterColor(pct, theme) }]} />
    </View>
  );
}

/** 80% 미만 primary, 80~100% warn, 초과 danger. */
export function meterColor(pct: number, theme: ReturnType<typeof useTheme>): string {
  if (pct > 100) return theme.danger;
  if (pct >= 80) return theme.warn;
  return theme.primary;
}

const styles = StyleSheet.create({
  track: { height: 6, borderRadius: 3, overflow: 'hidden' },
  fill: { height: 6, borderRadius: 3 },
});
