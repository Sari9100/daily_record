import { Platform } from 'react-native';
import * as SecureStore from 'expo-secure-store';

/**
 * 토큰 저장소 (docs/06, frontend/CLAUDE.md 0).
 * - 네이티브: expo-secure-store (refresh token 만 영속 — access 는 메모리/store).
 * - 웹: 메모리 (MVP — 새로고침 시 재로그인). XSS 토큰 탈취 방지가 이유.
 * - 예외: /standby(상시 스탠바이 대시보드)는 탭이 며칠씩 열려 있어야 하므로 이 경로에서만
 *   localStorage에 영속화한다(XSS 노출 범위가 넓어지는 트레이드오프를 감수 —
 *   features/01_standby_dashboard_design.md §5 참고). 다른 모든 경로는 기존 메모리 정책
 *   그대로.
 */

const REFRESH_KEY = 'familyos.refreshToken';
const memory: Record<string, string> = {};

function isStandbyRoute(): boolean {
  return typeof window !== 'undefined' && window.location.pathname.startsWith('/standby');
}

export async function saveRefreshToken(token: string): Promise<void> {
  if (Platform.OS === 'web') {
    if (isStandbyRoute()) {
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
    if (isStandbyRoute()) {
      return window.localStorage.getItem(REFRESH_KEY);
    }
    return memory[REFRESH_KEY] ?? null;
  }
  return (await SecureStore.getItemAsync(REFRESH_KEY)) ?? null;
}

export async function clearRefreshToken(): Promise<void> {
  if (Platform.OS === 'web') {
    if (isStandbyRoute()) {
      window.localStorage.removeItem(REFRESH_KEY);
      return;
    }
    delete memory[REFRESH_KEY];
    return;
  }
  await SecureStore.deleteItemAsync(REFRESH_KEY);
}
