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
import { TRANSACTION_TYPE_LABEL, type Transaction } from '@/domain/ledger';

/** 유형별 노출 계좌. 그 계좌를 볼 수 없으면 null(=mask, frontend/CLAUDE.md §2). */
function accountText(t: Transaction): string {
  const mask = '비공개';
  if (t.transactionType === 'EXPENSE') return t.sourceAccount?.name ?? mask;
  if (t.transactionType === 'INCOME') return t.targetAccount?.name ?? mask;
  return `${t.sourceAccount?.name ?? mask} → ${t.targetAccount?.name ?? mask}`;
}

function amountText(t: Transaction): string {
  const sign = t.transactionType === 'EXPENSE' ? '-' : t.transactionType === 'INCOME' ? '+' : '';
  return `${sign}${Math.round(t.amount).toLocaleString('ko-KR')}원`;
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

  if (t.canEdit === false) {
    const authorName = familyQ.data?.find((m) => m.personId === t.createdBy)?.name ?? '알 수 없음';

    // §3.7 한 줄은 "입력값 대신 거래 값"으로 계산 — 거래의 출금·입금 계좌를 내가 보는 Account 목록에서 찾아 relation을 쓴다.
    const txAccounts = (accountsQ.data ?? []).filter(
      (a) => a.id === t.sourceAccount?.id || a.id === t.targetAccount?.id,
    );
    const visibleToResult = me
      ? visibleTo({
          me: { personId: me.personId, name: me.name, role: me.role },
          members: (familyQ.data ?? []).map((m) => ({ personId: m.personId, name: m.name, role: m.role })),
          visibility: t.visibility,
          accounts: txAccounts.map((a) => ({ ownerPersonId: a.ownerPersonId, relation: a.relation })),
          myShareLedgerWithParents: settingsQ.data?.shareLedgerWithParents ?? false,
        })
      : null;

    return (
      <EntryContainer title="거래 상세" onClose={() => router.back()}>
        <ScrollView contentContainerStyle={styles.summary}>
          <SummaryRow label="금액" value={amountText(t)} />
          <SummaryRow label="유형" value={TRANSACTION_TYPE_LABEL[t.transactionType]} />
          <SummaryRow label="카테고리" value={t.category?.name ?? '(미분류)'} />
          <SummaryRow label="계좌" value={accountText(t)} />
          <SummaryRow label="날짜" value={format(parseISO(t.occurredAt), 'yyyy-MM-dd HH:mm')} />
          <SummaryRow label="메모" value={t.memo ?? '-'} />

          <View style={styles.summaryRow}>
            <Text style={[styles.summaryLabel, { color: theme.textSecondary }]}>공개 범위</Text>
            <PermissionBadge visibility={t.visibility} />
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
    type: t.transactionType,
    amount: String(t.amount),
    sourceId: t.sourceAccount?.id ?? null,
    targetId: t.targetAccount?.id ?? null,
    categoryId: t.category?.id ?? null,
    visibility: t.visibility,
    memo: t.memo ?? '',
    occurredAt: t.occurredAt,
    collectionId: t.collectionId,
    tags: t.tags,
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
