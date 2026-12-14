import { Modal, Pressable, StyleSheet, Text, useWindowDimensions, View } from 'react-native';
import { useRouter } from 'expo-router';

import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useReadAll } from '@/api/notification';
import { NotificationList } from './NotificationList';

const PANEL_WIDTH = 410;

/**
 * [N18, UX-7 U2·U16] 태블릿·데스크톱 — 화면 오른쪽 위(벨 아래) 고정, 폭 410·최대 높이 70%. 벨이 항상
 * 머리 줄 오른쪽에 있으므로 좌표를 따로 재지 않는다(U2). 링크 줄은 없고(showLinks=false), 아래에
 * [모든 알림 보기]·[알림 설정 ⚙] — 둘 다 팝오버를 닫고 이동한다(U16).
 */
export function NotificationPopover({ visible, onClose }: { visible: boolean; onClose: () => void }) {
  const theme = useTheme();
  const router = useRouter();
  const { height } = useWindowDimensions();
  const readAllMut = useReadAll();

  const go = (path: '/notifications' | '/settings') => {
    onClose();
    router.push(path);
  };

  return (
    <Modal visible={visible} transparent animationType="fade" onRequestClose={onClose}>
      <Pressable style={StyleSheet.absoluteFill} onPress={onClose} accessibilityLabel="닫기" />
      <View
        style={[
          styles.panel,
          { maxHeight: height * 0.7, backgroundColor: theme.surface, borderColor: theme.ring },
        ]}>
        <View style={[styles.header, { borderBottomColor: theme.grid }]}>
          <Text style={[styles.title, { color: theme.text }]}>알림</Text>
          <Pressable onPress={() => readAllMut.mutate()} hitSlop={8}>
            <Text style={[styles.readAll, { color: theme.primaryInk }]}>모두 읽음</Text>
          </Pressable>
        </View>
        <View style={styles.listBox}>
          <NotificationList onNavigated={onClose} showLinks={false} />
        </View>
        <View style={[styles.footer, { borderTopColor: theme.grid }]}>
          <Pressable onPress={() => go('/notifications')} hitSlop={8}>
            <Text style={[styles.footerLink, { color: theme.primaryInk }]}>모든 알림 보기</Text>
          </Pressable>
          <Pressable onPress={() => go('/settings')} hitSlop={8}>
            <Text style={[styles.footerMuted, { color: theme.textMuted }]}>알림 설정 ⚙</Text>
          </Pressable>
        </View>
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  panel: {
    position: 'absolute',
    top: 56,
    right: Spacing.four,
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
  listBox: { flexGrow: 1, flexShrink: 1 },
  footer: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: Spacing.three,
    paddingVertical: Spacing.two,
    borderTopWidth: 1,
  },
  footerLink: { fontSize: 13, fontWeight: '600' },
  footerMuted: { fontSize: 12 },
});
