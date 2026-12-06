import { Modal, StyleSheet, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';

import { useOnline } from '@/hooks/use-online';
import { Banner } from './Banner';

/**
 * 오프라인일 때만 보이는 배너(목업 H4). 셸 상단 1곳에 마운트한다(`AppTabBar.tsx`의 overlays).
 * `AppTabBar`는 `Tabs`의 `tabBar` 렌더 프롭이라 그 출력이 탭바 영역에만 자리 잡을 수 있어
 * (절대위치로 둬도 진짜 화면 최상단에 붙지 않음) — 다른 셸 오버레이(QuickAddSheet 등)와 같은 방식으로
 * `Modal`(backdrop 없이 passthrough)을 써서 마운트 위치와 무관하게 실제 화면 맨 위에 그린다.
 */
export function OfflineBanner() {
  const online = useOnline();
  if (online) return null;
  return (
    <Modal visible transparent animationType="fade" statusBarTranslucent>
      <View style={styles.wrap} pointerEvents="box-none">
        <SafeAreaView edges={['top']} style={styles.inner} pointerEvents="box-none">
          <Banner variant="off" message="오프라인이에요. 연결되면 저장할 수 있어요." />
        </SafeAreaView>
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  wrap: { flex: 1 },
  inner: { paddingHorizontal: 16, paddingTop: 8 },
});
