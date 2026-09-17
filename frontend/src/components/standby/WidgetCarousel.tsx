import { type ReactNode, useCallback, useEffect, useRef } from 'react';
import { Animated, Platform, StyleSheet, View } from 'react-native';
import {
  PanGestureHandler,
  State,
  type PanGestureHandlerGestureEvent,
  type PanGestureHandlerStateChangeEvent,
} from 'react-native-gesture-handler';

import { StandbyColors } from './theme';

const SWIPE_THRESHOLD = 42;
const CARD_GAP = 13;
/** RNWeb은 transform 애니메이션에 네이티브 드라이버를 지원하지 않는 경우가 있어 플랫폼 분기. */
const USE_NATIVE_DRIVER = Platform.OS !== 'web';

/**
 * order 안에서 현재 위치를 dir 방향으로 한 칸 이동시키되, 결과가 반대편 패널이 지금
 * 보여주는 위젯(otherKind)과 같으면 한 칸 더 건너뛴다(목업의 상호배타 로직 이식,
 * features/05_standby_redesign_carousel.md §4).
 */
function nextIndex(order: string[], current: number, dir: 1 | -1, otherKind: string | null): number {
  const n = order.length;
  let k = (((current + dir) % n) + n) % n;
  for (let i = 0; i < n; i++) {
    if (order[k] !== otherKind) break;
    k = (((k + dir) % n) + n) % n;
  }
  return k;
}

export function WidgetCarousel({
  order,
  index,
  onIndexChange,
  excludeKind,
  side,
  height,
  renderWidget,
}: {
  /** 이 패널이 순환할 위젯 kind 목록(예: ['clock','calendar','schedule','todo','telegram']). */
  order: string[];
  /** 현재 보여주는 kind의 order 내 인덱스(부모가 소유). */
  index: number;
  onIndexChange: (index: number) => void;
  /** 반대편 패널이 지금 보여주는 kind — 상호배타 판정용(null이면 제한 없음). */
  excludeKind: string | null;
  side: 'left' | 'right';
  /** 스테이지 높이(px) — 카드 1장의 높이와 동일. */
  height: number;
  renderWidget: (kind: string) => ReactNode;
}) {
  const translateY = useRef(new Animated.Value(-index * height)).current;
  const dragBase = useRef(-index * height);

  useEffect(() => {
    dragBase.current = -index * height;
    Animated.timing(translateY, {
      toValue: -index * height,
      duration: 260,
      useNativeDriver: USE_NATIVE_DRIVER,
    }).start();
  }, [index, height, translateY]);

  const onGestureEvent = useCallback(
    (e: PanGestureHandlerGestureEvent) => {
      translateY.setValue(dragBase.current + e.nativeEvent.translationY);
    },
    [translateY],
  );

  const onHandlerStateChange = useCallback(
    (e: PanGestureHandlerStateChangeEvent) => {
      if (e.nativeEvent.oldState !== State.ACTIVE) return;
      const { translationY } = e.nativeEvent;
      if (translationY < -SWIPE_THRESHOLD) {
        onIndexChange(nextIndex(order, index, 1, excludeKind));
      } else if (translationY > SWIPE_THRESHOLD) {
        onIndexChange(nextIndex(order, index, -1, excludeKind));
      } else {
        Animated.timing(translateY, {
          toValue: dragBase.current,
          duration: 220,
          useNativeDriver: USE_NATIVE_DRIVER,
        }).start();
      }
    },
    [order, index, excludeKind, onIndexChange, translateY],
  );

  return (
    <View style={[styles.pane, { height }]}>
      <View style={styles.clip}>
        <PanGestureHandler onGestureEvent={onGestureEvent} onHandlerStateChange={onHandlerStateChange}>
          <Animated.View style={{ transform: [{ translateY }] }}>
            {order.map((kind) => (
              <View key={kind} style={{ height, padding: CARD_GAP }}>
                <View style={styles.card}>
                  <View style={styles.divider} />
                  <View style={styles.dividerHighlight} />
                  {renderWidget(kind)}
                </View>
              </View>
            ))}
          </Animated.View>
        </PanGestureHandler>
      </View>
      <View style={[styles.dots, side === 'left' ? styles.dotsLeft : styles.dotsRight]}>
        {order.map((kind, i) => (
          <View key={kind} style={[styles.dot, i === index && styles.dotActive]} />
        ))}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  pane: { flex: 1, position: 'relative' },
  clip: { flex: 1, overflow: 'hidden' },
  card: {
    flex: 1,
    borderRadius: 15,
    backgroundColor: StandbyColors.card,
    borderTopWidth: 1,
    borderTopColor: StandbyColors.border,
    padding: 20,
    overflow: 'hidden',
  },
  divider: { position: 'absolute', left: 0, right: 0, top: '50%', height: 1, backgroundColor: 'rgba(0,0,0,0.6)' },
  dividerHighlight: {
    position: 'absolute',
    left: 0,
    right: 0,
    top: '50%',
    marginTop: 1,
    height: 1,
    backgroundColor: 'rgba(255,255,255,0.035)',
  },
  dots: { position: 'absolute', top: '50%', marginTop: -20, flexDirection: 'column', gap: 8 },
  dotsLeft: { left: 4 },
  dotsRight: { right: 4 },
  dot: { width: 3, height: 3, borderRadius: 1.5, backgroundColor: 'rgba(244,242,239,0.16)' },
  dotActive: { backgroundColor: StandbyColors.accent },
});
