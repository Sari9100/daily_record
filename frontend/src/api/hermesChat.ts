import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from './client';
import type { ApiResponse } from '@/domain/types';

export type HermesMessage = {
  id: number;
  text: string;
  fromMe: boolean;
  sentAt: string;
};

async function fetchMessages(afterId: number): Promise<HermesMessage[]> {
  const res = await api.get<ApiResponse<HermesMessage[]>>('/me/telegram/messages', {
    params: { afterId },
  });
  if (!res.data.data) throw new Error(res.data.error?.message ?? '메시지를 불러오지 못했습니다.');
  return res.data.data;
}

/**
 * afterId(exclusive) 이후 메시지를 폴링한다. waiting=true(응답 대기중)이면 2초,
 * 평상시엔 30초 간격 — 제안서 3.3절 "응답 확인" 규칙.
 */
export function useHermesMessages(afterId: number, waiting: boolean) {
  return useQuery({
    queryKey: ['hermesMessages', afterId],
    queryFn: () => fetchMessages(afterId),
    refetchInterval: waiting ? 2_000 : 30_000,
  });
}

async function sendMessage(text: string): Promise<{ messageId: number }> {
  const res = await api.post<ApiResponse<{ messageId: number }>>('/me/telegram/send', { text });
  if (!res.data.data) throw new Error(res.data.error?.message ?? '메시지 전송에 실패했습니다.');
  return res.data.data;
}

export function useSendHermesChat() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: sendMessage,
    onSuccess: () => qc.invalidateQueries({ queryKey: ['hermesMessages'] }),
  });
}
