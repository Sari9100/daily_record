import { Platform, useWindowDimensions } from 'react-native';

export type Breakpoint = 'mobile' | 'tablet' | 'desktop' | 'wide';

/** 13번 §5.2: <640 mobile, 640~1023 tablet, 1024~1279 desktop(좁은), ≥1280 wide. 네이티브는 항상 mobile. */
export function useBreakpoint(): Breakpoint {
  const { width } = useWindowDimensions();
  if (Platform.OS !== 'web') return 'mobile';
  if (width < 640) return 'mobile';
  if (width < 1024) return 'tablet';
  if (width < 1280) return 'desktop';
  return 'wide';
}
