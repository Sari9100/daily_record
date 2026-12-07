import { useEffect, useRef, useState } from 'react';

import { useStandbyStore } from '@/store/standby';
import { useHermesMessages, useSendHermesChat } from '@/api/hermesChat';
import { useAssistantStatus, useAssistantMessages, sendAssistantMessage } from '@/api/assistant';

export type WidgetMessage = {
  id: number | string;
  text: string;
  fromMe: boolean;
  sentAt: string;
};

export type HermesChatWidgetState = {
  messages: WidgetMessage[];
  send: (text: string) => Promise<void>;
  sending: boolean;
  error: string | null;
};

/**
 * StandBy Hermes 채팅 위젯의 데이터 소스 선택(architecture/23 §5).
 *
 * `available`이면 새 경로(POST /me/assistant/chat, SSE — 폴링 없이 즉시 갱신), 아니면 기존
 * 텔레그램 경로(폴링)를 그대로 쓴다(C-4 전 호환). 두 훅 모두 항상 호출한다(React Hook 규칙상
 * 조건부 호출 불가) — 비활성 쪽은 폴링 간격을 늘려 비용을 낮춘다. 위젯 겉모양(JSX/스타일)은
 * `HermesChatWidget.tsx`에서 그대로 유지하고, 이 훅만 분기를 책임진다.
 */
export function useHermesChatWidget(): HermesChatWidgetState {
  const { data: status } = useAssistantStatus();
  const available = status?.isAvailable ?? false;

  const legacy = useLegacyHermesChat(!available);
  const direct = useDirectAssistantChat(available);

  return available ? direct : legacy;
}

function useLegacyHermesChat(pollingEnabled: boolean): HermesChatWidgetState {
  const lastSeenMessageId = useStandbyStore((s) => s.lastSeenMessageId);
  const waitingForReply = useStandbyStore((s) => s.waitingForReply);
  const markSent = useStandbyStore((s) => s.markSent);
  const markSeen = useStandbyStore((s) => s.markSeen);
  const { data } = useHermesMessages(lastSeenMessageId, pollingEnabled && waitingForReply);
  const sendMut = useSendHermesChat();
  const [messages, setMessages] = useState<WidgetMessage[]>([]);

  useEffect(() => {
    if (pollingEnabled && data && data.length > 0) {
      setMessages((prev) => {
        const seen = new Set(prev.map((m) => m.id));
        return [...prev, ...data.filter((m) => !seen.has(m.id))];
      });
      markSeen(Math.max(...data.map((m) => m.id)));
    }
  }, [pollingEnabled, data, markSeen]);

  const send = async (text: string) => {
    const { messageId } = await sendMut.mutateAsync(text);
    setMessages((prev) => [...prev, { id: messageId, text, fromMe: true, sentAt: new Date().toISOString() }]);
    markSent(messageId);
  };

  return {
    messages,
    send,
    sending: sendMut.isPending,
    error: sendMut.isError
      ? sendMut.error instanceof Error ? sendMut.error.message : '전송에 실패했습니다.'
      : null,
  };
}

function useDirectAssistantChat(enabled: boolean): HermesChatWidgetState {
  const { data: history } = useAssistantMessages();
  const [messages, setMessages] = useState<WidgetMessage[]>([]);
  const [seeded, setSeeded] = useState(false);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const streamingIdRef = useRef<string | null>(null);

  useEffect(() => {
    if (enabled && history && !seeded) {
      setMessages(history.map((m) => ({
        id: m.id,
        text: m.content,
        fromMe: m.role === 'USER',
        sentAt: m.createdAt,
      })));
      setSeeded(true);
    }
  }, [enabled, history, seeded]);

  const send = async (text: string) => {
    setError(null);
    setSending(true);
    const now = new Date().toISOString();
    const userId = `local-${Date.now()}-u`;
    const assistantId = `local-${Date.now()}-a`;
    streamingIdRef.current = assistantId;
    setMessages((prev) => [
      ...prev,
      { id: userId, text, fromMe: true, sentAt: now },
      { id: assistantId, text: '', fromMe: false, sentAt: now },
    ]);

    await sendAssistantMessage(text, {
      onDelta: (delta) => {
        setMessages((prev) =>
          prev.map((m) => (m.id === streamingIdRef.current ? { ...m, text: m.text + delta } : m)),
        );
      },
      onDone: (messageId) => {
        setMessages((prev) =>
          prev.map((m) => (m.id === streamingIdRef.current ? { ...m, id: messageId } : m)),
        );
        setSending(false);
      },
      onError: (message) => {
        setError(message);
        setSending(false);
      },
    });
  };

  return { messages, send, sending, error };
}
