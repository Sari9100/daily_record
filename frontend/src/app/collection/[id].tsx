import { useRef } from 'react';
import { Pressable } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Stack, useLocalSearchParams, useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';

import { EventDetailBody, type EventDetailBodyHandle } from '@/components/event/EventDetailBody';
import { useTheme } from '@/hooks/use-theme';

/**
 * 이벤트 상세(모바일·태블릿 전체 화면, §2.3). X21: 앱 바 제목은 "이벤트"로 덮어쓰고(기존 "이벤트 요약"),
 * ⋯ 메뉴는 `EventDetailBody`가 소유 — 여기서는 트리거 버튼만 그려서 `ref.openMenu()`로 연다.
 * `app/_layout.tsx`는 건드리지 않는다.
 */
export default function CollectionDetailScreen() {
  const theme = useTheme();
  const router = useRouter();
  const { id, tab } = useLocalSearchParams<{ id: string; tab?: string }>();
  const numId = Number(id);
  const bodyRef = useRef<EventDetailBodyHandle>(null);

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: theme.background }} edges={['bottom']}>
      <Stack.Screen
        options={{
          title: '이벤트',
          headerRight: () => (
            <Pressable accessibilityLabel="이벤트 메뉴" hitSlop={8} onPress={() => bodyRef.current?.openMenu()}>
              <Ionicons name="ellipsis-horizontal" size={22} color={theme.text} />
            </Pressable>
          ),
        }}
      />
      <EventDetailBody ref={bodyRef} id={numId} onClose={() => router.back()} initialTab={tab === 'comments' ? 'COMMENTS' : undefined} />
    </SafeAreaView>
  );
}
