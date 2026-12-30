import { useEffect, useRef } from 'react';
import { ActivityIndicator, Platform, View } from 'react-native';
import { Stack, useRouter, useSegments, usePathname } from 'expo-router';
import { GestureHandlerRootView } from 'react-native-gesture-handler';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { QueryClientProvider } from '@tanstack/react-query';
import { StatusBar } from 'expo-status-bar';

import { queryClient } from '@/lib/query';
import { useAuthStore } from '@/store/auth';
import { bootstrapSession } from '@/api/session';
import { saveRefreshToken } from '@/lib/storage';
import { Toast } from '@/components/ui/Toast';
import { PhotoViewer } from '@/components/photo/PhotoViewer';
import { useDisplayScale } from '@/hooks/use-display-scale';

/**
 * router.replace() 는 실제 브라우저 URL(window.location.pathname) 갱신을 비동기로 반영한다
 * (다음 틱 이후 — 호출 직후에는 아직 이전 경로다, 직접 재현 확인). lib/storage.ts 의
 * /standby 경로 판정은 window.location.pathname 을 직접 읽으므로, 경로가 실제로 target 과
 * 일치할 때까지 짧게 폴링한 뒤 저장한다(최대 20회 × 50ms = 1초, 실제로는 보통 한두 틱
 * 안에 갱신됨).
 *
 * [N-A A3, F4] 이 폴링은 웹 전용이다 — 네이티브는 `window`가 있어도(RN 전역) `window.location`이
 * 없어 `TypeError`로 로그인 직후 멈췄다. `Platform.OS !== 'web'`이면 바로 저장한다.
 */
function saveRefreshTokenAfterRouteSettles(target: string, refreshToken: string, attemptsLeft = 20): void {
  if (Platform.OS !== 'web' || typeof window === 'undefined' || !window.location) {
    void saveRefreshToken(refreshToken);
    return;
  }
  if (window.location.pathname === target || attemptsLeft <= 0) {
    void saveRefreshToken(refreshToken);
    return;
  }
  setTimeout(() => saveRefreshTokenAfterRouteSettles(target, refreshToken, attemptsLeft - 1), 50);
}

/** 인증 상태에 따라 로그인/메인을 가르는 게이트. */
function AuthGate() {
  const status = useAuthStore((s) => s.status);
  const segments = useSegments();
  const router = useRouter();
  const pathname = usePathname();
  // 로그인 전 가려던 경로(예: /standby)를 기억해뒀다가 로그인 성공 시 그곳으로 돌려보낸다.
  const intendedPathRef = useRef<Parameters<typeof router.replace>[0] | null>(null);

  useEffect(() => {
    void bootstrapSession();
  }, []);

  useEffect(() => {
    if (status === 'loading') {
      return;
    }
    const inLogin = segments[0] === 'login';
    if (status === 'authenticated' && inLogin) {
      const target = intendedPathRef.current;
      intendedPathRef.current = null;
      const finalTarget = target && target !== '/login' ? target : '/';
      router.replace(finalTarget);
      // StandbyScreen 자체의 useEffect는 Zustand 상태 변경이 라우트 전환보다 먼저
      // 감지돼(화면이 백그라운드에 프리즈된 채로 있다가) 너무 이른 시점에 실행되므로
      // 타이밍을 신뢰할 수 없었다(직접 재현 확인) — 대신 여기서 라우트가 실제로 정착된
      // 뒤 재저장한다.
      const refreshToken = useAuthStore.getState().refreshToken;
      if (refreshToken) {
        // 이 앱에서 intendedPathRef/finalTarget 은 항상 pathname 문자열(또는 '/', '/login')
        // 뿐이다 — expo-router 의 Href 타입은 객체 형태도 허용하지만 여기선 쓰지 않는다.
        saveRefreshTokenAfterRouteSettles(finalTarget as string, refreshToken);
      }
    } else if (status === 'unauthenticated' && !inLogin) {
      intendedPathRef.current = pathname as Parameters<typeof router.replace>[0];
      router.replace('/login');
    }
  }, [status, segments, router, pathname]);

  if (status === 'loading') {
    return (
      <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center' }}>
        <ActivityIndicator />
      </View>
    );
  }
  return (
    <Stack screenOptions={{ headerShown: false }}>
      <Stack.Screen
        name="transaction/new"
        options={{ presentation: 'transparentModal', animation: 'slide_from_right', headerShown: false }}
      />
      <Stack.Screen
        name="transaction/[id]"
        options={{ presentation: 'transparentModal', animation: 'slide_from_right', headerShown: false }}
      />
      <Stack.Screen name="accounts" options={{ headerShown: true, title: '계좌 관리' }} />
      <Stack.Screen name="categories" options={{ headerShown: true, title: '카테고리 관리' }} />
      <Stack.Screen name="statistics" options={{ headerShown: true, title: '통계' }} />
      <Stack.Screen
        name="schedule/new"
        options={{ presentation: 'transparentModal', animation: 'slide_from_right', headerShown: false }}
      />
      <Stack.Screen
        name="schedule/[id]"
        options={{ presentation: 'transparentModal', animation: 'slide_from_right', headerShown: false }}
      />
      <Stack.Screen
        name="diary/new"
        options={{ presentation: 'transparentModal', animation: 'slide_from_right', headerShown: false }}
      />
      <Stack.Screen
        name="diary/[id]"
        options={{ presentation: 'transparentModal', animation: 'slide_from_right', headerShown: false }}
      />
      <Stack.Screen name="collections" options={{ headerShown: true, title: '이벤트' }} />
      <Stack.Screen name="collection/[id]" options={{ headerShown: true, title: '이벤트 요약' }} />
      <Stack.Screen name="family" options={{ headerShown: true, title: '가족·구성원' }} />
      <Stack.Screen name="integrations" options={{ headerShown: true, title: '외부연동' }} />
      <Stack.Screen name="capture-devices" options={{ headerShown: true, title: '결제 알림 연동' }} />
      <Stack.Screen name="capture-notifications" options={{ headerShown: true, title: '받은 알림' }} />
      <Stack.Screen name="settings" options={{ headerShown: true, title: '개인 설정' }} />
      <Stack.Screen name="photos/unsorted" options={{ headerShown: true, title: '미정리 사진' }} />
      <Stack.Screen name="notifications" options={{ headerShown: true, title: '알림' }} />
      <Stack.Screen name="ledger-history" options={{ headerShown: true, title: '변경 내역' }} />
      <Stack.Screen name="change-password" options={{ headerShown: true, title: '비밀번호 변경' }} />
    </Stack>
  );
}

export default function RootLayout() {
  useDisplayScale();
  return (
    <GestureHandlerRootView style={{ flex: 1 }}>
      <QueryClientProvider client={queryClient}>
        <SafeAreaProvider>
          <StatusBar style="auto" />
          <AuthGate />
          <Toast />
          {/* [UX-D F1] AppTabBar는 (tabs) 묶음이 마운트됐을 때만 존재한다 — 이벤트·기록 상세를
              주소 직접 접근·새로고침·푸시 알림으로 바로 열면 탭 묶음이 없어 거기 있던 뷰어도
              없었다(problems/47 F1). Toast와 같은 이유로 루트에 둔다. */}
          <PhotoViewer />
        </SafeAreaProvider>
      </QueryClientProvider>
    </GestureHandlerRootView>
  );
}
