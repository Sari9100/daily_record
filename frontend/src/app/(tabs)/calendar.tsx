import { useState } from 'react';
import { StyleSheet, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useLocalSearchParams, useRouter } from 'expo-router';

import { SegmentedControl } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { ScheduleScreen } from '@/screens/ScheduleScreen';
import { DiaryScreen } from '@/screens/DiaryScreen';

type Segment = 'schedule' | 'diary';

/**
 * 캘린더 탭(18번 §2.2) — 상단 세그먼트 [일정|기록]으로 기존 두 화면을 그대로 전환한다.
 * 일정·기록 레이어 통합은 임시(UX-6에서 다시 손본다). `?view=schedule|diary` 쿼리를
 * 초기 세그먼트로 읽고, 세그먼트를 바꾸면 URL도 맞춰 바꿔서 ＋ 시트가 현재 위치를 알 수 있게 한다.
 *
 * `view` 쿼리 → `segment` 동기화는 effect 대신 렌더 중 상태 보정(React 공식 패턴)으로 한다
 * (effect 안에서 setState를 바로 호출하면 리렌더가 한 번 더 생겨 `react-hooks/set-state-in-effect`에 걸린다).
 */
export default function CalendarScreen() {
  const theme = useTheme();
  const router = useRouter();
  const { view } = useLocalSearchParams<{ view?: string }>();
  const [segment, setSegment] = useState<Segment>(view === 'diary' ? 'diary' : 'schedule');
  const [syncedView, setSyncedView] = useState(view);

  if (view !== syncedView) {
    setSyncedView(view);
    if (view === 'diary' || view === 'schedule') setSegment(view);
  }

  const onChange = (next: Segment) => {
    setSegment(next);
    router.setParams({ view: next });
  };

  return (
    <View style={[styles.root, { backgroundColor: theme.background }]}>
      <SafeAreaView edges={['top']} style={styles.segBar}>
        <SegmentedControl
          options={[
            { value: 'schedule', label: '일정' },
            { value: 'diary', label: '기록' },
          ]}
          value={segment}
          onChange={onChange}
        />
      </SafeAreaView>
      <View style={styles.body}>{segment === 'schedule' ? <ScheduleScreen /> : <DiaryScreen />}</View>
    </View>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1 },
  segBar: { paddingHorizontal: Spacing.three, paddingTop: Spacing.two },
  body: { flex: 1 },
});
