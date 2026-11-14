import { useEffect, useRef, useState } from 'react';
import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { format, parseISO } from 'date-fns';

import { Button, TextField } from '@/components/ui';
import { useHermesMessages, useSendHermesChat, type HermesMessage } from '@/api/hermesChat';
import { useStandbyStore } from '@/store/standby';
import { StandbyColors } from './theme';

const MAX_LENGTH = 4000;

/**
 * Hermes 봇과의 대화창. 발신은 POST /me/telegram/send, 수신은 telegram-sender의
 * MTProto 세션을 통해 GET /me/telegram/messages 폴링으로 가져온다(Hermes 쪽 수정 없음 —
 * features/10_standby_redesign_feasibility_matrix.md §A).
 */
export function HermesChatWidget() {
  const lastSeenMessageId = useStandbyStore((s) => s.lastSeenMessageId);
  const waitingForReply = useStandbyStore((s) => s.waitingForReply);
  const draftText = useStandbyStore((s) => s.draftText);
  const setDraftText = useStandbyStore((s) => s.setDraftText);
  const markSent = useStandbyStore((s) => s.markSent);
  const markSeen = useStandbyStore((s) => s.markSeen);

  const { data } = useHermesMessages(lastSeenMessageId, waitingForReply);
  const sendMut = useSendHermesChat();
  const [text, setText] = useState('');
  const scrollRef = useRef<ScrollView>(null);

  // useHermesMessages의 쿼리키가 lastSeenMessageId(afterId)에 묶여 있어, 새 배치를
  // "본 것으로" 표시하고 나면 그 직후부터는 다음 afterId 기준 빈 배열이 돌아온다 — 즉
  // data를 그대로 렌더링하면 방금 도착한 메시지가 화면에 뜨자마자 다음 쿼리로 가려진다
  // (라이브 검증에서 실측 확인: 실제 전송→Hermes 응답까지 API는 정상 왕복했지만 화면엔
  // 전혀 안 보였음). 그래서 배치가 들어올 때마다 로컬 누적 리스트에 합쳐 보여준다 —
  // afterId 자체는 "중복 재조회 방지용 커서"로만 쓰고, 화면 표시는 별도로 누적한다.
  const [messages, setMessages] = useState<HermesMessage[]>([]);

  useEffect(() => {
    if (draftText !== null) {
      setText(draftText);
      setDraftText(null);
    }
  }, [draftText, setDraftText]);

  useEffect(() => {
    if (data && data.length > 0) {
      setMessages((prev) => {
        const seen = new Set(prev.map((m) => m.id));
        const merged = [...prev, ...data.filter((m) => !seen.has(m.id))];
        return merged;
      });
      markSeen(Math.max(...data.map((m) => m.id)));
      scrollRef.current?.scrollToEnd({ animated: true });
    }
  }, [data, markSeen]);

  const send = async () => {
    const trimmed = text.trim();
    if (!trimmed) return;
    try {
      const { messageId } = await sendMut.mutateAsync(trimmed);
      // markSent()가 lastSeenMessageId를 이 메시지의 id로 올려버리므로(= afterId 커서가
      // 이 id를 제외하고 전진), 이후 폴링은 이 메시지 자체를 다시 돌려주지 않는다(exclusive
      // afterId). 그래서 내가 보낸 말풍선은 낙관적으로 직접 추가해둔다 — Hermes의 응답은
      // id가 더 크므로 정상적으로 폴링에 걸려 위 useEffect가 누적해준다.
      setMessages((prev) => [...prev, { id: messageId, text: trimmed, fromMe: true, sentAt: new Date().toISOString() }]);
      markSent(messageId);
      setText('');
    } catch {
      // 실패 시 입력 내용을 그대로 둔다(제안서 4.5절 "전송 실패 시 입력 내용 유지").
    }
  };

  return (
    <View style={styles.wrap}>
      <Text style={styles.header}>Hermes</Text>
      <ScrollView ref={scrollRef} style={styles.scroll} contentContainerStyle={{ gap: 6 }}>
        {messages.map((m) => (
          <View key={m.id} style={[styles.bubble, m.fromMe ? styles.bubbleMe : styles.bubbleHermes]}>
            <Text style={styles.bubbleText}>{m.text}</Text>
            <Text style={styles.bubbleTime}>{format(parseISO(m.sentAt), 'HH:mm')}</Text>
          </View>
        ))}
      </ScrollView>
      <TextField
        label="메시지"
        value={text}
        onChangeText={(v) => setText(v.slice(0, MAX_LENGTH))}
        placeholder="예) 오늘 일정 알려줘"
        multiline
        blurOnSubmit
        onSubmitEditing={send}
      />
      <View style={styles.row}>
        <Text style={styles.counter}>
          {text.length}/{MAX_LENGTH}
        </Text>
        <Button label="전송" onPress={send} loading={sendMut.isPending} disabled={sendMut.isPending} />
      </View>
      {sendMut.isError && (
        <Text style={{ color: StandbyColors.danger, fontSize: 13 }}>
          {sendMut.error instanceof Error ? sendMut.error.message : '전송에 실패했습니다.'}
        </Text>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: { flex: 1, gap: 8 },
  header: { fontSize: 13, fontWeight: '600', color: StandbyColors.textSecondary },
  scroll: { flex: 1 },
  bubble: { maxWidth: '85%', borderRadius: 10, padding: 8, gap: 2 },
  bubbleMe: { alignSelf: 'flex-end', backgroundColor: StandbyColors.accent },
  bubbleHermes: { alignSelf: 'flex-start', backgroundColor: StandbyColors.card },
  bubbleText: { color: StandbyColors.text, fontSize: 14 },
  bubbleTime: { color: StandbyColors.textMuted, fontSize: 10, alignSelf: 'flex-end' },
  row: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
  counter: { fontSize: 11, color: StandbyColors.textMuted },
});
