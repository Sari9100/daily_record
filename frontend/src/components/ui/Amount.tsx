import { StyleSheet, Text } from 'react-native';

import { useTheme } from '@/hooks/use-theme';

const FONT_SIZE = { input: 40, summary: 28, row: 16 } as const;

/** 금액 타이포(2.7). 고정 폭 숫자 + 부호·색 병행(색만으로 구분하지 않음). */
export function Amount({
  amount,
  type,
  size = 'row',
}: {
  amount: number;
  type: 'EXPENSE' | 'INCOME' | 'TRANSFER';
  size?: 'input' | 'summary' | 'row';
}) {
  const theme = useTheme();
  const sign = type === 'EXPENSE' ? '-' : type === 'INCOME' ? '+' : '';
  const color = type === 'EXPENSE' ? theme.danger : type === 'INCOME' ? theme.success : theme.textSecondary;
  const text = `${sign}${Math.round(amount).toLocaleString('ko-KR')}원`;

  return (
    <Text
      style={[styles.text, { color, fontSize: FONT_SIZE[size] }]}
      accessibilityLabel={`금액 ${Math.round(amount).toLocaleString('ko-KR')}원`}>
      {text}
    </Text>
  );
}

const styles = StyleSheet.create({
  text: { fontWeight: '700', fontVariant: ['tabular-nums'] },
});
