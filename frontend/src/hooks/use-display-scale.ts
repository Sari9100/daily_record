import { useEffect } from 'react';
import { Platform } from 'react-native';
import { usePathname } from 'expo-router';

import { applyViewport } from '@/lib/displayScale';

/**
 * UX-B B5 ② — 경로가 바뀌거나(예: `/standby` 진입·이탈) 기기가 회전/리사이즈될 때마다 viewport
 * 메타를 다시 계산해 적용한다. 설정에서 배율을 바꿀 때는 이 훅이 아니라 `location.reload()`로
 * 처리한다(B6 — 메타만 바꿔서는 레이아웃이 안 따라올 위험이 있어서다).
 */
export function useDisplayScale(): void {
  const pathname = usePathname();

  useEffect(() => {
    if (Platform.OS !== 'web' || typeof window === 'undefined') return undefined;

    applyViewport(pathname ?? '/');

    const reapply = () => applyViewport(pathname ?? '/');
    window.addEventListener('resize', reapply);
    window.addEventListener('orientationchange', reapply);
    return () => {
      window.removeEventListener('resize', reapply);
      window.removeEventListener('orientationchange', reapply);
    };
  }, [pathname]);
}
