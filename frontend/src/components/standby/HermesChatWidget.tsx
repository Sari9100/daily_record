import { useEffect, useRef, useState } from 'react';
import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { format, parseISO } from 'date-fns';

import { Button, TextField } from '@/components/ui';
import { useStandbyStore } from '@/store/standby';
import { StandbyColors } from './theme';
import { useHermesChatWidget } from './useHermesChatWidget';

const MAX_LENGTH = 4000;

/**
 * Hermes 봇과의 대화창(architecture/23 §5, C-4 §5). 데이터 소스는 {@link useHermesChatWidget} 가
 * 고른다 — 비서가 아직 연결되지 않았으면(available=false) 대화창 대신 안내 한 줄만 보인다(옛 텔레그램
 * 발신/수신 폴링 경로는 C-4로 없앴다). 연결돼 있으면 앱 채팅 경로(SSE, 폴링 없음). 겉모양은 그대로다.
 */
export function HermesChatWidget() {
  const draftText = useStandbyStore((s) => s.draftText);
  const setDraftText = useStandbyStore((s) => s.setDraftText);

  const { available, messages, send, sending, error } = useHermesChatWidget();
  const [text, setText] = useState('');
  const scrollRef = useRef<ScrollView>(null);

  useEffect(() => {
    if (draftText !== null) {
      setText(draftText);
      setDraftText(null);
    }
  }, [draftText, setDraftText]);

  useEffect(() => {
    scrollRef.current?.scrollToEnd({ animated: true });
  }, [messages]);

  const onSend = async () => {
    const trimmed = text.trim();
    if (!trimmed) return;
    setText('');
    try {
      await send(trimmed);
    } catch {
      // 실패 시 입력 내용을 그대로 둔다(제안서 4.5절 "전송 실패 시 입력 내용 유지", C-4 M2).
      setText(trimmed);
    }
  };

  if (!available) {
    return (
      <View style={styles.wrap}>
        <Text style={styles.header}>Hermes</Text>
        <Text style={[styles.bubbleText, { color: StandbyColors.textSecondary }]}>
          아직 비서가 연결되지 않았어요
        </Text>
      </View>
    );
  }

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
        onSubmitEditing={onSend}
      />
      <View style={styles.row}>
        <Text style={styles.counter}>
          {text.length}/{MAX_LENGTH}
        </Text>
        <Button label="전송" onPress={onSend} loading={sending} disabled={sending} />
      </View>
      {error && (
        <Text style={{ color: StandbyColors.danger, fontSize: 13 }}>{error}</Text>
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
