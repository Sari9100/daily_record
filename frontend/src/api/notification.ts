import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from './client';
import type { ApiResponse } from '@/domain/types';
import type { AppNotification } from '@/domain/notification';

const NOTIFICATIONS_KEY = ['notifications'];
const UNREAD_COUNT_KEY = ['unreadCount'];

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

/** [N16] 목록은 열 때 가져오고, [더 보기]는 cursor(마지막 id)로 다음 페이지를 가져온다. */
export function useNotifications(cursor?: number) {
  return useQuery({
    queryKey: [...NOTIFICATIONS_KEY, cursor ?? null],
    queryFn: async () => {
      const res = await api.get<ApiResponse<AppNotification[]>>('/notifications', { params: { cursor } });
      return res.data.data ?? [];
    },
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
