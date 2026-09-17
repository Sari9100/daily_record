import { useEffect, useState } from 'react';
import { StyleSheet, View, useWindowDimensions } from 'react-native';

import { StandbyColors } from '@/components/standby/theme';
import { WidgetCarousel } from '@/components/standby/WidgetCarousel';
import { WidgetFor } from '@/components/standby/WidgetFor';
import { useAuthStore } from '@/store/auth';
import { saveRefreshToken } from '@/lib/storage';

/** 목업 원본 비율(가로 거치 전제 — features/05_standby_redesign_carousel.md §0 결정 1). */
const STAGE_RATIO = 812 / 375;
const LEFT_ORDER = ['clock', 'calendar', 'schedule', 'todo', 'telegram'];
const RIGHT_ORDER = ['schedule', 'todo', 'telegram', 'clock', 'calendar'];

export default function StandbyScreen() {
  const refreshToken = useAuthStore((s) => s.refreshToken);
  const { width, height } = useWindowDimensions();
  const [leftIndex, setLeftIndex] = useState(0);
  const [rightIndex, setRightIndex] = useState(0);

  // 로그인이 다른 경로에서 이뤄진 뒤 이 화면으로 넘어온 경우를 대비한 보정(Phase 1과 동일 —
  // 주 저장 경로는 app/_layout.tsx의 AuthGate가 담당, 여기는 백업용).
  useEffect(() => {
    if (refreshToken) {
      void saveRefreshToken(refreshToken);
    }
  }, [refreshToken]);

  const stageWidth = Math.min(width, height * STAGE_RATIO);
  const stageHeight = stageWidth / STAGE_RATIO;

  return (
    <View style={styles.safe}>
      <View style={[styles.stage, { width: stageWidth, height: stageHeight }]}>
        <WidgetCarousel
          order={LEFT_ORDER}
          index={leftIndex}
          onIndexChange={setLeftIndex}
          excludeKind={RIGHT_ORDER[rightIndex] ?? null}
          side="left"
          height={stageHeight}
          renderWidget={(kind) => <WidgetFor kind={kind} />}
        />
        <View style={styles.divider} />
        <WidgetCarousel
          order={RIGHT_ORDER}
          index={rightIndex}
          onIndexChange={setRightIndex}
          excludeKind={LEFT_ORDER[leftIndex] ?? null}
          side="right"
          height={stageHeight}
          renderWidget={(kind) => <WidgetFor kind={kind} />}
        />
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1, backgroundColor: StandbyColors.background, alignItems: 'center', justifyContent: 'center' },
  stage: { flexDirection: 'row', backgroundColor: StandbyColors.background },
  divider: { width: 1, backgroundColor: StandbyColors.divider, marginVertical: 26 },
});
