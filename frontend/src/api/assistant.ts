import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { api } from './client';
import { postSse } from '@/lib/sse';
import type { ApiResponse } from '@/domain/types';

export type AssistantStatus = { isAvailable: boolean };

export type AssistantMessage = {
  id: number;
  role: 'USER' | 'ASSISTANT';
  content: string;
  status: 'DONE' | 'ERROR' | 'INTERRUPTED';
  createdAt: string;
};

async function fetchStatus(): Promise<AssistantStatus> {
  const res = await api.get<ApiResponse<AssistantStatus>>('/me/assistant/status');
  if (!res.data.data) throw new Error(res.data.error?.message ?? '상태를 불러오지 못했습니다.');
  return res.data.data;
}

/** 아바타 메뉴("Hermes 비서" 항목 노출 여부)와 채팅 화면 둘 다 이 훅을 쓴다. */
export function useAssistantStatus() {
  return useQuery({ queryKey: ['assistantStatus'], queryFn: fetchStatus, staleTime: 60_000 });
}

async function fetchMessages(): Promise<AssistantMessage[]> {
  const res = await api.get<ApiResponse<AssistantMessage[]>>('/me/assistant/messages', { params: { limit: 50 } });
  if (!res.data.data) throw new Error(res.data.error?.message ?? '대화를 불러오지 못했습니다.');
  return res.data.data;
}

export function useAssistantMessages() {
  return useQuery({ queryKey: ['assistantMessages'], queryFn: fetchMessages });
}

export function useNewConversation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async () => {
      await api.post('/me/assistant/conversations/new');
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['assistantMessages'] }),
  });
}

export type SendAssistantMessageHandlers = {
  onDelta: (text: string) => void;
  onDone: (messageId: number) => void;
  onError: (message: string) => void;
};

/**
 * POST /me/assistant/chat (SSE). delta/done/error 이벤트를 각각의 핸들러로 중계한다.
 *
 * done/error 를 이미 받은 뒤의 스트림 읽기 예외는 무시한다 — 백엔드 `emitter.complete()`가 일으키는
 * ASYNC 재디스패치 때문에 응답이 커밋된 뒤 연결이 비정상 종료될 수 있고(problems/20 §8 B2), 그
 * 결과로 `postSse`의 reader 가 뒤늦게 예외를 던져도 이미 끝난 턴을 중복으로 오류 처리하면 안 된다.
 */
export async function sendAssistantMessage(text: string, handlers: SendAssistantMessageHandlers): Promise<void> {
  let settled = false;
  try {
    await postSse('/me/assistant/chat', { text }, {
      onEvent: (event, data) => {
        if (event === 'delta') {
          handlers.onDelta(parseField(data, 'text') ?? '');
        } else if (event === 'done') {
          settled = true;
          const id = Number(parseField(data, 'messageId') ?? 0);
          handlers.onDone(Number.isFinite(id) ? id : 0);
        } else if (event === 'error') {
          settled = true;
          handlers.onError(parseField(data, 'message') ?? '오류가 발생했어요.');
        }
      },
    });
  } catch (e) {
    if (settled) return;
    handlers.onError(e instanceof Error ? e.message : '전송에 실패했습니다.');
  }
}

function parseField(json: string, field: string): string | undefined {
  try {
    const parsed = JSON.parse(json) as Record<string, unknown>;
    const value = parsed[field];
    return value === undefined || value === null ? undefined : String(value);
  } catch {
    return undefined;
  }
}
