import { useState } from 'react';
import { ActivityIndicator, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { format } from 'date-fns';

import { Badge, Button, EmptyState, ListRow, SegmentedControl, type SegmentOption } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useCaptureNotifications, type CaptureStatus } from '@/api/capture';

const STATUS_OPTIONS: SegmentOption<CaptureStatus | 'ALL'>[] = [
  { value: 'ALL', label: '전체' },
  { value: 'RECEIVED', label: '수신됨' },
  { value: 'DUPLICATE', label: '재수신' },
];

const STATUS_BADGE: Record<CaptureStatus, { label: string; variant: 'default' | 'accent' | 'warn' | 'good' }> = {
  RECEIVED: { label: '수신됨', variant: 'good' },
  DUPLICATE: { label: '재수신', variant: 'warn' },
  NEEDS_REVIEW: { label: '확인 필요', variant: 'warn' },
  IGNORED: { label: '무시됨', variant: 'default' },
  PROCESSED: { label: '등록됨', variant: 'accent' },
  FAILED: { label: '실패', variant: 'warn' },
};

/**
 * architecture/53 §2 — 받은 알림 목록. 1단계는 파싱·가계부 등록을 하지 않으므로 상태는 거의 전부
 * RECEIVED/DUPLICATE다(그 외 값은 2단계 이후에 실제로 쓰인다).
 */
export default function CaptureNotificationsScreen() {
  const theme = useTheme();
  const [status, setStatus] = useState<CaptureStatus | 'ALL'>('ALL');
  const [page, setPage] = useState(0);
  const notificationsQ = useCaptureNotifications(status === 'ALL' ? null : status, page);

  const changeStatus = (next: CaptureStatus | 'ALL') => {
    setStatus(next);
    setPage(0);
  };

  const data = notificationsQ.data;
  const items = data?.content ?? [];

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['bottom']}>
      <View style={styles.header}>
        <SegmentedControl options={STATUS_OPTIONS} value={status} onChange={changeStatus} />
      </View>

      {notificationsQ.isLoading ? (
        <View style={styles.center}>
          <ActivityIndicator />
        </View>
      ) : items.length === 0 ? (
        <EmptyState text="받은 알림이 없어요." />
      ) : (
        <ScrollView contentContainerStyle={styles.scroll}>
          <View style={styles.list}>
            {items.map((n) => {
              const badge = STATUS_BADGE[n.status];
              return (
                <ListRow
                  key={n.id}
                  title={n.title || '(제목 없음)'}
                  subtitle={`${n.appCode} · ${format(new Date(n.receivedAt), 'MM/dd HH:mm')}${n.body ? ' · ' + n.body : ''}`}
                  trailing={<Badge label={badge.label} variant={badge.variant} />}
                />
              );
            })}
          </View>

          {data && data.totalPages > 1 && (
            <View style={styles.pager}>
              <Button label="이전" size="sm" variant="outline" disabled={page === 0} onPress={() => setPage((p) => p - 1)} />
              <Text style={{ color: theme.textSecondary, fontSize: 13 }}>
                {page + 1} / {data.totalPages}
              </Text>
              <Button
                label="다음"
                size="sm"
                variant="outline"
                disabled={page + 1 >= data.totalPages}
                onPress={() => setPage((p) => p + 1)}
              />
            </View>
          )}
        </ScrollView>
      )}
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  header: { padding: Spacing.three },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center' },
  scroll: { paddingHorizontal: Spacing.three, paddingBottom: 96, gap: Spacing.three },
  list: { gap: Spacing.two },
  pager: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: Spacing.three, marginTop: Spacing.two },
});
