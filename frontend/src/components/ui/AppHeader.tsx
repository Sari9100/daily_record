import { type ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

import { Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { useAuthStore } from '@/store/auth';
import { useProfileMenuStore } from '@/store/profileMenu';
import { MemberAvatar } from './MemberAvatar';

/** 가계부의 통계/계좌/카테고리 같은 우측 텍스트 링크. 예전 `ScreenHeader`의 타입을 그대로 옮겼다. */
export type ScreenHeaderLink = { label: string; onPress: () => void };

/**
 * 공통 헤더(18번 §2.3): [제목] ... [검색(있으면)] [아바타(mobile만)].
 * `showAvatar`가 true(기본값)여도 mobile 폭이 아니면 그리지 않는다 — 그 외 폭에서는
 * 아바타가 레일/사이드바 하단(`AppTabBar`)에 있다.
 */
export function AppHeader({
  title,
  onSearch,
  links,
  showAvatar = true,
  actions,
}: {
  title: string;
  onSearch?: () => void;
  links?: ScreenHeaderLink[];
  showAvatar?: boolean;
  /** [S5 N17] 검색 아이콘 왼쪽에 놓는 추가 액션(알림 벨 등). 지금은 홈만 넘긴다. */
  actions?: ReactNode;
}) {
  const theme = useTheme();
  const breakpoint = useBreakpoint();
  const me = useAuthStore((s) => s.me);
  const openProfileMenu = useProfileMenuStore((s) => s.open);
  const avatarVisible = showAvatar && breakpoint === 'mobile' && !!me;

  return (
    <View style={styles.header}>
      <Text style={[styles.title, { color: theme.text }]} numberOfLines={1}>
        {title}
      </Text>
      <View style={styles.right}>
        {actions}
        {onSearch && (
          <Pressable onPress={onSearch} hitSlop={8} accessibilityLabel="검색" style={styles.iconBtn}>
            <Ionicons name="search" size={20} color={theme.text} />
          </Pressable>
        )}
        {links && links.length > 0 && (
          <View style={styles.links}>
            {links.map((l) => (
              <Pressable key={l.label} onPress={l.onPress} hitSlop={8}>
                <Text style={[styles.link, { color: theme.primaryInk }]}>{l.label}</Text>
              </Pressable>
            ))}
          </View>
        )}
        {avatarVisible && me && (
          <Pressable onPress={openProfileMenu} hitSlop={8} accessibilityLabel="내 메뉴" style={styles.avatarBtn}>
            <MemberAvatar personId={me.personId} size="md" />
          </Pressable>
        )}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  header: {
    paddingTop: 4,
    paddingRight: 12,
    paddingBottom: 8,
    paddingLeft: 16,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: Spacing.two,
  },
  title: { fontSize: 22, fontWeight: '700', flexShrink: 1 },
  right: { flexDirection: 'row', alignItems: 'center', gap: Spacing.three },
  // 보정 492: 터치 영역 44×44 원형.
  iconBtn: { width: 44, height: 44, borderRadius: 22, alignItems: 'center', justifyContent: 'center' },
  links: { flexDirection: 'row', gap: Spacing.three },
  link: { fontSize: 15, fontWeight: '600' },
  avatarBtn: { padding: 2 },
});
