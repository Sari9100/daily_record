// 루트에 한 번만 마운트한다(다음 단계 app/_layout.tsx AuthGate 내부, Toast 호스트 추가만).
import { useEffect } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useToastStore } from '@/store/toast';

/** 토스트 호스트(2.7). 현재 토스트가 없으면 아무것도 그리지 않는다. */
export function Toast() {
  const theme = useTheme();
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
      <View style={[styles.bar, { backgroundColor: theme.text }]}>
        <Text
          style={[styles.message, { color: theme.background }]}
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
            <Text style={[styles.action, { color: theme.primary }]}>{current.actionLabel}</Text>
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
    bottom: Spacing.five,
    alignItems: 'center',
    zIndex: 1000,
  },
  bar: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: Spacing.three,
    maxWidth: 480,
    paddingHorizontal: Spacing.three,
    paddingVertical: Spacing.two,
    borderRadius: Radius.md,
  },
  message: { fontSize: 14, flexShrink: 1 },
  action: { fontSize: 14, fontWeight: '700' },
});
