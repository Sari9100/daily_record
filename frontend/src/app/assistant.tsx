import { useEffect, useRef, useState } from 'react';
import { KeyboardAvoidingView, Platform, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Stack } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { format, parseISO } from 'date-fns';

import { Banner, EmptyState, TextField } from '@/components/ui';
import { Radius, Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { confirmAsync } from '@/lib/confirm';
import {
  useAssistantStatus,
  useAssistantMessages,
  useNewConversation,
  sendAssistantMessage,
} from '@/api/assistant';
import { useAssistantManifest } from '@/hooks/use-assistant-manifest';

const MAX_LENGTH = 4000;
const WIDE_MAX_WIDTH = 720;

type LocalMessage = {
  id: number | string;
  role: 'USER' | 'ASSISTANT';
  content: string;
  createdAt: string;
  streaming?: boolean;
  isError?: boolean;
};

/**
 * Hermes 비서 채팅 화면(architecture/23 §5). 탭 밖 Stack — 아바타 메뉴에서 진입.
 * 웹 전용(스트리밍 클라이언트가 fetch+ReadableStream, RN fetch는 스트리밍 미지원 추정 — N-7에서 다룸).
 */
export default function AssistantScreen() {
  const theme = useTheme();
  const breakpoint = useBreakpoint();
  const { data: status, isLoading: statusLoading } = useAssistantStatus();
  const { data: history } = useAssistantMessages();
  const newConversationMut = useNewConversation();

  const [messages, setMessages] = useState<LocalMessage[]>([]);
  const [seeded, setSeeded] = useState(false);
  const [text, setText] = useState('');
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [lastFailedText, setLastFailedText] = useState<string | null>(null);
  const scrollRef = useRef<ScrollView>(null);

  // U3: 비서 화면이 떠 있는 동안만 매니페스트·홈 화면 제목을 비서 전용으로 바꾼다(웹 전용, 훅 내부 가드).
  useAssistantManifest();

  useEffect(() => {
    if (history && !seeded) {
      setMessages(history.map((m) => ({
        id: m.id,
        role: m.role,
        content: m.content,
        createdAt: m.createdAt,
        isError: m.status === 'ERROR',
      })));
      setSeeded(true);
    }
  }, [history, seeded]);

  const scrollToEnd = () => requestAnimationFrame(() => scrollRef.current?.scrollToEnd({ animated: true }));

  const send = async (overrideText?: string) => {
    const trimmed = (overrideText ?? text).trim();
    if (!trimmed || sending) return;
    setError(null);
    setLastFailedText(null);
    setSending(true);
    setText('');

    const now = new Date().toISOString();
    const userMsgId = `local-${Date.now()}-u`;
    const assistantMsgId = `local-${Date.now()}-a`;
    setMessages((prev) => [
      ...prev,
      { id: userMsgId, role: 'USER', content: trimmed, createdAt: now },
      { id: assistantMsgId, role: 'ASSISTANT', content: '', createdAt: now, streaming: true },
    ]);
    scrollToEnd();

    await sendAssistantMessage(trimmed, {
      onDelta: (delta) => {
        setMessages((prev) =>
          prev.map((m) => (m.id === assistantMsgId ? { ...m, content: m.content + delta } : m)),
        );
        scrollToEnd();
      },
      onDone: (messageId) => {
        setMessages((prev) =>
          prev.map((m) => (m.id === assistantMsgId ? { ...m, id: messageId, streaming: false } : m)),
        );
        setSending(false);
      },
      onError: (message) => {
        setMessages((prev) =>
          prev.map((m) => (m.id === assistantMsgId ? { ...m, streaming: false, isError: true } : m)),
        );
        setError(message);
        setLastFailedText(trimmed);
        setSending(false);
      },
    });
  };

  const onNewConversation = async () => {
    const ok = await confirmAsync('지금까지의 대화를 마치고 새로 시작할까요?', '새 대화');
    if (!ok) return;
    await newConversationMut.mutateAsync();
    setMessages([]);
  };

  const headerOptions = {
    headerShown: true,
    title: 'Hermes 비서',
    headerRight: () =>
      status?.isAvailable ? (
        <Pressable onPress={onNewConversation} hitSlop={8} accessibilityLabel="새 대화">
          <Ionicons name="add-circle-outline" size={24} color={theme.text} />
        </Pressable>
      ) : null,
  };

  if (Platform.OS !== 'web') {
    return (
      <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]}>
        <Stack.Screen options={{ headerShown: true, title: 'Hermes 비서' }} />
        <EmptyState text="Hermes 비서는 아직 웹에서만 사용할 수 있어요." />
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['bottom']}>
      <Stack.Screen options={headerOptions} />
      {statusLoading ? null : !status?.isAvailable ? (
        <EmptyState text="아직 비서가 연결되지 않았어요." />
      ) : (
        <KeyboardAvoidingView style={styles.flex}>
          <View style={[styles.centerWrap, breakpoint !== 'mobile' && styles.centerWrapWide]}>
            <ScrollView
              ref={scrollRef}
              style={styles.scroll}
              contentContainerStyle={styles.scrollContent}
              onContentSizeChange={scrollToEnd}>
              {messages.map((m) => (
                <MessageBubble key={m.id} message={m} />
              ))}
            </ScrollView>

            {error && (
              <Banner variant="crit" onClose={() => setError(null)}>
                <View style={styles.errorRow}>
                  <Text style={{ color: theme.dangerInk, fontSize: 14, flex: 1 }}>{error}</Text>
                  {lastFailedText && (
                    <Pressable onPress={() => send(lastFailedText)} hitSlop={8}>
                      <Text style={{ color: theme.primaryInk, fontSize: 14, fontWeight: '600' }}>다시 보내기</Text>
                    </Pressable>
                  )}
                </View>
              </Banner>
            )}

            <View style={styles.inputRow}>
              <View style={styles.inputField}>
                <TextField
                  label="메시지"
                  value={text}
                  onChangeText={(v) => setText(v.slice(0, MAX_LENGTH))}
                  placeholder="예) 이번 달 식비 얼마야?"
                  multiline
                  numberOfLines={4}
                  editable={!sending}
                  style={styles.textInput}
                  onSubmitEditing={() => send()}
                />
              </View>
              <Pressable
                onPress={() => send()}
                disabled={sending || !text.trim()}
                style={[
                  styles.sendBtn,
                  { backgroundColor: theme.primary, opacity: sending || !text.trim() ? 0.5 : 1 },
                ]}
                accessibilityLabel="보내기">
                <Ionicons name="send" size={18} color="#fff" />
              </Pressable>
            </View>
          </View>
        </KeyboardAvoidingView>
      )}
    </SafeAreaView>
  );
}

function MessageBubble({ message }: { message: LocalMessage }) {
  const theme = useTheme();
  const isMe = message.role === 'USER';
  return (
    <View style={[styles.bubbleRow, isMe ? styles.bubbleRowMe : styles.bubbleRowOther]}>
      <View
        style={[
          styles.bubble,
          isMe
            ? { backgroundColor: theme.primarySurface }
            : { backgroundColor: theme.surface, borderColor: theme.ring, borderWidth: 1 },
        ]}>
        {message.content.length > 0 && (
          <Text style={{ color: isMe ? theme.primaryInk : theme.text, fontSize: 15 }}>{message.content}</Text>
        )}
        {message.streaming && (
          <Text style={{ color: theme.textSecondary, fontSize: 13, marginTop: message.content ? 4 : 0 }}>
            작성 중…
          </Text>
        )}
        <Text style={[styles.time, { color: theme.textSecondary }]}>
          {format(parseISO(message.createdAt), 'HH:mm')}
        </Text>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  flex: { flex: 1 },
  centerWrap: { flex: 1, width: '100%' },
  centerWrapWide: { alignSelf: 'center', maxWidth: WIDE_MAX_WIDTH, width: '100%' },
  scroll: { flex: 1 },
  scrollContent: { padding: Spacing.three, gap: Spacing.two },
  bubbleRow: { flexDirection: 'row' },
  bubbleRowMe: { justifyContent: 'flex-end' },
  bubbleRowOther: { justifyContent: 'flex-start' },
  bubble: { maxWidth: '85%', padding: 12, borderRadius: Radius.lg, gap: 2 },
  time: { fontSize: 11, alignSelf: 'flex-end', marginTop: 2 },
  inputRow: {
    flexDirection: 'row',
    alignItems: 'flex-end',
    gap: Spacing.two,
    padding: Spacing.three,
  },
  inputField: { flex: 1 },
  textInput: { minHeight: 44, maxHeight: 96 },
  sendBtn: {
    width: 44,
    height: 44,
    borderRadius: 22,
    alignItems: 'center',
    justifyContent: 'center',
  },
  errorRow: { flexDirection: 'row', alignItems: 'center', gap: Spacing.two },
});
