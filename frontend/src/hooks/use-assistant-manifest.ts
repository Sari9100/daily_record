import { useEffect } from 'react';
import { Platform } from 'react-native';

/**
 * UX-A U3: 비서 화면이 마운트돼 있는 동안만 웹 매니페스트와 홈 화면 제목을 비서 전용으로
 * 바꾼다(iOS Safari "홈 화면에 추가"가 그 순간 DOM 값을 쓴다는 가정, architecture/46 A7).
 * 언마운트 시 마운트 직전 값으로 되돌린다. 웹 전용 — 네이티브에는 해당 DOM이 없다.
 */
export function useAssistantManifest(): void {
  useEffect(() => {
    if (Platform.OS !== 'web' || typeof document === 'undefined') return undefined;

    const manifestLink = document.querySelector<HTMLLinkElement>('link[rel="manifest"]');
    const titleMeta = document.querySelector<HTMLMetaElement>('meta[name="apple-mobile-web-app-title"]');
    const prevHref = manifestLink?.getAttribute('href') ?? null;
    const prevTitle = titleMeta?.getAttribute('content') ?? null;

    manifestLink?.setAttribute('href', '/manifest-assistant.json');
    titleMeta?.setAttribute('content', '비서');

    return () => {
      if (prevHref !== null) manifestLink?.setAttribute('href', prevHref);
      if (prevTitle !== null) titleMeta?.setAttribute('content', prevTitle);
    };
  }, []);
}
