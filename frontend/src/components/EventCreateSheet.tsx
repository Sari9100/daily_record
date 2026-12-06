import { createElement, useState } from 'react';
import { Platform, StyleSheet, Text, View } from 'react-native';
import { useRouter } from 'expo-router';

import { BottomSheetModal, Button, TextField } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useEventCreateStore } from '@/store/eventCreate';
import { useCreateCollection } from '@/api/collection';

/**
 * 날짜 입력(최소). B(UX-2)의 `components/ledger/DatePill.tsx`가 아직 없으므로
 * 그 전까지는 여기서 자체 최소 구현으로 대체한다(웹 `<input type="date">`, 네이티브 텍스트).
 * `Platform.OS === 'web'` 분기 1곳(18번 §3.3 패턴과 동일).
 */
function MiniDateField({
  label,
  value,
  onChange,
}: {
  label: string;
  value: string;
  onChange: (v: string) => void;
}) {
  const theme = useTheme();
  if (Platform.OS === 'web') {
    return (
      <View style={styles.dateField}>
        <Text style={[styles.dateLabel, { color: theme.textSecondary }]}>{label}</Text>
        {createElement('input', {
          type: 'date',
          value,
          onChange: (e: { target: { value: string } }) => onChange(e.target.value),
          style: {
            padding: 10,
            borderRadius: 8,
            border: `1px solid ${theme.border}`,
            fontSize: 14,
            color: theme.text,
            backgroundColor: theme.background,
            fontFamily: 'inherit',
          },
        })}
      </View>
    );
  }
  return <TextField label={label} value={value} onChangeText={onChange} placeholder="YYYY-MM-DD" />;
}

/** 이벤트 만들기 시트(E3 최소, 18번 §2.6). ＋ 시트의 "이벤트" 타일과 이벤트 탭 버튼이 연다. */
export function EventCreateSheet() {
  const theme = useTheme();
  const router = useRouter();
  const visible = useEventCreateStore((s) => s.visible);
  const close = useEventCreateStore((s) => s.close);
  const createMut = useCreateCollection();

  const [name, setName] = useState('');
  const [startDate, setStartDate] = useState('');
  const [endDate, setEndDate] = useState('');
  const [error, setError] = useState<string | null>(null);

  const reset = () => {
    setName('');
    setStartDate('');
    setEndDate('');
    setError(null);
  };

  const handleClose = () => {
    reset();
    close();
  };

  const save = async () => {
    const trimmed = name.trim();
    if (!trimmed) {
      setError('이벤트 이름을 입력해 주세요.');
      return;
    }
    try {
      const created = await createMut.mutateAsync({
        name: trimmed,
        startedAt: startDate ? `${startDate}T00:00:00Z` : null,
        endedAt: endDate ? `${endDate}T23:59:59Z` : null,
      });
      reset();
      close();
      router.push({ pathname: '/collection/[id]', params: { id: created.id } });
    } catch (e) {
      setError(e instanceof Error ? e.message : '이벤트를 저장하지 못했습니다.');
    }
  };

  // BottomSheetModal 을 항상 마운트해 두고 자기 visible prop으로 닫힘 애니메이션을 재생하게 한다.
  return (
    <BottomSheetModal visible={visible} onClose={handleClose} title="새 이벤트">
      <TextField label="이름" value={name} onChangeText={setName} placeholder="예) 제주도 여행" />
      <View style={styles.dateRow}>
        <View style={styles.dateCol}>
          <MiniDateField label="시작일 (선택)" value={startDate} onChange={setStartDate} />
        </View>
        <View style={styles.dateCol}>
          <MiniDateField label="종료일 (선택)" value={endDate} onChange={setEndDate} />
        </View>
      </View>
      {error && <Text style={{ color: theme.danger, fontSize: 14 }}>{error}</Text>}
      <View style={styles.actions}>
        <Button label="취소" variant="outline" onPress={handleClose} style={styles.flexBtn} />
        <Button label="만들기" onPress={save} loading={createMut.isPending} disabled={createMut.isPending} style={styles.flexBtn} />
      </View>
    </BottomSheetModal>
  );
}

const styles = StyleSheet.create({
  dateRow: { flexDirection: 'row', gap: Spacing.two },
  dateCol: { flex: 1 },
  dateField: { gap: 4 },
  dateLabel: { fontSize: 13, fontWeight: '600' },
  actions: { flexDirection: 'row', gap: 12, marginTop: 14 },
  flexBtn: { flex: 1 },
});
