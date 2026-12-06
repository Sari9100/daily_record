import { useEffect } from 'react';
import { ActivityIndicator, View } from 'react-native';
import { useRouter } from 'expo-router';

/**
 * 북마크·StandBy 호환용 리다이렉트 스텁(18번 §2.2) — "더보기"는 아바타 메뉴로 옮겼다.
 * 스펙상 아바타 메뉴를 자동으로 열 필요는 없고 홈으로만 보내면 된다.
 */
export default function MoreRedirect() {
  const router = useRouter();
  useEffect(() => {
    router.replace('/');
  }, [router]);
  return (
    <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center' }}>
      <ActivityIndicator />
    </View>
  );
}
