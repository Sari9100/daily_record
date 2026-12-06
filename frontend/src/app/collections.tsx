import { useEffect } from 'react';
import { ActivityIndicator, View } from 'react-native';
import { useRouter } from 'expo-router';

/** 북마크 호환용 리다이렉트 스텁(18번 §2.2) — 묶음 목록은 이벤트 탭으로 옮겼다. */
export default function CollectionsRedirect() {
  const router = useRouter();
  useEffect(() => {
    router.replace('/events' as never);
  }, [router]);
  return (
    <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center' }}>
      <ActivityIndicator />
    </View>
  );
}
