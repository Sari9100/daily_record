import { useEffect, useState } from 'react';
import { ActivityIndicator, FlatList, Pressable, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { format, parseISO } from 'date-fns';

import { Button, EmptyState } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useLedgerHistory, useRestoreTransaction } from '@/api/ledger';
import { confirmAsync } from '@/lib/confirm';
import { useToastStore } from '@/store/toast';
import type { LedgerHistoryItem } from '@/domain/ledger';

const PAGE_SIZE = 30;

function actionLabel(action: LedgerHistoryItem['action']): string {
  switch (action) {
    case 'CREATE':
      return '생성';
    case 'UPDATE':
      return '수정';
    case 'DELETE':
      return '삭제';
    case 'RESTORE':
      return '복원';
  }
}

/** [S6 H15] 변경 내역 화면 — 남이 한 변경 + 내 삭제(30일 안)를 보여주고, 삭제 행엔 [복원]. */
export default function LedgerHistoryScreen() {
  const theme = useTheme();
  const router = useRouter();
  const showToast = useToastStore((s) => s.showToast);
  const restoreMut = useRestoreTransaction();

  const [cursor, setCursor] = useState<number | undefined>(undefined);
  const [items, setItems] = useState<LedgerHistoryItem[]>([]);
  const q = useLedgerHistory(cursor);

  useEffect(() => {
    if (!q.data) return;
    setItems((prev) => (cursor === undefined ? q.data : [...prev, ...q.data]));
  }, [q.data, cursor]);

  const openItem = (item: LedgerHistoryItem) => {
    if (item.action === 'DELETE') return; // 삭제된 거래 — 상세로 가면 404(복원 가능하면 [복원]으로만 처리)
    router.push({ pathname: '/transaction/[id]', params: { id: item.transactionId } });
  };

  const restore = async (item: LedgerHistoryItem) => {
    const label = item.summary.memo ?? item.summary.categoryName ?? '거래';
    if (!(await confirmAsync(`'${label}' 거래를 복원할까요?`, '복원'))) return;
    try {
      await restoreMut.mutateAsync(item.transactionId);
      showToast({ message: '복원했어요' });
      setItems((prev) => prev.filter((i) => i.historyId !== item.historyId));
    } catch (e) {
      showToast({ message: e instanceof Error ? e.message : '복원에 실패했어요.' });
    }
  };

  if (q.isLoading && items.length === 0) {
    return (
      <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['bottom']}>
        <View style={styles.center}>
          <ActivityIndicator />
        </View>
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['bottom']}>
      <FlatList
        data={items}
        keyExtractor={(item) => String(item.historyId)}
        contentContainerStyle={items.length === 0 ? styles.emptyBox : styles.list}
        renderItem={({ item }) => (
          <Pressable
            onPress={() => openItem(item)}
            disabled={item.action === 'DELETE'}
            style={[styles.row, { borderColor: theme.grid }]}>
            <View style={styles.rowHead}>
              <Text style={[styles.icon]}>{item.action === 'DELETE' ? '🗑' : '✎'}</Text>
              <Text style={[styles.title, { color: theme.text }]} numberOfLines={1}>
                {format(parseISO(item.summary.occurredAt), 'M/d')} {item.summary.memo ?? item.summary.categoryName ?? '(미분류)'}{' '}
                {Math.round(item.summary.amount).toLocaleString('ko-KR')}원
              </Text>
            </View>
            <Text style={[styles.meta, { color: theme.textSecondary }]}>
              {item.changedBy?.name ?? '가족'}가 {actionLabel(item.action)} · {format(parseISO(item.changedAt), 'M/d HH:mm')}
            </Text>
            {item.canRestore && (
              <Button label="복원" size="sm" variant="outline" onPress={() => restore(item)} style={styles.restoreBtn} />
            )}
          </Pressable>
        )}
        ListEmptyComponent={<EmptyState text="변경 내역이 없어요" />}
        ListFooterComponent={
          q.data && q.data.length >= PAGE_SIZE ? (
            <Pressable onPress={() => setCursor(items[items.length - 1]?.historyId)} style={styles.more}>
              <Text style={{ color: theme.primaryInk }}>더 보기</Text>
            </Pressable>
          ) : null
        }
      />
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center' },
  emptyBox: { flexGrow: 1 },
  list: { paddingHorizontal: Spacing.three, paddingTop: Spacing.three, paddingBottom: Spacing.four },
  row: { borderBottomWidth: 1, paddingVertical: Spacing.two, gap: 4 },
  rowHead: { flexDirection: 'row', alignItems: 'center', gap: 6 },
  icon: { fontSize: 15 },
  title: { fontSize: 15, fontWeight: '600', flexShrink: 1 },
  meta: { fontSize: 12 },
  restoreBtn: { alignSelf: 'flex-start', marginTop: 4 },
  more: { padding: Spacing.three, alignItems: 'center' },
});
