import { API_BASE_URL } from '@/domain/config';
import { useAuthStore } from '@/store/auth';
import { refreshAccessToken } from '@/api/client';

/**
 * 채팅(architecture/23 §5) 전용 SSE 스트리밍 클라이언트. `fetch` + `ReadableStream` 으로
 * `event:`/`data:` 줄을 직접 파싱한다(axios는 스트리밍 응답을 지원하지 않음). **웹 전용** —
 * RN fetch 는 스트리밍을 지원하지 않는 것으로 추정(네이티브는 N-7에서 다룸).
 *
 * 401 이면 axios 인터셉터와 같은 규칙으로 `refreshAccessToken()` 을 1회 태우고 재시도한다.
 * `: ping` 같은 주석 줄(하트비트)은 조용히 무시한다.
 */
export type SseHandlers = {
  onEvent: (event: string, data: string) => void;
};

export class SseError extends Error {}

async function openStream(path: string, body: unknown, token: string | null, signal?: AbortSignal): Promise<Response> {
  return fetch(`${API_BASE_URL}${path}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify(body),
    signal,
  });
}

async function readErrorMessage(res: Response): Promise<string> {
  try {
    const data = (await res.json()) as { error?: { message?: string } };
    return data?.error?.message ?? '연결에 실패했습니다.';
  } catch {
    return '연결에 실패했습니다.';
  }
}

export async function postSse(path: string, body: unknown, handlers: SseHandlers, signal?: AbortSignal): Promise<void> {
  const token = useAuthStore.getState().accessToken;
  let res = await openStream(path, body, token, signal);

  if (res.status === 401) {
    const newToken = await refreshAccessToken();
    if (!newToken) {
      useAuthStore.getState().clear();
      throw new SseError('로그인이 필요합니다.');
    }
    res = await openStream(path, body, newToken, signal);
  }

  if (!res.ok || !res.body) {
    throw new SseError(await readErrorMessage(res));
  }

  const reader = res.body.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  let eventName = 'message';
  let dataLines: string[] = [];

  const flush = () => {
    if (dataLines.length > 0) {
      handlers.onEvent(eventName, dataLines.join('\n'));
    }
    eventName = 'message';
    dataLines = [];
  };

  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    const lines = buffer.split('\n');
    buffer = lines.pop() ?? '';
    for (const rawLine of lines) {
      const line = rawLine.endsWith('\r') ? rawLine.slice(0, -1) : rawLine;
      if (line === '') {
        flush();
      } else if (line.startsWith(':')) {
        // 하트비트/주석(`: ping`) — 무시
      } else if (line.startsWith('event:')) {
        eventName = line.slice('event:'.length).trim();
      } else if (line.startsWith('data:')) {
        dataLines.push(line.slice('data:'.length).trim());
      }
    }
  }
  flush();
}
