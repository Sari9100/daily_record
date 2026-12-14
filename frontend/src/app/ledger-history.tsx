import { ActivityIndicator, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { addDays, format, isWithinInterval, parseISO, subDays } from 'date-fns';

import { Button, EmptyState } from '@/components/ui';
import { MemberAvatar } from '@/components/ui/MemberAvatar';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useLedgerHistory, useRestoreTransaction } from '@/api/ledger';
import { useFamilyMembers } from '@/api/schedule';
import { confirmAsync } from '@/lib/confirm';
import { actorPrefix, actionLabel, formatFieldValue, timeText } from '@/lib/historyFormat';
import { useAuthStore } from '@/store/auth';
import { useToastStore } from '@/store/toast';
import { CHANGED_FIELD_LABEL, type LedgerHistoryItem } from '@/domain/ledger';

const RESTORE_WINDOW_DAYS = 30;
const MAX_FIELD_LINES = 3;

type Group = { label: string; items: LedgerHistoryItem[] };

/** [UX-7 U13] 묶음은 "최근 30일" / "이전" 2단뿐 — changedAt(바뀐 시각) 기준. */
function groupByRecency(items: LedgerHistoryItem[]): Group[] {
  const groups: Group[] = [];
  const now = new Date();
  for (const item of items) {
    const recent = isWithinInterval(parseISO(item.changedAt), { start: subDays(now, RESTORE_WINDOW_DAYS), end: now });
    const label = recent ? '최근 30일' : '이전';
    const last = groups[groups.length - 1];
    if (last && last.label === label) {
      last.items.push(item);
    } else {
      groups.push({ label, items: [item] });
    }
  }
  return groups;
}

/**
 * [S6 H15, UX-7 U13·U14] 변경 내역 화면 — 남이 한 변경 + 내 삭제(30일 안)를 보여주고, 삭제 행엔 [복원] +
 * "M월 d일까지 복원할 수 있어요". 삭제 행은 상세로 가면 404라 누를 수 없다(S6부터 그대로).
 */
export default function LedgerHistoryScreen() {
  const theme = useTheme();
  const router = useRouter();
  const me = useAuthStore((s) => s.me);
  const showToast = useToastStore((s) => s.showToast);
  const restoreMut = useRestoreTransaction();
  const familyQ = useFamilyMembers();
  const q = useLedgerHistory();
  const members = (familyQ.data ?? []).map((m) => ({ personId: m.personId, name: m.name }));

  const items = q.data?.pages.flat() ?? [];
  const groups = groupByRecency(items);

  const openItem = (item: LedgerHistoryItem) => {
    if (item.action === 'DELETE') return;
    router.push({ pathname: '/transaction/[id]', params: { id: item.transactionId } });
  };

  const restore = async (item: LedgerHistoryItem) => {
    const label = item.summary.memo ?? item.summary.categoryName ?? '거래';
    if (!(await confirmAsync(`'${label}' 거래를 복원할까요?`, '복원'))) return;
    try {
      await restoreMut.mutateAsync(item.transactionId);
      showToast({ message: '복원했어요' });
    } catch (e) {
      showToast({ message: e instanceof Error ? e.message : '복원에 실패했어요.' });
    }
  };

  if (q.isLoading) {
    return (
      <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['bottom']}>
        <View style={styles.center}>
          <ActivityIndicator />
        </View>
      </SafeAreaView>
    );
  }

  if (items.length === 0) {
    return (
      <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['bottom']}>
        <EmptyState text="변경 내역이 없어요" />
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['bottom']}>
      <ScrollView contentContainerStyle={styles.content}>
        <Text style={[styles.notice, { color: theme.textSecondary }]}>
          내 거래와 내 계좌 거래를 다른 사람이 바꾸거나 지운 기록이에요. 지운 거래는 30일 안에 복원할 수 있어요.
        </Text>
        {groups.map((group) => (
          <View key={group.label} style={styles.dayBlock}>
            <Text style={[styles.dayLabel, { color: theme.textSecondary }]}>{group.label}</Text>
            <View style={[styles.group, { backgroundColor: theme.surface, borderColor: theme.ring }]}>
              {group.items.map((item, i) => {
                const isMe = item.changedBy != null && item.changedBy.personId === me?.personId;
                const name = item.changedBy?.name ?? '가족';
                const restoreBy = format(addDays(parseISO(item.changedAt), RESTORE_WINDOW_DAYS), 'M월 d일');
                const fields = item.changedFields.slice(0, MAX_FIELD_LINES);
                const overflow = item.changedFields.length - fields.length;
                return (
                  <View key={item.historyId} style={[i > 0 && styles.rowSep, i > 0 && { borderColor: theme.grid }]}>
                    <Pressable onPress={() => openItem(item)} disabled={item.action === 'DELETE'} style={styles.row}>
                      <Text style={styles.icon}>{item.action === 'DELETE' ? '🗑' : item.action === 'RESTORE' ? '↺' : '✎'}</Text>
                      <View style={styles.rowBody}>
                        <Text style={[styles.title, { color: theme.text }]} numberOfLines={1}>
                          {item.summary.memo ?? item.summary.categoryName ?? '(미분류)'}{' '}
                          {Math.round(item.summary.amount).toLocaleString('ko-KR')}원
                        </Text>
                        <View style={styles.metaRow}>
                          {item.changedBy != null && <MemberAvatar personId={item.changedBy.personId} size="sm" />}
                          <Text style={[styles.meta, { color: theme.textSecondary }]}>
                            {actorPrefix(name, isMe)} {actionLabel(item.action)} · {timeText(item.changedAt)}
                          </Text>
                        </View>
                        {/* [UX-7 U7·U13] 바뀐 필드 "라벨 전 → 후"(최대 3줄, 넘으면 외 N개) — 목업 "금액 8,000 → 8,500". */}
                        {fields.map((field) => (
                          <Text key={field} style={[styles.fieldLine, { color: theme.text }]}>
                            {CHANGED_FIELD_LABEL[field] ?? field} {formatFieldValue(field, item.before, members)} →{' '}
                            {formatFieldValue(field, item.after, members)}
                          </Text>
                        ))}
                        {overflow > 0 && (
                          <Text style={[styles.fieldLine, { color: theme.textSecondary }]}>외 {overflow}개</Text>
                        )}
                        {item.canRestore && (
                          <View style={styles.restoreRow}>
                            <Button label="복원" size="sm" variant="outline" onPress={() => restore(item)} />
                            <Text style={[styles.restoreHint, { color: theme.textMuted }]}>
                              {restoreBy}까지 복원할 수 있어요
                            </Text>
                          </View>
                        )}
                      </View>
                    </Pressable>
                  </View>
                );
              })}
            </View>
          </View>
        ))}
        {q.hasNextPage && (
          <Pressable onPress={() => q.fetchNextPage()} style={styles.more} disabled={q.isFetchingNextPage}>
            {q.isFetchingNextPage ? <ActivityIndicator /> : <Text style={{ color: theme.primaryInk }}>더 보기</Text>}
          </Pressable>
        )}
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center' },
  content: { padding: Spacing.three },
  notice: { fontSize: 12, marginBottom: 4 },
  dayBlock: { marginBottom: 4 },
  dayLabel: { fontSize: 13, fontWeight: '600', marginTop: 16, marginBottom: 6, paddingHorizontal: 2 },
  group: { borderWidth: 1, borderRadius: 16, paddingHorizontal: 14 },
  rowSep: { borderTopWidth: 1 },
  row: { flexDirection: 'row', gap: 10, paddingVertical: Spacing.two + 2 },
  icon: { fontSize: 15, marginTop: 2 },
  rowBody: { flex: 1, gap: 4 },
  title: { fontSize: 15, fontWeight: '600' },
  metaRow: { flexDirection: 'row', alignItems: 'center', gap: 6 },
  meta: { fontSize: 12 },
  fieldLine: { fontSize: 13 },
  restoreRow: { flexDirection: 'row', alignItems: 'center', gap: 8, marginTop: 2 },
  restoreHint: { fontSize: 12 },
  more: { padding: Spacing.three, alignItems: 'center' },
});
