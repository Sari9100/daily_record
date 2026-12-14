import { useEffect, useState } from 'react';
import { ActivityIndicator, FlatList, Pressable, StyleSheet, Text, View } from 'react-native';
import { useRouter } from 'expo-router';
import { formatDistanceToNow } from 'date-fns';
import { ko } from 'date-fns/locale';

import { EmptyState } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useMarkRead, useNotifications } from '@/api/notification';
import type { AppNotification } from '@/domain/notification';

const PAGE_SIZE = 20;

/**
 * [N18] 공용 알림 목록(모바일 화면·태블릿/데스크톱 팝오버가 함께 쓴다). 행 = 읽지 않음 점 + 문장 +
 * "3분 전". 누르면 읽음 처리 후 이동 — 거래 유형(수정 포함)은 /transaction/[id], 삭제(S6 H16,
 * TX_DELETED_BY_OWNER — 그 거래는 이미 삭제돼 상세로 못 간다)는 /ledger-history, 그 외(한도·공유)는
 * /ledger?seg=accounts.
 */
export function NotificationList({ onNavigated }: { onNavigated?: () => void }) {
  const theme = useTheme();
  const router = useRouter();
  const markRead = useMarkRead();
  const [cursor, setCursor] = useState<number | undefined>(undefined);
  const [items, setItems] = useState<AppNotification[]>([]);
  const q = useNotifications(cursor);

  useEffect(() => {
    if (!q.data) return;
    setItems((prev) => (cursor === undefined ? q.data : [...prev, ...q.data]));
  }, [q.data, cursor]);

  const openItem = async (n: AppNotification) => {
    if (!n.read) await markRead.mutateAsync(n.id);
    onNavigated?.();
    if (n.type === 'TX_DELETED_BY_OWNER') {
      router.push('/ledger-history' as never); // [S6 H16] 삭제된 거래라 상세로 못 간다.
    } else if (n.transactionId != null) {
      router.push({ pathname: '/transaction/[id]', params: { id: n.transactionId } });
    } else {
      router.push('/ledger?seg=accounts');
    }
  };

  if (q.isLoading && items.length === 0) {
    return (
      <View style={styles.center}>
        <ActivityIndicator />
      </View>
    );
  }

  return (
    <FlatList
      data={items}
      keyExtractor={(n) => String(n.id)}
      renderItem={({ item }) => (
        <Pressable onPress={() => openItem(item)} style={styles.row}>
          <View style={[styles.dot, { backgroundColor: item.read ? 'transparent' : theme.primary }]} />
          <View style={styles.rowBody}>
            <Text style={[styles.message, { color: theme.text }]}>{item.message}</Text>
            <Text style={[styles.time, { color: theme.textMuted }]}>
              {formatDistanceToNow(new Date(item.createdAt), { addSuffix: true, locale: ko })}
            </Text>
          </View>
        </Pressable>
      )}
      ItemSeparatorComponent={() => <View style={[styles.sep, { backgroundColor: theme.grid }]} />}
      contentContainerStyle={items.length === 0 ? styles.emptyBox : undefined}
      ListEmptyComponent={<EmptyState text="새 알림이 없어요" />}
      ListFooterComponent={
        q.data && q.data.length >= PAGE_SIZE ? (
          <Pressable onPress={() => setCursor(items[items.length - 1]?.id)} style={styles.more}>
            <Text style={{ color: theme.primaryInk }}>더 보기</Text>
          </Pressable>
        ) : null
      }
    />
  );
}

const styles = StyleSheet.create({
  center: { padding: Spacing.four, alignItems: 'center' },
  emptyBox: { flexGrow: 1 },
  row: {
    flexDirection: 'row',
    gap: Spacing.two,
    paddingHorizontal: Spacing.three,
    paddingVertical: Spacing.two,
    alignItems: 'flex-start',
  },
  dot: { width: 8, height: 8, borderRadius: 4, marginTop: 6 },
  rowBody: { flex: 1, gap: 2 },
  message: { fontSize: 14, lineHeight: 20 },
  time: { fontSize: 12 },
  sep: { height: 1, marginLeft: Spacing.three + 8 + Spacing.two },
  more: { padding: Spacing.three, alignItems: 'center' },
});
