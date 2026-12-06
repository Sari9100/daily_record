import { useRef, useState } from 'react';
import { Pressable, StyleSheet, Text, TextInput, View } from 'react-native';

import { Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { addAmount, appendDigit, backspace, formatWon } from '@/lib/amount';
import type { TransactionType } from '@/domain/ledger';

const PAD_KEYS = ['1', '2', '3', '4', '5', '6', '7', '8', '9', '00', '0', '⌫'];
const QUICK_ADD = [1000, 5000, 10000];

/**
 * 큰 금액 입력(UX-2 §3.2). mobile은 앱 전용 숫자 패드(시스템 키보드 미사용), 그 외는 물리 키보드로
 * 입력 가능한 실제 TextInput을 큰 금액처럼 스타일링해 쓴다(13번 §11).
 * `value`는 `lib/amount.ts` 규칙의 원 단위 정수 문자열('' 또는 '0'=미입력).
 */
export function AmountInput({
  value,
  onChange,
  type,
  initialPadOpen = true,
}: {
  value: string;
  onChange: (next: string) => void;
  type: TransactionType;
  /** 편집 모드는 접힌 상태로 시작(금액을 누르면 열림, mobile에서만 의미 있음). */
  initialPadOpen?: boolean;
}) {
  const theme = useTheme();
  const breakpoint = useBreakpoint();
  const isMobile = breakpoint === 'mobile';
  const [padOpen, setPadOpen] = useState(initialPadOpen);
  const inputRef = useRef<TextInput>(null);

  const numeric = value ? Number(value) : 0;
  const formatted = formatWon(numeric);
  const isEmpty = !value || value === '0';
  const sign = type === 'EXPENSE' ? '-' : type === 'INCOME' ? '+' : '';
  const amountColor = type === 'EXPENSE' ? theme.danger : type === 'INCOME' ? theme.success : theme.text;
  const a11yLabel = `금액 ${formatted}원`;

  const applyPastedOrTyped = (text: string) => {
    const digits = text.replace(/[^0-9]/g, '').slice(0, 12);
    const next = digits.replace(/^0+(?=\d)/, '');
    onChange(next);
  };

  const handlePadPress = (key: string) => {
    onChange(key === '⌫' ? backspace(value) : appendDigit(value, key));
  };

  return (
    <View style={styles.wrap}>
      <Pressable
        onPress={() => {
          if (isMobile) setPadOpen((p) => !p);
          else inputRef.current?.focus();
        }}
        accessibilityRole="text"
        accessibilityLabel={a11yLabel}
        style={styles.displayRow}>
        {sign ? <Text style={[styles.sign, { color: amountColor }]}>{sign}</Text> : null}
        <Text style={[styles.won, { color: theme.textMuted }]}>₩</Text>
        {isMobile ? (
          <Text style={[styles.display, { color: theme.text }]}>{isEmpty ? '0' : formatted}</Text>
        ) : (
          <TextInput
            ref={inputRef}
            value={isEmpty ? '' : formatted}
            onChangeText={applyPastedOrTyped}
            keyboardType="numeric"
            inputMode="numeric"
            placeholder="0"
            placeholderTextColor={theme.textMuted}
            style={[styles.display, styles.webInput, { color: theme.text }]}
            accessibilityLabel={a11yLabel}
          />
        )}
      </Pressable>

      {isEmpty && <Text style={[styles.hint, { color: theme.danger }]}>금액을 입력해 주세요</Text>}

      <View style={styles.quickRow}>
        {QUICK_ADD.map((delta) => (
          <Pressable
            key={delta}
            onPress={() => onChange(addAmount(value, delta))}
            hitSlop={8}
            style={[styles.quickChip, { borderColor: theme.border }]}
            accessibilityLabel={`${delta.toLocaleString('ko-KR')}원 더하기`}>
            <Text style={{ color: theme.textSecondary, fontSize: 13 }}>+{delta.toLocaleString('ko-KR')}</Text>
          </Pressable>
        ))}
      </View>

      {isMobile && padOpen && (
        <View style={styles.pad}>
          {PAD_KEYS.map((key) => (
            <Pressable
              key={key}
              onPress={() => handlePadPress(key)}
              style={styles.padKey}
              hitSlop={4}
              accessibilityLabel={key === '⌫' ? '지우기' : `숫자 ${key}`}>
              <Text style={[styles.padKeyText, { color: theme.text }]}>{key}</Text>
            </Pressable>
          ))}
        </View>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: { alignItems: 'center', gap: Spacing.two },
  displayRow: { flexDirection: 'row', alignItems: 'baseline', justifyContent: 'center', minHeight: 48 },
  sign: { fontSize: 40, fontWeight: '700', fontVariant: ['tabular-nums'] },
  won: { fontSize: 24, fontWeight: '600', marginRight: 2 },
  display: { fontSize: 40, fontWeight: '700', fontVariant: ['tabular-nums'] },
  webInput: { minWidth: 160, textAlign: 'center', padding: 0, borderWidth: 0 },
  hint: { fontSize: 13 },
  quickRow: { flexDirection: 'row', gap: Spacing.two },
  quickChip: { paddingHorizontal: 12, paddingVertical: 8, borderRadius: 16, borderWidth: 1, minHeight: 44, justifyContent: 'center' },
  pad: { flexDirection: 'row', flexWrap: 'wrap', width: '100%', marginTop: Spacing.two },
  padKey: { width: '33.33%', alignItems: 'center', justifyContent: 'center', paddingVertical: 14, minHeight: 44 },
  padKeyText: { fontSize: 22, fontWeight: '600' },
});
