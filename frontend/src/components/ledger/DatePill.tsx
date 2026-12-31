import { createElement, useState } from 'react';
import { Platform, StyleSheet, Text, View } from 'react-native';
import { format, parseISO } from 'date-fns';
import { ko } from 'date-fns/locale';

import { ChipGroup, type ChipOption } from '@/components/ChipGroup';
import { Button, BottomSheetModal, TextField } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { localDateString, today, withDate, yesterday } from '@/lib/occurredAt';

type Selection = 'TODAY' | 'YESTERDAY' | 'CUSTOM';

/**
 * 날짜 칩 오늘/어제/📅 직접 선택(UX-2 §3.3). `value`는 현재 occurredAt(ISO), 바뀌면 새 occurredAt을 돌려준다.
 * 직접 선택은 날짜만 받고 시:분은 `lib/occurredAt.withDate`로 보존·조합한다(시간 입력 UI는 두지 않음).
 */
export function DatePill({ value, onChange }: { value: string; onChange: (iso: string) => void }) {
  const theme = useTheme();
  const [customOpen, setCustomOpen] = useState(false);
  const [draftDate, setDraftDate] = useState(() => localDateString(value));
  const [dateError, setDateError] = useState(false);

  const valueDate = localDateString(value);
  const selection: Selection =
    valueDate === localDateString(today()) ? 'TODAY' : valueDate === localDateString(yesterday()) ? 'YESTERDAY' : 'CUSTOM';

  const customLabel = selection === 'CUSTOM' ? format(parseISO(value), 'M월 d일 (E)', { locale: ko }) : '📅 직접 선택';

  const options: ChipOption<Selection>[] = [
    { value: 'TODAY', label: '오늘' },
    { value: 'YESTERDAY', label: '어제' },
    { value: 'CUSTOM', label: customLabel },
  ];

  const applyCustomDate = (dateStr: string): boolean => {
    const next = withDate(value, dateStr);
    if (!next) return false;
    onChange(next);
    return true;
  };

  const handleChipChange = (sel: Selection) => {
    if (sel === 'TODAY') onChange(today());
    else if (sel === 'YESTERDAY') onChange(yesterday());
    else {
      setDraftDate(valueDate);
      setDateError(false);
      setCustomOpen(true);
    }
  };

  return (
    <View>
      <View style={styles.chipRow}>
        <ChipGroup options={options} value={selection} onChange={handleChipChange} />
      </View>

      {Platform.OS === 'web' ? (
        customOpen && (
          <WebDateInput
            value={draftDate}
            onChange={(d) => {
              if (applyCustomDate(d)) setCustomOpen(false);
            }}
            onClose={() => setCustomOpen(false)}
          />
        )
      ) : (
        <BottomSheetModal visible={customOpen} onClose={() => setCustomOpen(false)} title="날짜 선택">
          <TextField
            label="날짜 (YYYY-MM-DD)"
            value={draftDate}
            onChangeText={(t) => {
              setDraftDate(t);
              setDateError(false);
            }}
            placeholder="2026-12-06"
          />
          {dateError && (
            <Text style={[styles.errorText, { color: theme.danger }]}>날짜 형식을 확인해 주세요(YYYY-MM-DD)</Text>
          )}
          <View style={styles.row}>
            <Button label="취소" variant="outline" onPress={() => setCustomOpen(false)} style={styles.half} />
            <Button
              label="확인"
              onPress={() => {
                if (applyCustomDate(draftDate)) setCustomOpen(false);
                else setDateError(true);
              }}
              style={styles.half}
            />
          </View>
        </BottomSheetModal>
      )}
    </View>
  );
}

/**
 * 웹 전용 날짜 선택 — 이 레포에서 원시 DOM `<input type="date">`를 쓰는 유일한 지점(13번 §11, 18번 §3.3).
 * `Platform.OS === 'web'`일 때만 호출되므로 네이티브에서는 렌더되지 않는다.
 */
function WebDateInput({
  value,
  onChange,
  onClose,
}: {
  value: string;
  onChange: (dateStr: string) => void;
  onClose: () => void;
}) {
  return createElement('input', {
    type: 'date',
    value,
    autoFocus: true,
    onChange: (e: { target: { value: string } }) => onChange(e.target.value),
    onBlur: onClose,
    style: { fontSize: 16, padding: 8, marginTop: 8 },
  });
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', gap: Spacing.two },
  half: { flex: 1 },
  errorText: { fontSize: 12, marginTop: 4 },
  // 가운데 정렬 한 줄(§3 row 3) — ChipGroup 내부 줄바꿈 Row가 부모 폭에 늘어지지 않도록 alignItems:center로 감싼다.
  chipRow: { alignItems: 'center' },
});
