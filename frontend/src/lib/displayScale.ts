import { Platform } from 'react-native';

/**
 * UX-B(architecture/48) — 휴대폰 웹에서만 viewport 메타의 폭을 "기기폭 ÷ 배율"로 바꿔 화면 전체를
 * 같은 비율로 키운다(B1~B6). HF-2(architecture/49) Z1·Z2 — 휴대폰 웹이면 배율과 상관없이 항상
 * `maximum-scale`을 붙여 iOS의 입력칸 자동 확대를 막는다. 이 파일이 computeViewport 로직의 단일
 * 진실 원천이다 — `app/+html.tsx`의 인라인 스크립트는 이 로직을 문자열로 옮긴 사본이니, 여기를
 * 고치면 그쪽도 같이 고친다.
 */

export type DisplayScaleKey = 'normal' | 'large' | 'xlarge';

/** 보통/크게/아주 크게. 기본값은 "크게"(B1). */
export const DISPLAY_SCALE_VALUES: Record<DisplayScaleKey, number> = {
  normal: 1,
  large: 1.15,
  xlarge: 1.3,
};

export const DEFAULT_DISPLAY_SCALE: DisplayScaleKey = 'large';

export const DEFAULT_VIEWPORT = 'width=device-width, initial-scale=1, shrink-to-fit=no';

/** 이 폭보다 짧은 변이 작아야 "휴대폰"으로 본다(B2) — 태블릿·데스크톱은 그대로 둔다. */
const MOBILE_SHORT_SIDE_MAX = 640;

const STORAGE_KEY = 'familyos.displayScale';

function isDisplayScaleKey(v: unknown): v is DisplayScaleKey {
  return v === 'normal' || v === 'large' || v === 'xlarge';
}

/** 네이티브는 아무것도 저장하지 않는다(B1) — 항상 기본값만 반환. */
export function getDisplayScaleKey(): DisplayScaleKey {
  if (Platform.OS !== 'web') return DEFAULT_DISPLAY_SCALE;
  try {
    const raw = typeof localStorage !== 'undefined' ? localStorage.getItem(STORAGE_KEY) : null;
    return isDisplayScaleKey(raw) ? raw : DEFAULT_DISPLAY_SCALE;
  } catch {
    return DEFAULT_DISPLAY_SCALE;
  }
}

export function setDisplayScaleKey(key: DisplayScaleKey): void {
  if (Platform.OS !== 'web') return;
  try {
    if (typeof localStorage !== 'undefined') localStorage.setItem(STORAGE_KEY, key);
  } catch {
    // 스토리지를 쓸 수 없으면(사생활 보호 모드 등) 조용히 무시 — 기본값으로 계속 동작.
  }
}

export function getDisplayScale(): number {
  return DISPLAY_SCALE_VALUES[getDisplayScaleKey()];
}

/**
 * 짧은 변이 640 미만인 웹(B2)인지 — 설정 화면에서 "화면 크기" 항목을 보일지 판단할 때도 쓴다(B7).
 * SSR 중에는 `window`가 없으므로 false(이 앱은 CSR이라 실제로는 발생하지 않지만 방어적으로 둔다).
 */
export function isMobileWeb(): boolean {
  if (Platform.OS !== 'web' || typeof window === 'undefined' || !window.screen) return false;
  return Math.min(window.screen.width, window.screen.height) < MOBILE_SHORT_SIDE_MAX;
}

/**
 * B4·HF-2 Z1 — 순수 함수. screenW/screenH는 방향에 무관한 기기의 두 변(어느 쪽이 가로/세로인지는
 * `landscape`로 판단). `/standby`는 항상 기본값(B3), 짧은 변이 640 이상이면 태블릿·데스크톱으로 보고
 * 기본값(둘 다 `maximum-scale` 없음) — 그 둘을 뺀 휴대폰 웹에서는 배율(scale)과 상관없이 항상
 * `maximum-scale`을 붙인다(Z1 — iOS가 이 값을 보면 입력칸 자동 확대를 하지 않는다): scale이
 * 1(보통)이면 `width=device-width, initial-scale=1, maximum-scale=1`, 아니면
 * `width=${기기폭/scale 반올림}, initial-scale=${scale}, maximum-scale=${scale}`.
 */
export function computeViewport(
  screenW: number,
  screenH: number,
  landscape: boolean,
  scale: number,
  pathname: string,
): string {
  if (pathname === '/standby') return DEFAULT_VIEWPORT;

  const shortSide = Math.min(screenW, screenH);
  if (shortSide >= MOBILE_SHORT_SIDE_MAX) return DEFAULT_VIEWPORT;
  if (scale === 1) return 'width=device-width, initial-scale=1, maximum-scale=1, shrink-to-fit=no';

  const longSide = Math.max(screenW, screenH);
  const deviceWidth = landscape ? longSide : shortSide;
  return `width=${Math.round(deviceWidth / scale)}, initial-scale=${scale}, maximum-scale=${scale}, shrink-to-fit=no`;
}

/** 현재 화면(screen 크기·방향·경로)과 설정값으로 viewport 메타를 다시 계산해 적용한다(B5 ②). */
export function applyViewport(pathname: string): void {
  if (Platform.OS !== 'web' || typeof document === 'undefined' || typeof window === 'undefined' || !window.screen) {
    return;
  }
  const meta = document.querySelector<HTMLMetaElement>('meta[name="viewport"]');
  if (!meta) return;

  const landscape = typeof window.matchMedia === 'function' && window.matchMedia('(orientation: landscape)').matches;
  const content = computeViewport(window.screen.width, window.screen.height, landscape, getDisplayScale(), pathname);
  meta.setAttribute('content', content);
}
