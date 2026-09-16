import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';

import { Button, Card, TextField } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useSendTelegramMessage } from '@/api/telegram';

/**
 * Hermes 봇과의 본인 대화방으로 메시지 발신. 발신은 본인 개인 텔레그램 계정으로 이뤄지므로
 * (features/03_phase2_telegram_send_design.md), 이 위젯에 입력하는 텍스트는 사실상
 * "Hermes에게 직접 타이핑해 명령을 내리는 것"과 동일한 효과를 낸다.
 */
export function TelegramSendWidget() {
  const theme = useTheme();
  const sendMut = useSendTelegramMessage();
  const [text, setText] = useState('');
  const [feedback, setFeedback] = useState<string | null>(null);

  const send = async () => {
    const trimmed = text.trim();
    if (!trimmed) return;
    setFeedback(null);
    try {
      await sendMut.mutateAsync(trimmed);
      setText('');
      setFeedback('전송했어요.');
    } catch (e) {
      setFeedback(e instanceof Error ? e.message : '전송에 실패했습니다.');
    }
  };

  return (
    <Card style={styles.card}>
      <Text style={[styles.header, { color: theme.textSecondary }]}>Hermes에게 보내기</Text>
      <TextField
        label="메시지"
        value={text}
        onChangeText={setText}
        placeholder="예) 오늘 일정 알려줘"
        onSubmitEditing={send}
      />
      <View style={styles.row}>
        <Button label="전송" onPress={send} loading={sendMut.isPending} disabled={sendMut.isPending} />
      </View>
      {feedback && (
        <Text style={{ color: sendMut.isError ? theme.danger : theme.success, fontSize: 13 }}>
          {feedback}
        </Text>
      )}
    </Card>
  );
}

const styles = StyleSheet.create({
  card: { padding: Spacing.three, gap: Spacing.two },
  header: { fontSize: 13, fontWeight: '600' },
  row: { flexDirection: 'row', justifyContent: 'flex-end' },
});
