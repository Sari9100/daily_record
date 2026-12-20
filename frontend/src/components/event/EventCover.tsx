import { useState, type ReactNode } from 'react';
import { Image, Platform, StyleSheet, View, type StyleProp, type ViewStyle } from 'react-native';

import { mediaUrl } from '@/domain/config';

/**
 * 커버(X1) — 커버 사진이 없어서(서명 URL 미제공) id % 6 로 고르는 6색 그라데이션.
 * 웹은 `backgroundImage` 선형 그라데이션(RN-web 전용 스타일, 웹 분기 1곳), 네이티브는 첫 색 단색.
 */
const GRADIENTS: readonly [string, string, string][] = [
  ['#2b6cb0', '#63b3ed', '#f6ad55'],
  ['#2f855a', '#68d391', '#fbd38d'],
  ['#805ad5', '#d6bcfa', '#fbb6ce'],
  ['#c05621', '#f6ad55', '#faf089'],
  ['#2c7a7b', '#81e6d9', '#bee3f8'],
  ['#975a16', '#ecc94b', '#fefcbf'],
];

export function EventCover({
  id,
  imageUrl,
  height,
  radius = 0,
  children,
  style,
}: {
  id: number;
  /** [UX-D C7] 있으면 그라데이션 대신 사진을 꽉 채워(`cover`) 그린다. 불러오지 못하면 그라데이션으로 되돌린다. */
  imageUrl?: string | null;
  /** 지정하지 않으면 높이를 정하지 않는다(부모의 stretch로 채우는 가로 배치용, G2). */
  height?: number;
  radius?: number;
  children?: ReactNode;
  style?: StyleProp<ViewStyle>;
}) {
  const [imageFailed, setImageFailed] = useState(false);
  const showImage = !!imageUrl && !imageFailed;
  const colors = GRADIENTS[((id % GRADIENTS.length) + GRADIENTS.length) % GRADIENTS.length];

  const webStyle =
    Platform.OS === 'web'
      ? ({ backgroundImage: `linear-gradient(135deg, ${colors[0]}, ${colors[1]} 55%, ${colors[2]})` } as unknown as ViewStyle)
      : { backgroundColor: colors[0] };

  return (
    <View
      style={[
        styles.base,
        height != null ? { height } : styles.fill,
        { borderRadius: radius },
        showImage ? null : webStyle,
        style,
      ]}>
      {showImage && (
        <Image
          source={{ uri: mediaUrl(imageUrl as string) }}
          style={StyleSheet.absoluteFill}
          resizeMode="cover"
          onError={() => setImageFailed(true)}
        />
      )}
      {children}
    </View>
  );
}

const styles = StyleSheet.create({
  base: { overflow: 'hidden', width: '100%' },
  fill: { flex: 1 },
});
