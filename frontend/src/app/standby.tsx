import { useEffect, useRef, useState } from 'react';
import { StyleSheet, View, useWindowDimensions } from 'react-native';
import { useQueryClient } from '@tanstack/react-query';
import { format } from 'date-fns';

import { StandbyColors } from '@/components/standby/theme';
import { WidgetCarousel } from '@/components/standby/WidgetCarousel';
import { WidgetFor } from '@/components/standby/WidgetFor';
import { useAuthStore } from '@/store/auth';
import { saveRefreshToken } from '@/lib/storage';
import { useAppFocusRefetch } from '@/hooks/use-app-focus-refetch';
import { useStandbyStore } from '@/store/standby';

/** 목업 원본 비율(가로 거치 전제 — features/05_standby_redesign_carousel.md §0 결정 1). */
const STAGE_RATIO = 812 / 375;
const LEFT_ORDER = ['calendar', 'clock'];
const RIGHT_ORDER = ['schedule', 'todo', 'telegram'];
/** 자정이 지났는지 1분마다 확인(초 단위로 더 촘촘히 볼 필요 없음 — 날짜 갱신은 민감하지 않음). */
const MIDNIGHT_CHECK_MS = 60_000;

export default function StandbyScreen() {
  const refreshToken = useAuthStore((s) => s.refreshToken);
  const { width, height } = useWindowDimensions();
  const [leftIndex, setLeftIndex] = useState(0);
  const [rightIndex, setRightIndex] = useState(0);
  const queryClient = useQueryClient();
  const resetToToday = useStandbyStore((s) => s.resetToToday);
  const lastDateRef = useRef(format(new Date(), 'yyyy-MM-dd'));

  useAppFocusRefetch();

  // 로그인이 다른 경로에서 이뤄진 뒤 이 화면으로 넘어온 경우를 대비한 보정(Phase 1과 동일 —
  // 주 저장 경로는 app/_layout.tsx의 AuthGate가 담당, 여기는 백업용).
  useEffect(() => {
    if (refreshToken) {
      void saveRefreshToken(refreshToken);
    }
  }, [refreshToken]);

  // 자정 롤오버: 날짜가 바뀌면 선택날짜/보는달을 오늘로 되돌리고, 모든 schedules 쿼리를
  // 무효화해 강제 재조회한다(제안서 2.3절 "자정이 지나면 날짜와 모든 데이터를 갱신").
  useEffect(() => {
    const timer = setInterval(() => {
      const today = format(new Date(), 'yyyy-MM-dd');
      if (today !== lastDateRef.current) {
        lastDateRef.current = today;
        resetToToday();
        void queryClient.invalidateQueries({ queryKey: ['schedules'] });
      }
    }, MIDNIGHT_CHECK_MS);
    return () => clearInterval(timer);
  }, [queryClient, resetToToday]);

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
