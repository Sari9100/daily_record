import { ActivityIndicator, ScrollView, StyleSheet, Text, View } from 'react-native';
import { AxiosError } from 'axios';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { format, parseISO } from 'date-fns';

import { TransactionForm, type TransactionInitial } from '@/components/TransactionForm';
import { EmptyState, SidePanel } from '@/components/ui';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useTransaction, useDeleteTransaction, useUpdateTransaction } from '@/api/ledger';
import { useFamilyMembers } from '@/api/schedule';
import { TRANSACTION_TYPE_LABEL, type Transaction } from '@/domain/ledger';
import type { Visibility } from '@/domain/types';
import { confirmAsync } from '@/lib/confirm';

const VISIBILITY_LABEL: Record<Visibility, string> = {
  PRIVATE: '개인',
  SHARED_PERSONAL: '공유개인',
  PARENTS: '부모공유',
  FAMILY: '가족',
};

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
  const updateMut = useUpdateTransaction(numId);
  const deleteMut = useDeleteTransaction();

  if (txQ.isLoading) {
    return (
      <SidePanel title="거래" onClose={() => router.back()}>
        <View style={styles.center}>
          <ActivityIndicator />
        </View>
      </SidePanel>
    );
  }

  if (txQ.isError) {
    const status = txQ.error instanceof AxiosError ? txQ.error.response?.status : undefined;
    return (
      <SidePanel title="거래" onClose={() => router.back()}>
        <EmptyState text={status === 404 ? '찾을 수 없는 항목이에요.' : '거래를 불러오지 못했습니다.'} />
      </SidePanel>
    );
  }

  const t = txQ.data;
  if (!t) {
    return (
      <SidePanel title="거래" onClose={() => router.back()}>
        <EmptyState text="찾을 수 없는 항목이에요." />
      </SidePanel>
    );
  }

  if (t.canEdit === false) {
    const authorName = familyQ.data?.find((m) => m.personId === t.createdBy)?.name ?? '알 수 없음';
    return (
      <SidePanel title="거래 상세" onClose={() => router.back()}>
        <ScrollView contentContainerStyle={styles.summary}>
          <SummaryRow label="금액" value={amountText(t)} />
          <SummaryRow label="유형" value={TRANSACTION_TYPE_LABEL[t.transactionType]} />
          <SummaryRow label="카테고리" value={t.category?.name ?? '(미분류)'} />
          <SummaryRow label="계좌" value={accountText(t)} />
          <SummaryRow label="날짜" value={format(parseISO(t.occurredAt), 'yyyy-MM-dd HH:mm')} />
          <SummaryRow label="메모" value={t.memo ?? '-'} />
          <SummaryRow label="공개 범위" value={VISIBILITY_LABEL[t.visibility]} />
          <SummaryRow label="작성자" value={authorName} />

          <View style={[styles.noticeBox, { backgroundColor: theme.surfaceMuted }]}>
            <Text style={[styles.noticeText, { color: theme.textSecondary }]}>작성자만 수정할 수 있어요.</Text>
          </View>
        </ScrollView>
      </SidePanel>
    );
  }

  const initial: TransactionInitial = {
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
    <SidePanel title="거래 편집" onClose={() => router.back()}>
      <TransactionForm
        initial={initial}
        submitting={updateMut.isPending}
        deleting={deleteMut.isPending}
        submitLabel="수정"
        onSubmit={async (body) => {
          await updateMut.mutateAsync(body);
          router.back();
        }}
        onDelete={async () => {
          if (await confirmAsync('이 거래를 삭제할까요?')) {
            await deleteMut.mutateAsync(numId);
            router.back();
          }
        }}
      />
    </SidePanel>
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
  noticeBox: { borderRadius: Radius.md, padding: Spacing.three, marginTop: Spacing.two },
  noticeText: { fontSize: 14 },
});
