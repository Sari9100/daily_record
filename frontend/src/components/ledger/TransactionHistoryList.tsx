import { useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import { Card, EmptyState } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useTransactionHistory } from '@/api/ledger';
import { useFamilyMembers } from '@/api/schedule';
import { useAuthStore } from '@/store/auth';
import { subjectJosa } from '@/lib/josa';
import { actionLabel, actorPrefix, formatFieldValue, timeText } from '@/lib/historyFormat';
import { CHANGED_FIELD_LABEL, type TransactionHistoryItem } from '@/domain/ledger';

const COLLAPSED_COUNT = 5;
const MAX_FIELD_LINES = 3;

/**
 * [S6 H14, UX-7 U12] 거래 상세의 "변경 내역" 카드 — 접힘 없이 최신순, 6개 넘으면 5개 + [전체 보기].
 * 아이콘(CREATE ＋/UPDATE ✎/DELETE 🗑/RESTORE ↺) · 굵은 "{내가|이름가} {동작}" · 시각 · 바뀐 필드
 * "라벨 전 → 후"(최대 3줄, 넘으면 "외 N개"). 비서로 만든 CREATE는 "{이름}가 비서로 입력"(C-4 T14 —
 * 텔레그램 봇과 앱 채팅이 모두 같은 Hermes 경로라 서버도 둘을 구분 못 한다. 서버 enum(ChangedVia.HERMES)·
 * TransactionSource.TELEGRAM 값 자체는 그대로다).
 */
export function TransactionHistoryList({ transactionId }: { transactionId: number }) {
  const theme = useTheme();
  const me = useAuthStore((s) => s.me);
  const familyQ = useFamilyMembers();
  const q = useTransactionHistory(transactionId);
  const [expanded, setExpanded] = useState(false);

  if (q.isLoading) {
    return (
      <Card title="변경 내역">
        <View style={styles.center}>
          <ActivityIndicator />
        </View>
      </Card>
    );
  }
  if (!q.data || q.data.length === 0) {
    return (
      <Card title="변경 내역">
        <EmptyState text="변경 이력이 없어요" />
      </Card>
    );
  }

  const members = (familyQ.data ?? []).map((m) => ({ personId: m.personId, name: m.name }));
  const newestFirst = [...q.data].reverse();
  const shown = expanded ? newestFirst : newestFirst.slice(0, COLLAPSED_COUNT);
  const hiddenCount = newestFirst.length - shown.length;

  return (
    <Card title="변경 내역">
      <View style={styles.list}>
        {shown.map((item, i) => (
          <HistoryRow key={i} item={item} me={me?.personId ?? null} members={members} />
        ))}
      </View>
      {hiddenCount > 0 && (
        <Pressable onPress={() => setExpanded(true)} style={styles.more} hitSlop={8}>
          <Text style={{ color: theme.primaryInk }}>전체 보기 ({newestFirst.length})</Text>
        </Pressable>
      )}
    </Card>
  );
}

function HistoryRow({
  item,
  me,
  members,
}: {
  item: TransactionHistoryItem;
  me: number | null;
  members: { personId: number; name: string }[];
}) {
  const theme = useTheme();
  const icon = item.action === 'CREATE' ? '＋' : item.action === 'UPDATE' ? '✎' : item.action === 'DELETE' ? '🗑' : '↺';
  const name = item.changedBy?.name ?? '가족';
  const isMe = item.changedBy != null && item.changedBy.personId === me;

  const headline =
    item.action === 'CREATE' && item.changedVia === 'HERMES'
      ? `${name}${subjectJosa(name)} 비서로 입력`
      : `${actorPrefix(name, isMe)} ${actionLabel(item.action)}`;

  const fields = item.changedFields.slice(0, MAX_FIELD_LINES);
  const overflow = item.changedFields.length - fields.length;

  return (
    <View style={styles.row}>
      <Text style={styles.icon}>{icon}</Text>
      <View style={styles.rowBody}>
        <Text style={[styles.headline, { color: theme.text }]}>
          <Text style={styles.bold}>{headline}</Text> · {timeText(item.changedAt)}
        </Text>
        {fields.map((field) => (
          <Text key={field} style={[styles.fieldLine, { color: theme.textSecondary }]}>
            {CHANGED_FIELD_LABEL[field] ?? field} {formatFieldValue(field, item.before, members)} →{' '}
            {formatFieldValue(field, item.after, members)}
          </Text>
        ))}
        {overflow > 0 && (
          <Text style={[styles.fieldLine, { color: theme.textSecondary }]}>외 {overflow}개</Text>
        )}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  center: { padding: Spacing.two, alignItems: 'center' },
  list: { gap: Spacing.two },
  row: { flexDirection: 'row', gap: 10 },
  icon: { fontSize: 15, width: 18, textAlign: 'center' },
  rowBody: { flex: 1, gap: 2 },
  headline: { fontSize: 13 },
  bold: { fontWeight: '700' },
  fieldLine: { fontSize: 13 },
  more: { paddingTop: Spacing.two, alignItems: 'center' },
});
