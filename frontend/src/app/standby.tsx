import { useEffect } from 'react';
import { StyleSheet, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';

import { ClockWidget } from '@/components/standby/ClockWidget';
import { ScheduleWidget } from '@/components/standby/ScheduleWidget';
import { TelegramSendWidget } from '@/components/standby/TelegramSendWidget';
import { TodoWidget } from '@/components/standby/TodoWidget';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useAuthStore } from '@/store/auth';
import { saveRefreshToken } from '@/lib/storage';

export default function StandbyScreen() {
  const theme = useTheme();
  const refreshToken = useAuthStore((s) => s.refreshToken);

  // 이 화면 마운트 시점에 이미 인증돼 있는 경우(예: localStorage에 저장된 토큰으로 부팅
  // 시 복구된 경우) 대비용 보정 — /login에서 돌아오는 주 경로의 저장은 app/_layout.tsx의
  // AuthGate가 라우트 전환 직후(경로가 실제로 확정된 시점) 담당한다. 자세한 이유는
  // _layout.tsx 주석 참고 — 이 화면 자체의 렌더 시점은 라우트 전환보다 먼저 일어날 수
  // 있어 타이밍을 신뢰할 수 없었다.
  useEffect(() => {
    if (refreshToken) {
      void saveRefreshToken(refreshToken);
    }
  }, [refreshToken]);

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]}>
      <View style={styles.row}>
        <View style={styles.column}>
          <ClockWidget />
          <TodoWidget />
        </View>
        <View style={styles.column}>
          <ScheduleWidget />
          <TelegramSendWidget />
        </View>
      </View>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  row: { flex: 1, flexDirection: 'row', padding: Spacing.two, gap: Spacing.two },
  column: { flex: 1, gap: Spacing.two },
});
