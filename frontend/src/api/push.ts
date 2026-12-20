import { useMutation, useQuery } from '@tanstack/react-query';
import { api } from './client';
import type { ApiResponse } from '@/domain/types';

/** [N-4a P13] GET /push/config. enabled=false면 vapidPublicKey도 null. */
export type PushConfig = { enabled: boolean; vapidPublicKey: string | null };

export type PushSubscribeBody = {
  kind: 'WEB';
  endpoint: string;
  keys: { p256dh: string; auth: string };
  userAgent?: string;
};

export type PushTestResult = { sent: number; failed: number };

async function fetchPushConfig(): Promise<PushConfig> {
  const res = await api.get<ApiResponse<PushConfig>>('/push/config');
  return res.data.data ?? { enabled: false, vapidPublicKey: null };
}

export function usePushConfig() {
  return useQuery({ queryKey: ['pushConfig'], queryFn: fetchPushConfig });
}

/** [P14] upsert — kind는 지금 "WEB"만(네이티브 "EXPO"는 N-4b 전까지 서버가 400). */
export async function subscribePush(body: PushSubscribeBody): Promise<void> {
  await api.post('/me/push-subscriptions', body);
}

/** [P15] 멱등 — 구독이 없어도 성공. */
export async function unsubscribePush(endpoint: string): Promise<void> {
  await api.delete('/me/push-subscriptions', { data: { endpoint } });
}

export function useTestPush() {
  return useMutation({
    mutationFn: async (): Promise<PushTestResult> => {
      const res = await api.post<ApiResponse<PushTestResult>>('/me/push-subscriptions/test');
      if (!res.data.data) throw new Error(res.data.error?.message ?? '테스트 알림을 보내지 못했습니다.');
      return res.data.data;
    },
  });
}
