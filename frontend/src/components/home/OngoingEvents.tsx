import { useRouter } from 'expo-router';

import { EventCard } from '@/components/event/EventCard';
import { useCollections } from '@/api/collection';
import { useAuthStore } from '@/store/auth';
import { CardError } from './CardError';
import { SkeletonBlock } from './SkeletonBlock';

const MAX_EVENTS = 2;

/** 진행 중 이벤트(Y8) — 최대 2개, UX-5 `EventCard` 재사용. 없으면 카드 없음. */
export function OngoingEvents() {
  const router = useRouter();
  const me = useAuthStore((s) => s.me);
  const listQ = useCollections();

  if (listQ.isError) {
    return <CardError message="진행 중 이벤트를 불러오지 못했습니다." onRetry={() => listQ.refetch()} />;
  }
  if (listQ.isLoading) {
    return <SkeletonBlock height={160} style={{ borderRadius: 18 }} />;
  }

  const ongoing = (listQ.data ?? []).filter((c) => c.status === 'ONGOING').slice(0, MAX_EVENTS);
  if (ongoing.length === 0) return null;

  return (
    <>
      {ongoing.map((c) => (
        <EventCard
          key={c.id}
          collection={c}
          hideExpense={me?.role === 'CHILD'}
          onPress={() => router.push({ pathname: '/collection/[id]', params: { id: c.id } })}
        />
      ))}
    </>
  );
}
