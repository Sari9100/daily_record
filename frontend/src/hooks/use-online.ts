import { useEffect, useState } from 'react';
import { Platform } from 'react-native';

/**
 * 온라인/오프라인 상태(목업 H4). 웹: `navigator.onLine` 초기값 + `online`/`offline` 이벤트.
 * 네이티브: 오프라인 감지 패키지가 없어 항상 온라인으로 간주한다(스펙 §2 "토글" 표 참고).
 */
export function useOnline(): boolean {
  const [online, setOnline] = useState(() => {
    if (Platform.OS !== 'web' || typeof navigator === 'undefined') return true;
    return navigator.onLine;
  });

  useEffect(() => {
    if (Platform.OS !== 'web' || typeof window === 'undefined') return;
    const goOnline = () => setOnline(true);
    const goOffline = () => setOnline(false);
    window.addEventListener('online', goOnline);
    window.addEventListener('offline', goOffline);
    return () => {
      window.removeEventListener('online', goOnline);
      window.removeEventListener('offline', goOffline);
    };
  }, []);

  return online;
}
