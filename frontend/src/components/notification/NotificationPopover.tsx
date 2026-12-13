import { Modal, Pressable, StyleSheet, Text, useWindowDimensions, View } from 'react-native';

import { Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { useReadAll } from '@/api/notification';
import { NotificationList } from './NotificationList';

const PANEL_WIDTH = 360;

/** [N18] 태블릿·데스크톱 — 벨 근처(레일·사이드바 폭 바로 옆)의 360×최대 70% 높이 패널. 바깥 누르면 닫힘. */
export function NotificationPopover({ visible, onClose }: { visible: boolean; onClose: () => void }) {
  const theme = useTheme();
  const breakpoint = useBreakpoint();
  const { height } = useWindowDimensions();
  const readAllMut = useReadAll();
  const left = (breakpoint === 'wide' ? 214 : 72) + Spacing.two;

  return (
    <Modal visible={visible} transparent animationType="fade" onRequestClose={onClose}>
      <Pressable style={StyleSheet.absoluteFill} onPress={onClose} accessibilityLabel="닫기" />
      <View
        style={[
          styles.panel,
          { left, maxHeight: height * 0.7, backgroundColor: theme.surface, borderColor: theme.grid },
        ]}>
        <View style={[styles.header, { borderBottomColor: theme.grid }]}>
          <Text style={[styles.title, { color: theme.text }]}>알림</Text>
          <Pressable onPress={() => readAllMut.mutate()} hitSlop={8}>
            <Text style={[styles.readAll, { color: theme.primaryInk }]}>모두 읽음</Text>
          </Pressable>
        </View>
        <NotificationList onNavigated={onClose} />
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  panel: {
    position: 'absolute',
    top: Spacing.three + 8,
    width: PANEL_WIDTH,
    borderRadius: 16,
    borderWidth: 1,
    overflow: 'hidden',
    shadowColor: '#000',
    shadowOffset: { width: 0, height: 8 },
    shadowOpacity: 0.18,
    shadowRadius: 24,
    elevation: 12,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: Spacing.three,
    paddingVertical: Spacing.two + 2,
    borderBottomWidth: 1,
  },
  title: { fontSize: 16, fontWeight: '700' },
  readAll: { fontSize: 13, fontWeight: '600' },
});
