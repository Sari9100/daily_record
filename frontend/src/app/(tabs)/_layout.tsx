import { Tabs } from 'expo-router';

import { AppTabBar, type AppTabBarProps } from '@/components/AppTabBar';
import { HIDDEN_TAB_SCREENS, NAV_TABS } from '@/constants/nav';
import { useBreakpoint } from '@/hooks/use-breakpoint';

/**
 * 반응형 셸(18번 §2.2). 모든 플랫폼에서 `Tabs` + 커스텀 `tabBar`를 쓰고, 브레이크포인트에 따라
 * `tabBarPosition`(모바일=하단, 그 외=좌측)과 `AppTabBar`의 모양(하단바/레일/사이드바)만 바꾼다.
 * 예전의 `Platform.OS === 'web'` 전용 `WebSidebarLayout`(항상 220px 고정 사이드바)은 폐기한다 —
 * 그게 좁은 화면에서 웹이 깨지던 원인이었다.
 *
 * `/schedule` `/diary` `/more` 는 북마크·StandBy 호환을 위해 라우트는 유지하고
 * `href: null`로 탭 바에서만 숨긴다(라우트 등록은 그대로, 탭 UI에만 노출 안 됨).
 */
export default function TabsLayout() {
  const breakpoint = useBreakpoint();

  return (
    <Tabs
      tabBar={(props) => <AppTabBar {...(props as unknown as AppTabBarProps)} />}
      screenOptions={{
        headerShown: false,
        tabBarPosition: breakpoint === 'mobile' ? 'bottom' : 'left',
      }}>
      {NAV_TABS.map((tab) => (
        <Tabs.Screen key={tab.screenName} name={tab.screenName} options={{ title: tab.label }} />
      ))}
      {HIDDEN_TAB_SCREENS.map((name) => (
        <Tabs.Screen key={name} name={name} options={{ href: null }} />
      ))}
    </Tabs>
  );
}
