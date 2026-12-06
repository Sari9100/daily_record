import { Ionicons } from '@expo/vector-icons';

/**
 * 탭 재구성(18번 §2.2): 홈 · 캘린더 · ＋ · 가계부 · 이벤트.
 * 이 파일 하나가 탭 아이콘·라벨·라우트의 단일 진실 원천이다. `AppTabBar`와
 * `app/(tabs)/_layout.tsx` 모두 여기서 읽는다.
 */
export type NavTabKey = 'home' | 'calendar' | 'ledger' | 'events';

export type NavTab = {
  key: NavTabKey;
  /** `app/(tabs)/<screenName>.tsx` — Tabs.Screen의 name. */
  screenName: string;
  /** 직접 이동(react-native-web 등)용 href. */
  route: string;
  label: string;
  icon: keyof typeof Ionicons.glyphMap;
};

export const NAV_TABS: NavTab[] = [
  { key: 'home', screenName: 'index', route: '/', label: '홈', icon: 'home-outline' },
  { key: 'calendar', screenName: 'calendar', route: '/calendar', label: '캘린더', icon: 'calendar-outline' },
  { key: 'ledger', screenName: 'ledger', route: '/ledger', label: '가계부', icon: 'wallet-outline' },
  { key: 'events', screenName: 'events', route: '/events', label: '이벤트', icon: 'sparkles-outline' },
];

/** ＋ 는 실제 라우트가 없다 — 탭 이동 대신 `store/quickAdd.ts`의 시트를 연다(AppTabBar가 직접 그림). */
export const PLUS_TAB = {
  label: '빠른 추가',
  icon: 'add' as keyof typeof Ionicons.glyphMap,
};

/**
 * 탭바에서는 숨기지만 라우트는 유지한다(북마크·StandBy 호환, 18번 §2.2).
 * `Tabs.Screen`에 `options={{ href: null }}`로 적용 — 등록은 유지되고 탭 UI에서만 빠진다.
 */
export const HIDDEN_TAB_SCREENS = ['schedule', 'diary', 'more'] as const;
