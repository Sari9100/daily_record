import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';
import { format, parseISO } from 'date-fns';

import { EmptyState } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useTransactionHistory } from '@/api/ledger';
import { CHANGED_FIELD_LABEL, type HistoryAction, type TransactionHistoryItem } from '@/domain/ledger';

function actionLabel(action: HistoryAction): string {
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

/** [problems/32 B1] 계좌 id는 있는데 이름이 없으면(서버가 열람 권한으로 가림) "볼 수 없는 계좌". */
function accountNameOrMasked(id: unknown, name: unknown): string {
  if (typeof name === 'string') return name;
  return id != null ? '볼 수 없는 계좌' : '-';
}

/** [S6 H8] 스냅샷(before/after)에서 필드 하나의 표시용 값을 뽑는다 — 계좌·카테고리·태그는 이름 스냅샷. */
function formatFieldValue(field: string, snapshot: Record<string, unknown> | null): string {
  if (!snapshot) return '-';
  switch (field) {
    case 'type': {
      const v = snapshot.type;
      return v === 'EXPENSE' ? '지출' : v === 'INCOME' ? '수입' : v === 'TRANSFER' ? '이체' : '-';
    }
    case 'subjectPersonId':
      return snapshot.subjectPersonId != null ? String(snapshot.subjectPersonId) : '없음';
    case 'amount': {
      const v = snapshot.amount;
      return typeof v === 'number' ? Math.round(v).toLocaleString('ko-KR') : '-';
    }
    case 'categoryId':
      return typeof snapshot.categoryName === 'string' ? snapshot.categoryName : '(미분류)';
    case 'sourceAccountId':
      return accountNameOrMasked(snapshot.sourceAccountId, snapshot.sourceAccountName);
    case 'targetAccountId':
      return accountNameOrMasked(snapshot.targetAccountId, snapshot.targetAccountName);
    case 'tagIds': {
      const v = snapshot.tagNames;
      return Array.isArray(v) && v.length > 0 ? v.join(', ') : '없음';
    }
    case 'occurredAt': {
      const v = snapshot.occurredAt;
      return typeof v === 'string' ? format(parseISO(v), 'yyyy-MM-dd HH:mm') : '-';
    }
    case 'memo':
      return typeof snapshot.memo === 'string' && snapshot.memo ? snapshot.memo : '(없음)';
    case 'visibility':
      return typeof snapshot.visibility === 'string' ? snapshot.visibility : '-';
    case 'visibleToGrantees':
      return snapshot.visibleToGrantees ? '켬' : '끔';
    case 'collectionId':
      return snapshot.collectionId != null ? String(snapshot.collectionId) : '없음';
    default:
      return '-';
  }
}

/**
 * [S6 H14] 거래 상세의 접힌 [변경 이력 ▸] 본문. 항목 = 시각 · 누가 · 무엇을(필드: 전 → 후).
 * 목업 모양은 UX-7에서 맞춘다 — 지금은 읽을 수 있는 최소 표현.
 */
export function TransactionHistoryList({ transactionId }: { transactionId: number }) {
  const theme = useTheme();
  const q = useTransactionHistory(transactionId);

  if (q.isLoading) {
    return (
      <View style={styles.center}>
        <ActivityIndicator />
      </View>
    );
  }
  if (!q.data || q.data.length === 0) {
    return <EmptyState text="변경 이력이 없어요" />;
  }

  return (
    <View style={styles.list}>
      {q.data.map((item: TransactionHistoryItem, i) => (
        <View key={i} style={[styles.row, { borderColor: theme.grid }]}>
          <Text style={[styles.meta, { color: theme.textSecondary }]}>
            {format(parseISO(item.changedAt), 'M/d HH:mm')} · {item.changedBy?.name ?? '가족'} · {actionLabel(item.action)}
          </Text>
          {item.changedFields.length > 0 ? (
            item.changedFields.map((field) => (
              <Text key={field} style={[styles.fieldLine, { color: theme.text }]}>
                {CHANGED_FIELD_LABEL[field] ?? field} {formatFieldValue(field, item.before)} → {formatFieldValue(field, item.after)}
              </Text>
            ))
          ) : (
            <Text style={[styles.fieldLine, { color: theme.textSecondary }]}>
              {item.action === 'CREATE' ? '생성됨' : item.action === 'DELETE' ? '삭제됨' : item.action === 'RESTORE' ? '복원됨' : ''}
            </Text>
          )}
        </View>
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  center: { padding: Spacing.three, alignItems: 'center' },
  list: { gap: Spacing.two },
  row: { borderBottomWidth: 1, paddingVertical: Spacing.two, gap: 2 },
  meta: { fontSize: 12, fontWeight: '600' },
  fieldLine: { fontSize: 13 },
});
