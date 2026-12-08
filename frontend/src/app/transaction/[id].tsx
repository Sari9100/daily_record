import { ActivityIndicator, ScrollView, StyleSheet, Text, View } from 'react-native';
import { AxiosError } from 'axios';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { format, parseISO } from 'date-fns';

import { EntryContainer } from '@/components/ledger/EntryContainer';
import { TransactionEntry, type TransactionInitial } from '@/components/ledger/TransactionEntry';
import { EmptyState, PermissionBadge } from '@/components/ui';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useAccounts, useDeleteTransaction, useTransaction } from '@/api/ledger';
import { useFamilyMembers } from '@/api/schedule';
import { useSettings } from '@/api/settings';
import { useAuthStore } from '@/store/auth';
import { visibleTo } from '@/lib/visibleTo';
import { TRANSACTION_TYPE_LABEL, type AccountRef, type Transaction, type TransactionType } from '@/domain/ledger';

/**
 * 유형별 노출 계좌. 그 계좌를 볼 수 없으면 null(=mask, frontend/CLAUDE.md §2).
 * 마스킹 거래(architecture/25 §2.4)는 이 함수들을 타지 않는다 — 호출부가 먼저 분기한다.
 */
function accountText(type: TransactionType, sourceAccount: AccountRef | null, targetAccount: AccountRef | null): string {
  const mask = '비공개';
  if (type === 'EXPENSE') return sourceAccount?.name ?? mask;
  if (type === 'INCOME') return targetAccount?.name ?? mask;
  return `${sourceAccount?.name ?? mask} → ${targetAccount?.name ?? mask}`;
}

function amountText(type: TransactionType, amount: number): string {
  const sign = type === 'EXPENSE' ? '-' : type === 'INCOME' ? '+' : '';
  return `${sign}${Math.round(amount).toLocaleString('ko-KR')}원`;
}

export default function EditTransactionScreen() {
  const theme = useTheme();
  const router = useRouter();
  const { id } = useLocalSearchParams<{ id: string }>();
  const numId = Number(id);

  const txQ = useTransaction(numId);
  const familyQ = useFamilyMembers();
  const accountsQ = useAccounts();
  const settingsQ = useSettings();
  const me = useAuthStore((s) => s.me);
  const deleteMut = useDeleteTransaction();

  if (txQ.isLoading) {
    return (
      <EntryContainer title="거래" onClose={() => router.back()}>
        <View style={styles.center}>
          <ActivityIndicator />
        </View>
      </EntryContainer>
    );
  }

  if (txQ.isError) {
    const status = txQ.error instanceof AxiosError ? txQ.error.response?.status : undefined;
    return (
      <EntryContainer title="거래" onClose={() => router.back()}>
        <EmptyState text={status === 404 ? '찾을 수 없는 항목이에요.' : '거래를 불러오지 못했습니다.'} />
      </EntryContainer>
    );
  }

  const t = txQ.data;
  if (!t) {
    return (
      <EntryContainer title="거래" onClose={() => router.back()}>
        <EmptyState text="찾을 수 없는 항목이에요." />
      </EntryContainer>
    );
  }

  // [S3, architecture/25 §2.4] 마스킹 거래 — 날짜만 있고 나머지는 null. 수정·삭제 불가.
  if (t.masked) {
    return (
      <EntryContainer title="거래 상세" onClose={() => router.back()}>
        <EmptyState text="비공개 거래예요. 금액과 내용은 작성자만 볼 수 있어요." />
      </EntryContainer>
    );
  }

  if (t.canEdit === false) {
    const authorName = familyQ.data?.find((m) => m.personId === t.createdBy)?.name ?? '알 수 없음';

    // §3.7 한 줄은 "입력값 대신 거래 값"으로 계산 — 거래의 출금·입금 계좌를 내가 보는 Account 목록에서 찾아 relation을 쓴다.
    const txAccounts = (accountsQ.data ?? []).filter(
      (a) => a.id === t.sourceAccount?.id || a.id === t.targetAccount?.id,
    );
    // 마스킹(위에서 처리)이 아닌 한 이 지점의 transactionType/amount/visibility 는 항상 서버가 채워 준다.
    const type = t.transactionType ?? 'EXPENSE';
    const visibility = t.visibility ?? 'PRIVATE';
    const visibleToResult = me
      ? visibleTo({
          me: { personId: me.personId, name: me.name, role: me.role },
          members: (familyQ.data ?? []).map((m) => ({ personId: m.personId, name: m.name, role: m.role })),
          visibility,
          accounts: txAccounts.map((a) => ({ ownerPersonId: a.ownerPersonId, relation: a.relation })),
          myShareLedgerWithParents: settingsQ.data?.shareLedgerWithParents ?? false,
        })
      : null;

    return (
      <EntryContainer title="거래 상세" onClose={() => router.back()}>
        <ScrollView contentContainerStyle={styles.summary}>
          <SummaryRow label="금액" value={amountText(type, t.amount ?? 0)} />
          <SummaryRow label="유형" value={TRANSACTION_TYPE_LABEL[type]} />
          <SummaryRow label="카테고리" value={t.category?.name ?? '(미분류)'} />
          <SummaryRow label="계좌" value={accountText(type, t.sourceAccount, t.targetAccount)} />
          <SummaryRow label="날짜" value={format(parseISO(t.occurredAt), 'yyyy-MM-dd HH:mm')} />
          <SummaryRow label="메모" value={t.memo ?? '-'} />

          <View style={styles.summaryRow}>
            <Text style={[styles.summaryLabel, { color: theme.textSecondary }]}>공개 범위</Text>
            <PermissionBadge visibility={visibility} />
          </View>

          <SummaryRow label="작성자" value={authorName} />

          {visibleToResult && (
            <Text style={[styles.visibleToText, { color: theme.textMuted }]}>👁 볼 수 있는 사람: {visibleToResult.label}</Text>
          )}

          <View style={[styles.noticeBox, { backgroundColor: theme.surfaceMuted }]}>
            <Text style={[styles.noticeText, { color: theme.textSecondary }]}>작성자만 수정할 수 있어요.</Text>
          </View>
        </ScrollView>
      </EntryContainer>
    );
  }

  const initial: TransactionInitial = {
    id: t.id,
    // canEdit===true 는 작성자 본인만(마스킹 거래는 항상 canEdit=false) — 아래 필드는 항상 채워져 있다.
    type: t.transactionType ?? 'EXPENSE',
    amount: String(t.amount ?? 0),
    sourceId: t.sourceAccount?.id ?? null,
    targetId: t.targetAccount?.id ?? null,
    categoryId: t.category?.id ?? null,
    visibility: t.visibility ?? 'PRIVATE',
    memo: t.memo ?? '',
    occurredAt: t.occurredAt,
    collectionId: t.collectionId,
    tags: t.tags ?? undefined,
  };

  return (
    <EntryContainer title="거래 편집" onClose={() => router.back()}>
      <TransactionEntry
        mode="edit"
        initial={initial}
        onSaved={() => router.back()}
        onDelete={async () => {
          await deleteMut.mutateAsync(numId);
          router.back();
        }}
      />
    </EntryContainer>
  );
}

function SummaryRow({ label, value }: { label: string; value: string }) {
  const theme = useTheme();
  return (
    <View style={styles.summaryRow}>
      <Text style={[styles.summaryLabel, { color: theme.textSecondary }]}>{label}</Text>
      <Text style={[styles.summaryValue, { color: theme.text }]}>{value}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  center: { flex: 1, alignItems: 'center', justifyContent: 'center' },
  summary: { padding: Spacing.three, gap: Spacing.three },
  summaryRow: { gap: 2 },
  summaryLabel: { fontSize: 13, fontWeight: '600' },
  summaryValue: { fontSize: 16 },
  visibleToText: { fontSize: 13 },
  noticeBox: { borderRadius: Radius.md, padding: Spacing.three, marginTop: Spacing.two },
  noticeText: { fontSize: 14 },
});
