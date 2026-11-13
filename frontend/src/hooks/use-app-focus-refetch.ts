import { useEffect } from 'react';
import { AppState, type AppStateStatus, Platform } from 'react-native';
import { focusManager } from '@tanstack/react-query';

/**
 * RN(iOS/Android)에서는 TanStack Query의 refetchOnWindowFocus가 브라우저
 * visibilitychange만 듣기 때문에 동작하지 않는다 — AppState('active') 전환을
 * focusManager.setFocused()로 직접 연결해줘야 "앱이 다시 보일 때(탭 전환/절전 해제)
 * 포커스 쿼리 재조회"가 성립한다(react-native 공식 문서가 권장하는 연결 방식).
 * 웹(Platform.OS==='web')에서는 브라우저 visibilitychange가 이미 동작하므로 아무것도
 * 하지 않는다(중복 연결 방지).
 */
export function useAppFocusRefetch(): void {
  useEffect(() => {
    if (Platform.OS === 'web') return;

    const onChange = (status: AppStateStatus) => {
      focusManager.setFocused(status === 'active');
    };
    const subscription = AppState.addEventListener('change', onChange);
    return () => subscription.remove();
  }, []);
}
