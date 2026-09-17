import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';

import { Button, TextField } from '@/components/ui';
import { useSendTelegramMessage } from '@/api/telegram';
import { StandbyColors } from './theme';

/**
 * Hermes 봇과의 본인 대화방으로 메시지 발신. 발신은 본인 개인 텔레그램 계정으로 이뤄지므로
 * (features/03_phase2_telegram_send_design.md), 이 위젯에 입력하는 텍스트는 사실상
 * "Hermes에게 직접 타이핑해 명령을 내리는 것"과 동일한 효과를 낸다.
 */
export function TelegramSendWidget() {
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
    <View style={styles.wrap}>
      <Text style={styles.header}>Hermes에게 보내기</Text>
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
        <Text style={{ color: sendMut.isError ? StandbyColors.danger : StandbyColors.success, fontSize: 13 }}>
          {feedback}
        </Text>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: { flex: 1, gap: 8 },
  header: { fontSize: 13, fontWeight: '600', color: StandbyColors.textSecondary },
  row: { flexDirection: 'row', justifyContent: 'flex-end' },
});
