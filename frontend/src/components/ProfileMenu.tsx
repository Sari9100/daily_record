import { Pressable, StyleSheet, Text, View } from 'react-native';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';

import { BottomSheetModal } from '@/components/ui/BottomSheetModal';
import { Radius, Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { useAuthStore } from '@/store/auth';
import { useProfileMenuStore } from '@/store/profileMenu';
import { signOut } from '@/api/session';
import { useAssistantStatus } from '@/api/assistant';

type MenuItem = {
  label: string;
  icon: keyof typeof Ionicons.glyphMap;
  onPress: () => void;
  danger?: boolean;
};

/**
 * 아바타 메뉴(F6, 18번 §2.4). mobile은 하단 시트, 그 외는 아바타 옆(레일/사이드바 하단) 팝오버다.
 * "변경 내역"은 S6 전이므로 넣지 않는다.
 */
export function ProfileMenu() {
  const theme = useTheme();
  const breakpoint = useBreakpoint();
  const router = useRouter();
  const me = useAuthStore((s) => s.me);
  const visible = useProfileMenuStore((s) => s.visible);
  const close = useProfileMenuStore((s) => s.close);
  // 비서가 연결된 사람에게만 노출(architecture/23 §5). 메뉴가 열릴 때만 필요하니 staleTime 캐시로 충분.
  const { data: assistantStatus } = useAssistantStatus();

  const go = (path: string) => {
    close();
    router.push(path as never);
  };

  const items: MenuItem[] = [
    { label: '개인 설정', icon: 'settings-outline', onPress: () => go('/settings') },
    ...(me?.role === 'PARENT'
      ? [{ label: '가족·구성원', icon: 'people-outline' as const, onPress: () => go('/family') }]
      : []),
    ...(assistantStatus?.isAvailable
      ? [{ label: 'Hermes 비서', icon: 'chatbubbles-outline' as const, onPress: () => go('/assistant') }]
      : []),
    { label: '미정리 사진', icon: 'images-outline', onPress: () => go('/photos/unsorted') },
    { label: '외부 연동', icon: 'link-outline', onPress: () => go('/integrations') },
    { label: '결제 알림 연동', icon: 'notifications-outline' as const, onPress: () => go('/capture-devices') },
    { label: '비밀번호 변경', icon: 'key-outline', onPress: () => go('/change-password') },
    {
      label: '로그아웃',
      icon: 'log-out-outline',
      danger: true,
      onPress: () => {
        close();
        void signOut();
      },
    },
  ];

  // mobile은 BottomSheetModal 이 늘 마운트된 채로 자기 visible prop으로 슬라이드 애니메이션을 재생한다
  // (여기서 일찍 return null 하면 닫힘 애니메이션이 끊긴다). 팝오버는 그런 내장 애니메이션이 없으므로
  // 그쪽만 안 보일 때 완전히 치운다.
  const content = (
    <>
      <View style={styles.header}>
        <Text style={[styles.name, { color: theme.text }]}>{me?.name ?? '사용자'}</Text>
        <Text style={[styles.role, { color: theme.textSecondary }]}>
          {me?.role === 'PARENT' ? '부모' : me?.role === 'CHILD' ? '자녀' : ''}
        </Text>
      </View>
      {items.map((item) => (
        <Pressable
          key={item.label}
          style={styles.item}
          onPress={item.onPress}
          hitSlop={8}
          accessibilityLabel={item.label}>
          <Ionicons name={item.icon} size={18} color={item.danger ? theme.danger : theme.textSecondary} />
          <Text style={[styles.itemLabel, { color: item.danger ? theme.danger : theme.text }]}>{item.label}</Text>
        </Pressable>
      ))}
    </>
  );

  if (breakpoint === 'mobile') {
    return (
      <BottomSheetModal visible={visible} onClose={close} title="내 메뉴">
        {content}
      </BottomSheetModal>
    );
  }

  if (!visible) return null;

  return (
    <View style={StyleSheet.absoluteFill} pointerEvents="box-none">
      <Pressable style={StyleSheet.absoluteFill} onPress={close} accessibilityLabel="메뉴 닫기" />
      <View style={[styles.popover, { backgroundColor: theme.surface, borderColor: theme.grid }]}>{content}</View>
    </View>
  );
}

const styles = StyleSheet.create({
  popover: {
    position: 'absolute',
    left: Spacing.three,
    bottom: 76,
    width: 230,
    borderRadius: Radius.lg,
    borderWidth: 1,
    paddingVertical: Spacing.two,
    shadowColor: '#000',
    shadowOpacity: 0.15,
    shadowRadius: 12,
    shadowOffset: { width: 0, height: 4 },
    elevation: 8,
  },
  header: { paddingHorizontal: Spacing.three, paddingVertical: Spacing.two, gap: 2 },
  name: { fontSize: 16, fontWeight: '700' },
  role: { fontSize: 12 },
  item: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: Spacing.two,
    paddingHorizontal: Spacing.three,
    paddingVertical: Spacing.two + 4,
    minHeight: 44,
  },
  itemLabel: { fontSize: 14 },
});
