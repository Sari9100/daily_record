import { Pressable, StyleSheet, Text } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Stack } from 'expo-router';

import { NotificationList } from '@/components/notification/NotificationList';
import { useTheme } from '@/hooks/use-theme';
import { useReadAll } from '@/api/notification';

/** [N18] 모바일 알림 화면 — 스택 머리 "알림"(app/_layout.tsx) + 오른쪽 [모두 읽음]. */
export default function NotificationsScreen() {
  const theme = useTheme();
  const readAllMut = useReadAll();

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['bottom']}>
      <Stack.Screen
        options={{
          headerRight: () => (
            <Pressable onPress={() => readAllMut.mutate()} hitSlop={8} style={styles.readAllBtn}>
              <Text style={[styles.readAll, { color: theme.primaryInk }]}>모두 읽음</Text>
            </Pressable>
          ),
        }}
      />
      <NotificationList showLinks />
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  readAllBtn: { paddingHorizontal: 12 },
  readAll: { fontSize: 14, fontWeight: '600' },
});
