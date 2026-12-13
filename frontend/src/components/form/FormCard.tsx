import { type ReactNode } from 'react';
import { StyleSheet, View } from 'react-native';

import { Card } from '@/components/ui';
import { useTheme } from '@/hooks/use-theme';

/** 시간 카드 등 공용 카드(목업 `.card`, §2.2) — 기존 `Card`를 그대로 쓴다. */
export function FormCard({ children }: { children: ReactNode }) {
  return <Card>{children}</Card>;
}

/** 카드 안 한 줄(목업 `.flex.between`) — 좌우로 벌린다. */
export function FormCardRow({ children }: { children: ReactNode }) {
  return <View style={styles.row}>{children}</View>;
}

/** 카드 안 구분선(목업 `.sep`). */
export function FormCardSep() {
  const theme = useTheme();
  return <View style={[styles.sep, { backgroundColor: theme.grid }]} />;
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  sep: { height: 1, marginVertical: 10 },
});
