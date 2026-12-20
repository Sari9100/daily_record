import { Platform } from 'react-native';
import * as SecureStore from 'expo-secure-store';

/**
 * 토큰 저장소 (docs/06, frontend/CLAUDE.md 0).
 * - 네이티브: expo-secure-store (refresh token 만 영속 — access 는 메모리/store).
 * - 웹: 메모리 (MVP — 새로고침 시 재로그인). XSS 토큰 탈취 방지가 이유.
 * - 예외: /standby(상시 스탠바이 대시보드)와, [N-W P4] iPhone 홈 화면 앱(standalone PWA)으로 실행
 *   중일 때는 localStorage에 영속화한다(XSS 노출 범위가 넓어지는 트레이드오프를 감수 —
 *   features/01_standby_dashboard_design.md §5, architecture/44 P4 참고). 그 외(브라우저 탭) 경로는
 *   기존 메모리 정책 그대로.
 */

const REFRESH_KEY = 'familyos.refreshToken';
const memory: Record<string, string> = {};

function isStandbyRoute(): boolean {
  return typeof window !== 'undefined' && window.location.pathname.startsWith('/standby');
}

/**
 * [N-W P4, N-4a P20] 홈 화면에 추가해 실행 중인지 — iOS Safari는 `navigator.standalone`, 그 외
 * (Android Chrome 등)는 `display-mode: standalone` 미디어쿼리로 판정한다. 경로와 무관하므로
 * `_layout.tsx`의 `/standby` 폴링(경로 기준)은 바꾸지 않는다. `lib/push.ts`가 iOS 홈 화면 앱 판정에
 * 재사용하므로 export한다.
 */
export function isStandaloneWebApp(): boolean {
  if (typeof window === 'undefined') return false;
  const standaloneMedia = window.matchMedia?.('(display-mode: standalone)').matches === true;
  const iosStandalone = (window.navigator as Navigator & { standalone?: boolean }).standalone === true;
  return standaloneMedia || iosStandalone;
}

export async function saveRefreshToken(token: string): Promise<void> {
  if (Platform.OS === 'web') {
    if (isStandbyRoute() || isStandaloneWebApp()) {
      window.localStorage.setItem(REFRESH_KEY, token);
      return;
    }
    memory[REFRESH_KEY] = token;
    return;
  }
  await SecureStore.setItemAsync(REFRESH_KEY, token);
}

export async function loadRefreshToken(): Promise<string | null> {
  if (Platform.OS === 'web') {
    if (isStandbyRoute() || isStandaloneWebApp()) {
      return window.localStorage.getItem(REFRESH_KEY);
    }
    return memory[REFRESH_KEY] ?? null;
  }
  return (await SecureStore.getItemAsync(REFRESH_KEY)) ?? null;
}

export async function clearRefreshToken(): Promise<void> {
  if (Platform.OS === 'web') {
    if (isStandbyRoute() || isStandaloneWebApp()) {
      window.localStorage.removeItem(REFRESH_KEY);
      return;
    }
    delete memory[REFRESH_KEY];
    return;
  }
  await SecureStore.deleteItemAsync(REFRESH_KEY);
}
