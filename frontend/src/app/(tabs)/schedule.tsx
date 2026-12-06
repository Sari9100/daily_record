import { useEffect } from 'react';
import { ActivityIndicator, View } from 'react-native';
import { useRouter } from 'expo-router';

/** 북마크·StandBy 호환용 리다이렉트 스텁(18번 §2.2) — 일정은 캘린더 탭으로 흡수됐다. */
export default function ScheduleRedirect() {
  const router = useRouter();
  useEffect(() => {
    router.replace('/calendar?view=schedule' as never);
  }, [router]);
  return (
    <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center' }}>
      <ActivityIndicator />
    </View>
  );
}
