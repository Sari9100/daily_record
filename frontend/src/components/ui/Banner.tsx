import { type ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

import { useColorScheme } from '@/hooks/use-color-scheme';
import { useTheme } from '@/hooks/use-theme';

export type BannerVariant = 'info' | 'warn' | 'crit' | 'off';

// warn/crit 바탕은 목업의 color-mix(…%, surface) 결과를 라이트/다크 각각 고정 hex로 근사한다
// (style.css 478~498행 "재검토 보정" 기준값). RN에 color-mix가 없어 이 값을 직접 쓴다.
const TINT = {
  warn: { light: '#fef0d0', dark: '#3a3018' },
  crit: { light: '#fbe6e6', dark: '#3a2323' },
};

/** 안내/경고/오류/오프라인 배너(목업 `.banner`). */
export function Banner({
  children,
  message,
  variant = 'info',
  onClose,
}: {
  children?: ReactNode;
  message?: string;
  variant?: BannerVariant;
  onClose?: () => void;
}) {
  const theme = useTheme();
  const isDark = useColorScheme() === 'dark';

  let bg: string = theme.primarySurface;
  let fg: string = theme.text;
  if (variant === 'warn') {
    bg = isDark ? TINT.warn.dark : TINT.warn.light;
    fg = theme.warnInk;
  } else if (variant === 'crit') {
    bg = isDark ? TINT.crit.dark : TINT.crit.light;
    fg = theme.dangerInk;
  } else if (variant === 'off') {
    bg = theme.grid;
    fg = theme.text;
  } else {
    bg = theme.primarySurface;
    fg = theme.text;
  }

  return (
    <View style={[styles.banner, { backgroundColor: bg }]}>
      {message ? <Text style={[styles.message, { color: fg }]}>{message}</Text> : children}
      {onClose && (
        <Pressable onPress={onClose} hitSlop={8} style={styles.close}>
          <Ionicons name="close" size={16} color={theme.textSecondary} />
        </Pressable>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  banner: {
    borderRadius: 14,
    paddingVertical: 12,
    paddingHorizontal: 14,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
  },
  message: { fontSize: 14, flex: 1 },
  close: { marginLeft: 'auto' },
});
