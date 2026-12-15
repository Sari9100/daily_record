import { useEffect, useRef, useState } from 'react';

import { useAssistantStatus, useAssistantMessages, sendAssistantMessage } from '@/api/assistant';

export type WidgetMessage = {
  id: number | string;
  text: string;
  fromMe: boolean;
  sentAt: string;
};

export type HermesChatWidgetState = {
  /** false면 비서가 아직 연결되지 않았다 — 위젯이 대화창 대신 안내 한 줄을 보인다. */
  available: boolean;
  messages: WidgetMessage[];
  send: (text: string) => Promise<void>;
  sending: boolean;
  error: string | null;
};

/**
 * StandBy Hermes 채팅 위젯의 데이터 소스(architecture/23 §5, C-4 §5).
 *
 * (C-4) 옛 텔레그램 발신/수신 폴링 경로(`useLegacyHermesChat`)는 없앴다 — 이제 앱 경로
 * (POST /me/assistant/chat, SSE)뿐이다. `available=false`(비서 미연결)면 위젯이 겉모양은 그대로
 * 유지한 채 대화창 대신 안내 한 줄만 보인다(`HermesChatWidget.tsx`).
 */
export function useHermesChatWidget(): HermesChatWidgetState {
  const { data: status } = useAssistantStatus();
  const available = status?.isAvailable ?? false;

  const direct = useDirectAssistantChat(available);

  if (!available) {
    return { available: false, messages: [], send: async () => {}, sending: false, error: null };
  }
  return { ...direct, available: true };
}

function useDirectAssistantChat(enabled: boolean): Omit<HermesChatWidgetState, 'available'> {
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

    let failed = false;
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
        failed = true;
        setError(message);
        setSending(false);
        // [C-4 M2] 빈 비서 말풍선은 지운다(아직 delta가 하나도 안 왔으면 내용이 빈 채로 남는다).
        setMessages((prev) => prev.filter((m) => !(m.id === streamingIdRef.current && m.text === '')));
      },
    });

    if (failed) {
      // [C-4 M2] HermesChatWidget의 onSend가 이 throw를 catch해 입력 글을 복원한다.
      throw new Error('전송에 실패했어요.');
    }
  };

  return { messages, send, sending, error };
}
