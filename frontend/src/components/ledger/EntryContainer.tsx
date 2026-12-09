import { type ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

import { SidePanel } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';

/**
 * `/transaction/new`·`/transaction/[id]` 전용 컨테이너(UX-2 §3.1).
 * mobile은 하단 시트 카드(높이 90%), 그 외는 기존 `SidePanel`(우측 패널)을 그대로 쓴다.
 * `SidePanel.tsx`는 공유 컴포넌트라 직접 바꾸지 않고, mobile 전용 모양만 여기서 새로 그린다.
 */
export function EntryContainer({
  title,
  onClose,
  children,
  hideHeader = false,
}: {
  title: string;
  onClose: () => void;
  children: ReactNode;
  /** true면 모바일 시트의 ✕·제목 머리 줄을 그리지 않는다(D-2, `TransactionEntry`가 자체 ✕를 그릴 때). 그 외 폭에서는 의미 없다(`SidePanel`은 그대로). */
  hideHeader?: boolean;
}) {
  const theme = useTheme();
  const isMobile = useBreakpoint() === 'mobile';

  if (!isMobile) {
    return <SidePanel title={title} onClose={onClose}>{children}</SidePanel>;
  }

  return (
    <View style={styles.root}>
      <Pressable style={[StyleSheet.absoluteFill, { backgroundColor: theme.overlay }]} onPress={onClose} />
      <View style={[styles.sheet, { backgroundColor: theme.surface }]}>
        <View style={styles.grabRow}>
          <View style={[styles.grab, { backgroundColor: theme.base }]} />
        </View>
        {!hideHeader && (
          <View style={[styles.header, { borderBottomColor: theme.border }]}>
            <Pressable onPress={onClose} hitSlop={8} accessibilityRole="button" accessibilityLabel="닫기">
              <Ionicons name="close" size={22} color={theme.text} />
            </Pressable>
            <Text style={[styles.title, { color: theme.text }]}>{title}</Text>
            <View style={styles.spacer} />
          </View>
        )}
        <View style={styles.body}>{children}</View>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, justifyContent: 'flex-end' },
  sheet: {
    height: '90%',
    borderTopLeftRadius: 24,
    borderTopRightRadius: 24,
    overflow: 'hidden',
    shadowColor: '#000',
    shadowOpacity: 0.18,
    shadowRadius: 30,
    shadowOffset: { width: 0, height: -8 },
    elevation: 12,
  },
  grabRow: { alignItems: 'center', paddingTop: 10 },
  grab: { width: 40, height: 4, borderRadius: 2 },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: Spacing.three,
    paddingVertical: Spacing.two,
    borderBottomWidth: 1,
  },
  title: { fontSize: 16, fontWeight: '700' },
  spacer: { width: 22 },
  body: { flex: 1 },
});
