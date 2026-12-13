import { StyleSheet, View, type DimensionValue, type StyleProp, type ViewStyle } from 'react-native';

import { useTheme } from '@/hooks/use-theme';

/**
 * 카드별 로딩 자리 표시(Y12, H1). 애니메이션 없음(움직임 줄이기 고려 불필요) — 회색 블록으로 자리만 잡는다.
 * 이미 캐시된 값이 있으면 호출부가 이 블록 대신 바로 내용을 그린다.
 */
export function SkeletonBlock({
  width = '100%',
  height = 14,
  style,
}: {
  width?: DimensionValue;
  height?: number;
  style?: StyleProp<ViewStyle>;
}) {
  const theme = useTheme();
  return <View style={[styles.block, { width, height, backgroundColor: theme.grid }, style]} />;
}

const styles = StyleSheet.create({
  block: { borderRadius: 6 },
});
