import { Platform, Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';

import { NAV_TABS, PLUS_TAB, type NavTab } from '@/constants/nav';
import { Radius, Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { useAuthStore } from '@/store/auth';
import { useQuickAddStore } from '@/store/quickAdd';
import { useProfileMenuStore } from '@/store/profileMenu';
import { MemberAvatar } from '@/components/ui/MemberAvatar';
import { OfflineBanner } from '@/components/ui/OfflineBanner';
import { QuickAddSheet } from '@/components/QuickAddSheet';
import { EventCreateSheet } from '@/components/EventCreateSheet';
import { ProfileMenu } from '@/components/ProfileMenu';
import { PhotoViewer } from '@/components/photo/PhotoViewer';

/**
 * `Tabs`의 `tabBar` 렌더 프롭(18번 §2.2). react-navigation의 `BottomTabBarProps`를
 * expo-router가 공개 타입으로 재노출하지 않아서, 실제로 쓰는 부분만 최소로 타입을 둔다
 * (구조적 타이핑이라 실제 props를 그대로 전달해도 문제 없다).
 */
type TabRoute = { key: string; name: string };
type TabState = { routes: TabRoute[]; index: number };
type TabNavigation = {
  navigate: (name: string) => void;
  emit: (e: { type: string; target: string; canPreventDefault?: boolean }) => { defaultPrevented: boolean };
};
export type AppTabBarProps = { state: TabState; navigation: TabNavigation };

/**
 * 반응형 셸의 탭바(18번 §2.2): mobile=하단 바(4탭+가운데 ＋), tablet/desktop=72px 아이콘 레일,
 * wide=214px 라벨 사이드바. ＋ 와 아바타(메뉴)는 라우트가 아니라 이 컴포넌트가 직접 그린다.
 * ＋ 시트·이벤트 만들기 시트·아바타 메뉴를 여기 한 번만 마운트한다(셸 전체에 하나).
 */
// UX-A U1: 비서는 (tabs) 라우트가 아니라 Stack 화면(`app/assistant.tsx`)이라 `state.routes`에
// 없다. NAV_TABS는 바꾸지 않고(§2 금지), ＋처럼 이 컴포넌트가 직접 그리는 특수 항목으로 둔다.
// 웹에서만 보인다 — 네이티브는 아직 비서를 쓸 수 없다(N-7에서 연다).
// UX-B B8: 모바일 하단 탭 바에서는 뺐다(칸이 좁아 아이콘·간격을 키우기 어려워서, architecture/48) —
// 레일·사이드바(태블릿·데스크톱)에는 그대로 둔다. 모바일에서는 비서 전용 홈 화면 아이콘(UX-A2)과
// 프로필 메뉴의 "Hermes 비서"로 연다.
const ASSISTANT_TAB = { label: '비서', icon: 'chatbubbles-outline' as keyof typeof Ionicons.glyphMap };

export function AppTabBar({ state, navigation }: AppTabBarProps) {
  const theme = useTheme();
  const breakpoint = useBreakpoint();
  const router = useRouter();
  const me = useAuthStore((s) => s.me);
  const openQuickAdd = useQuickAddStore((s) => s.open);
  const openProfileMenu = useProfileMenuStore((s) => s.open);
  const isWeb = Platform.OS === 'web';

  const findIndex = (tab: NavTab) => state.routes.findIndex((r) => r.name === tab.screenName);

  const goTo = (routeIndex: number) => {
    const route = state.routes[routeIndex];
    const isFocused = state.index === routeIndex;
    const event = navigation.emit({ type: 'tabPress', target: route.key, canPreventDefault: true });
    if (!isFocused && !event.defaultPrevented) {
      navigation.navigate(route.name);
    }
  };

  // `raised`=true는 모바일 하단 탭 바의 가운데 ＋(목업 `.tab.plus` — 위로 20 떠 있고 파란 그림자).
  // 레일(태블릿/데스크톱)에서는 평범한 원형 버튼으로 그린다.
  const plusButton = (size: number, raised = false) => (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={PLUS_TAB.label}
      hitSlop={8}
      onPress={openQuickAdd}
      style={[
        styles.plus,
        { width: size, height: size, borderRadius: size / 2, backgroundColor: theme.primary },
        raised && styles.plusRaised,
      ]}>
      <Ionicons name={PLUS_TAB.icon} size={28} color="#fff" />
    </Pressable>
  );

  const avatarButton = (
    me && (
      <Pressable accessibilityRole="button" accessibilityLabel="내 메뉴" hitSlop={8} onPress={openProfileMenu}>
        <MemberAvatar personId={me.personId} size="md" />
      </Pressable>
    )
  );

  const tabItem = (tab: NavTab, variant: 'mobile' | 'rail' | 'sidebar') => {
    const routeIndex = findIndex(tab);
    if (routeIndex === -1) return null;
    const isFocused = state.index === routeIndex;
    // 활성 탭 글자·아이콘은 잉크색(primaryInk) — primary는 채움(버튼·＋)에만 쓴다(스펙 §1 규칙 2).
    const color = isFocused ? theme.primaryInk : theme.textSecondary;
    const base = variant === 'mobile' ? styles.mobileItem : variant === 'rail' ? styles.railItem : styles.sidebarItem;
    // 아이콘만 있는 rail 모드는 라벨을 bold 할 수 없으니, 색 외에 배경(모양)으로도 활성 상태를 표시한다(접근성 — 색만으로 구분 금지).
    // 모바일 하단 탭은 목업(D-1)처럼 바탕 없이 글자색·굵기만으로 활성 상태를 표시한다.
    const activeBg = isFocused && variant !== 'mobile' ? { backgroundColor: theme.primarySurface, borderRadius: Radius.md } : null;
    return (
      <Pressable
        key={tab.key}
        accessibilityRole="tab"
        accessibilityState={{ selected: isFocused }}
        accessibilityLabel={tab.label}
        hitSlop={8}
        onPress={() => goTo(routeIndex)}
        style={[base, activeBg]}>
        {/* UX-B B9: 모바일 하단 탭만 20→22(architecture/48) — 비서가 빠져 5칸이라 폭 여유가 있다. */}
        <Ionicons name={tab.icon} size={variant === 'mobile' ? 22 : 20} color={color} />
        {variant !== 'rail' && (
          <Text style={[styles.itemLabel, { color, fontWeight: isFocused ? '700' : '500' }]} numberOfLines={1}>
            {tab.label}
          </Text>
        )}
      </Pressable>
    );
  };

  // 라우트가 아니라 `router.push`로 이동하므로 `state.index` 기준 활성 표시가 없다(U1).
  // 레일·사이드바 전용(B8) — 모바일 하단 탭 바에는 더 이상 두지 않는다.
  const assistantItem = (variant: 'rail' | 'sidebar') => {
    const base = variant === 'rail' ? styles.railItem : styles.sidebarItem;
    return (
      <Pressable
        key="assistant"
        accessibilityRole="tab"
        accessibilityLabel={ASSISTANT_TAB.label}
        hitSlop={8}
        onPress={() => router.push('/assistant')}
        style={base}>
        <Ionicons name={ASSISTANT_TAB.icon} size={20} color={theme.textSecondary} />
        {variant !== 'rail' && (
          <Text style={[styles.itemLabel, { color: theme.textSecondary }]} numberOfLines={1}>
            {ASSISTANT_TAB.label}
          </Text>
        )}
      </Pressable>
    );
  };

  const overlays = (
    <>
      <QuickAddSheet />
      <EventCreateSheet />
      <ProfileMenu />
      <OfflineBanner />
      {/* UX-D V3: 공용 사진 뷰어 — 셸에 한 번만 마운트. */}
      <PhotoViewer />
    </>
  );

  if (breakpoint === 'mobile') {
    const [left, right] = [NAV_TABS.slice(0, 2), NAV_TABS.slice(2)];
    return (
      <>
        <SafeAreaView edges={['bottom']} style={[styles.mobileBar, { backgroundColor: theme.surface, borderTopColor: theme.grid }]}>
          {left.map((tab) => tabItem(tab, 'mobile'))}
          {plusButton(50, true)}
          {right.map((tab) => tabItem(tab, 'mobile'))}
        </SafeAreaView>
        {overlays}
      </>
    );
  }

  const isWide = breakpoint === 'wide';

  return (
    <>
      <SafeAreaView
        edges={['left', 'top', 'bottom']}
        style={[
          styles.rail,
          { width: isWide ? 214 : 72, backgroundColor: theme.surface, borderRightColor: theme.grid },
        ]}>
        {isWide ? (
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={PLUS_TAB.label}
            hitSlop={8}
            onPress={openQuickAdd}
            style={[styles.newButton, { backgroundColor: theme.primary }]}>
            <Ionicons name={PLUS_TAB.icon} size={18} color="#fff" />
            <Text style={styles.newButtonLabel}>새로 만들기</Text>
          </Pressable>
        ) : (
          plusButton(48)
        )}

        <View style={styles.railItems}>
          {NAV_TABS.map((tab) => tabItem(tab, isWide ? 'sidebar' : 'rail'))}
          {isWeb && assistantItem(isWide ? 'sidebar' : 'rail')}
        </View>

        <View style={styles.railFooter}>{avatarButton}</View>
      </SafeAreaView>
      {overlays}
    </>
  );
}

const styles = StyleSheet.create({
  mobileBar: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-around',
    borderTopWidth: 1,
    minHeight: 80,
    paddingTop: Spacing.two,
    paddingHorizontal: Spacing.two - 2,
    paddingBottom: Spacing.four,
  },
  mobileItem: { flex: 1, alignItems: 'center', gap: 2, paddingVertical: Spacing.one, minHeight: 44, justifyContent: 'center' },
  railItem: { alignItems: 'center', paddingVertical: Spacing.two, minHeight: 44, justifyContent: 'center' },
  sidebarItem: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: Spacing.two,
    paddingHorizontal: Spacing.three,
    paddingVertical: Spacing.two + 2,
    minHeight: 44,
  },
  itemLabel: { fontSize: 11 },
  plus: { alignItems: 'center', justifyContent: 'center', marginVertical: Spacing.two, shadowColor: '#000', shadowOpacity: 0.2, shadowRadius: 6, shadowOffset: { width: 0, height: 3 }, elevation: 4 },
  // 모바일 탭 바의 가운데 ＋ 전용 — 위로 20 띄우고 파란 그림자(목업 `.tab.plus`).
  plusRaised: {
    marginVertical: 0,
    marginTop: -20,
    shadowColor: '#257de0',
    shadowOpacity: 0.4,
    shadowRadius: 12,
    shadowOffset: { width: 0, height: 4 },
    elevation: 6,
  },
  rail: { height: '100%', borderRightWidth: 1, alignItems: 'stretch', paddingVertical: Spacing.three, gap: Spacing.two },
  railItems: { flex: 1, gap: Spacing.one },
  railFooter: { alignItems: 'center', paddingVertical: Spacing.two },
  newButton: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: Spacing.one,
    marginHorizontal: Spacing.three,
    paddingVertical: Spacing.two + 2,
    borderRadius: Radius.pill,
  },
  newButtonLabel: { color: '#fff', fontSize: 14, fontWeight: '700' },
});
