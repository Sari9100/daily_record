// 루트에 한 번만 마운트한다(다음 단계 app/_layout.tsx AuthGate 내부, Toast 호스트 추가만).
import { useEffect } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { Spacing } from '@/constants/theme';
import { useColorScheme } from '@/hooks/use-color-scheme';
import { useToastStore } from '@/store/toast';

// 토스트 바탕·글자·액션 색은 라이트/다크 공통 고정값이다(목업 style.css 478~482행 "재검토 보정" —
// 라이트/다크 모두 어두운 바탕 + 밝은 링크색을 써서 대비를 보장한다). theme 토큰을 쓰지 않는 게 의도이므로
// 나중에 "theme으로 되돌리는" 수정을 하지 말 것.
const TOAST_COLORS = {
  bgLight: '#1f1f22',
  bgDark: '#2c2c30',
  message: '#f2f2f2',
  action: '#8ab4f8',
};

/** 토스트 호스트(2.7). 현재 토스트가 없으면 아무것도 그리지 않는다. */
export function Toast() {
  const isDark = useColorScheme() === 'dark';
  const current = useToastStore((s) => s.current);
  const hideToast = useToastStore((s) => s.hideToast);

  useEffect(() => {
    if (!current) return;
    const timer = setTimeout(hideToast, current.durationMs ?? 5000);
    return () => clearTimeout(timer);
  }, [current, hideToast]);

  if (!current) return null;

  return (
    <View style={styles.wrap} pointerEvents="box-none">
      <View style={[styles.bar, { backgroundColor: isDark ? TOAST_COLORS.bgDark : TOAST_COLORS.bgLight }]}>
        <Text
          style={[styles.message, { color: TOAST_COLORS.message }]}
          accessibilityLiveRegion="polite"
          accessibilityRole="text">
          {current.message}
        </Text>
        {current.actionLabel && (
          <Pressable
            onPress={() => {
              current.onAction?.();
              hideToast();
            }}
            hitSlop={8}>
            <Text style={[styles.action, { color: TOAST_COLORS.action }]}>{current.actionLabel}</Text>
          </Pressable>
        )}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: {
    position: 'absolute',
    left: 0,
    right: 0,
    bottom: 96,
    alignItems: 'center',
    zIndex: 1000,
  },
  bar: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: Spacing.three,
    maxWidth: 480,
    paddingHorizontal: 16,
    paddingVertical: 12,
    borderRadius: 14,
  },
  message: { fontSize: 14, flexShrink: 1 },
  action: { fontSize: 14, fontWeight: '700' },
});
