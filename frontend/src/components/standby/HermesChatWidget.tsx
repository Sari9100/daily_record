import { useEffect, useMemo, useRef, useState } from 'react';
import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { format, parseISO } from 'date-fns';

import { Button, TextField } from '@/components/ui';
import { useHermesMessages, useSendHermesChat } from '@/api/hermesChat';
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

  useEffect(() => {
    if (draftText !== null) {
      setText(draftText);
      setDraftText(null);
    }
  }, [draftText, setDraftText]);

  useEffect(() => {
    if (data && data.length > 0) {
      markSeen(Math.max(...data.map((m) => m.id)));
      scrollRef.current?.scrollToEnd({ animated: true });
    }
  }, [data, markSeen]);

  const messages = useMemo(() => data ?? [], [data]);

  const send = async () => {
    const trimmed = text.trim();
    if (!trimmed) return;
    try {
      const { messageId } = await sendMut.mutateAsync(trimmed);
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
