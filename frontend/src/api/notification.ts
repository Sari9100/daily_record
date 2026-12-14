import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from './client';
import type { ApiResponse } from '@/domain/types';
import type { AppNotification } from '@/domain/notification';

const NOTIFICATIONS_KEY = ['notifications'];
const UNREAD_COUNT_KEY = ['unreadCount'];
const PAGE_SIZE = 20;

function invalidate(qc: ReturnType<typeof useQueryClient>) {
  qc.invalidateQueries({ queryKey: NOTIFICATIONS_KEY });
  qc.invalidateQueries({ queryKey: UNREAD_COUNT_KEY });
}

/** [N16] 로그인 상태에서 30초 간격 폴링, 백그라운드 폴링은 끄고, 창 포커스 때도 다시 가져온다. */
export function useUnreadCount() {
  return useQuery({
    queryKey: UNREAD_COUNT_KEY,
    queryFn: async () => {
      const res = await api.get<ApiResponse<number>>('/notifications/unread-count');
      return res.data.data ?? 0;
    },
    refetchInterval: 30_000,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
  });
}

/**
 * [N16, UX-7 U14] 목록 — `useInfiniteQuery`로 cursor(마지막 id)를 이어 받는다. 읽음·복원 뒤 무효화해도
 * 이미 받은 페이지가 그대로 남아 있어(problems/32 N4와 같은 중복 문제가 없다) [더 보기]를 다시 누를 필요가
 * 없다.
 */
export function useNotifications() {
  return useInfiniteQuery({
    queryKey: NOTIFICATIONS_KEY,
    queryFn: async ({ pageParam }: { pageParam: number | undefined }) => {
      const res = await api.get<ApiResponse<AppNotification[]>>('/notifications', { params: { cursor: pageParam } });
      return res.data.data ?? [];
    },
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (lastPage) => (lastPage.length >= PAGE_SIZE ? lastPage[lastPage.length - 1]?.id : undefined),
  });
}

export function useMarkRead() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (id: number) => {
      const res = await api.patch<ApiResponse<AppNotification>>(`/notifications/${id}/read`);
      return res.data.data;
    },
    onSuccess: () => invalidate(qc),
  });
}

export function useReadAll() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async () => {
      await api.post('/notifications/read-all');
    },
    onSuccess: () => invalidate(qc),
  });
}
