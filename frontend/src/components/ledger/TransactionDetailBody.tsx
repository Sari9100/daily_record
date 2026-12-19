import { useState, type ReactNode } from 'react';
import { ActivityIndicator, ScrollView, StyleSheet, Text, View } from 'react-native';
import { AxiosError } from 'axios';
import { format, parseISO } from 'date-fns';

import { CommentThread } from '@/components/comment/CommentThread';
import { DetailTabs, EmptyState, PermissionBadge, type DetailTabOption } from '@/components/ui';
import { TransactionEntry, type TransactionInitial } from './TransactionEntry';
import { TransactionHistoryList } from './TransactionHistoryList';
import { accountText, amountText, TransactionSummaryCard } from './TransactionSummaryCard';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useAccounts, useDeleteTransaction, useTransaction } from '@/api/ledger';
import { useFamilyMembers } from '@/api/schedule';
import { useSettings } from '@/api/settings';
import { useAuthStore } from '@/store/auth';
import { visibleTo } from '@/lib/visibleTo';
import { TRANSACTION_TYPE_LABEL, type TransactionType } from '@/domain/ledger';

type DetailTabKey = 'detail' | 'comments';

/** [UX-9 W16] n이 0/null이면 숫자 없이. */
function commentTabLabel(commentCount: number | null | undefined): string {
  return commentCount && commentCount > 0 ? `💬 코멘트 ${commentCount}` : '💬 코멘트';
}

/**
 * 거래 상세 본문(UX-3 §2.7). `app/transaction/[id].tsx`(모바일·태블릿 라우트, 홈·이벤트 등 다른 화면에서도
 * 이 라우트로 들어올 수 있다)와 가계부 데스크톱 2단 상세 칸이 공유한다. 컨테이너(머리 줄·✕)는 호출부가
 * 그린다 — 이 컴포넌트는 본문만.
 *
 * `onClose`는 삭제 후 항상 호출된다(목록으로 복귀/선택 해제). 수정 저장 후에는 기본적으로도 호출한다(기존
 * 라우트 동작 그대로) — `keepOpenOnSave`를 넘긴 호출부(가계부 데스크톱 2단)만 선택을 유지한 채 그 자리에서
 * 갱신된 내용을 보여준다(§2.6). breakpoint로 추측하지 않는다 — 넓은 화면에서도 홈·이벤트 화면을 거쳐 이
 * 라우트로 들어오면 똑같이 "닫힌다"가 맞다.
 *
 * [UX-9 W2·W5] 마스킹이 아니면 위에 `DetailTabs`([상세] [💬 코멘트])를 둔다. `initialTab`은
 * `tab=comments` 라우트 파라미터·데스크톱 2단 호출부가 넘긴다. 탭을 바꿔도 상세 탭 내용(수정 폼 포함)은
 * 마운트를 유지한 채 숨긴다(입력 중이던 내용이 날아가지 않도록).
 */
export function TransactionDetailBody({
  id,
  onClose,
  keepOpenOnSave = false,
  initialTab,
}: {
  id: number;
  onClose: () => void;
  /** true면 수정 저장 후 onClose를 호출하지 않는다(가계부 데스크톱 2단 전용). */
  keepOpenOnSave?: boolean;
  initialTab?: DetailTabKey;
}) {
  const theme = useTheme();

  const txQ = useTransaction(id);
  const familyQ = useFamilyMembers();
  const accountsQ = useAccounts();
  const settingsQ = useSettings();
  const me = useAuthStore((s) => s.me);
  const deleteMut = useDeleteTransaction();
  const [tab, setTab] = useState<DetailTabKey>(initialTab ?? 'detail');

  if (txQ.isLoading) {
    return (
      <View style={styles.center}>
        <ActivityIndicator />
      </View>
    );
  }

  if (txQ.isError) {
    const status = txQ.error instanceof AxiosError ? txQ.error.response?.status : undefined;
    return <EmptyState text={status === 404 ? '찾을 수 없는 항목이에요.' : '거래를 불러오지 못했습니다.'} />;
  }

  const t = txQ.data;
  if (!t) {
    return <EmptyState text="찾을 수 없는 항목이에요." />;
  }

  // [S3, architecture/25 §2.4, UX-9 W4] 마스킹 거래 — 날짜만 있고 나머지는 null. 탭 바도 그리지 않는다.
  if (t.masked) {
    return <EmptyState text="비공개 거래예요. 금액과 내용은 작성자만 볼 수 있어요." />;
  }

  const writer = t.createdBy != null ? familyQ.data?.find((m) => m.personId === t.createdBy) : undefined;
  const accounts = accountsQ.data ?? [];

  const tabs: DetailTabOption<DetailTabKey>[] = [
    { value: 'detail', label: '상세' },
    { value: 'comments', label: commentTabLabel(t.commentCount) },
  ];

  let detailBody: ReactNode;

  // [S6 H2·H6] canEdit = editRole != null(작성자 AUTHOR 또는 계좌 소유자 OWNER). 둘 다 아니면 읽기 전용.
  if (t.editRole == null) {
    const authorName = writer?.name ?? '알 수 없음';

    // §3.7 한 줄은 "입력값 대신 거래 값"으로 계산 — 거래의 출금·입금 계좌를 내가 보는 Account 목록에서 찾아 relation을 쓴다.
    const txAccounts = accounts.filter((a) => a.id === t.sourceAccount?.id || a.id === t.targetAccount?.id);
    // 마스킹(위에서 처리)이 아닌 한 이 지점의 transactionType/amount/visibility 는 항상 서버가 채워 준다.
    const type: TransactionType = t.transactionType ?? 'EXPENSE';
    const visibility = t.visibility ?? 'PRIVATE';
    // [UX-7 U9] "볼 수 있는 사람"을 쓴 사람(작성자) 기준으로 — 자녀 자동 열람 여부도 작성자의 값을 쓴다.
    // 보는 사람이 작성자 본인이면(드문 경우 — 보통 여기는 둘 다 아닌 제3자) 지금 설정값을 그대로 쓴다.
    const isSelfAuthor = me != null && t.createdBy === me.personId;
    const myShareLedgerWithParents = isSelfAuthor
      ? settingsQ.data?.shareLedgerWithParents ?? false
      : writer?.ledgerShared ?? false;
    const visibleToResult = me && writer
      ? visibleTo({
          me: { personId: me.personId, name: me.name, role: me.role },
          author: { personId: writer.personId, name: writer.name, role: writer.role },
          members: (familyQ.data ?? []).map((m) => ({ personId: m.personId, name: m.name, role: m.role })),
          visibility,
          accounts: txAccounts.map((a) => ({ ownerPersonId: a.ownerPersonId, relation: a.relation })),
          myShareLedgerWithParents,
        })
      : null;

    detailBody = (
      <ScrollView contentContainerStyle={styles.summary}>
        <TransactionSummaryCard t={t} accounts={accounts} writer={writer} />

        <SummaryRow label="금액" value={amountText(type, t.amount ?? 0)} />
        <SummaryRow label="유형" value={TRANSACTION_TYPE_LABEL[type]} />
        <SummaryRow label="카테고리" value={t.category?.name ?? '(미분류)'} />
        <SummaryRow label="계좌" value={accountText(type, t.sourceAccount, t.targetAccount, accounts)} />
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
          <Text style={[styles.noticeText, { color: theme.textSecondary }]}>쓴 사람과 계좌 주인만 수정할 수 있어요.</Text>
        </View>
      </ScrollView>
    );
  } else {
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
      visibleToGrantees: t.visibleToGrantees,
      subjectPersonId: t.subjectPersonId,
    };

    // [S6 H19, UX-7 U9] 소유자 수정 — 유형·계좌·공개범위·공유토글을 TransactionEntry 가 잠그고, "볼 수
    // 있는 사람"도 이 작성자 기준으로 계산한다(ownerEdit가 없으면, 즉 작성자 본인 수정이면 TransactionEntry가
    // 알아서 me 기준으로 계산한다).
    const ownerEdit =
      t.editRole === 'OWNER'
        ? {
            authorName: writer?.name ?? '작성자',
            authorPersonId: t.createdBy ?? -1,
            authorRole: writer?.role ?? 'PARENT',
            authorLedgerShared: writer?.ledgerShared ?? false,
          }
        : undefined;

    detailBody = (
      <TransactionEntry
        mode="edit"
        initial={initial}
        ownerEdit={ownerEdit}
        // keepOpenOnSave(가계부 데스크톱 2단)만 저장 후 선택을 유지한다(§2.6) — 목록 쿼리 무효화·토스트는
        // useUpdateTransaction/TransactionEntry가 이미 처리한다. 그 외(라우트로 들어온 모든 경우)는 그대로
        // 닫는다(기존 동작 그대로 — 홈·이벤트 등 다른 화면에서 이 라우트로 들어와도 동일).
        onSaved={keepOpenOnSave ? () => {} : onClose}
        onDelete={async () => {
          await deleteMut.mutateAsync(id);
          onClose();
        }}>
        {/* [S6 H14, UX-7 U12] 접힘 토글 제거 — TransactionHistoryList가 자체 카드로 그린다. */}
        <TransactionHistoryList transactionId={id} />
      </TransactionEntry>
    );
  }

  return (
    <View style={styles.flex}>
      <DetailTabs tabs={tabs} value={tab} onChange={setTab} style={styles.tabsMargin} />
      <View style={[styles.flex, tab !== 'detail' && styles.hidden]}>{detailBody}</View>
      {tab === 'comments' && (
        <CommentThread
          targetType="TRANSACTION"
          targetId={id}
          header={<TransactionSummaryCard t={t} accounts={accounts} writer={writer} />}
        />
      )}
    </View>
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
  flex: { flex: 1 },
  hidden: { display: 'none' },
  tabsMargin: { paddingHorizontal: Spacing.three },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', paddingVertical: 60 },
  summary: { padding: Spacing.three, gap: Spacing.three },
  summaryRow: { gap: 2 },
  summaryLabel: { fontSize: 13, fontWeight: '600' },
  summaryValue: { fontSize: 16 },
  visibleToText: { fontSize: 13 },
  noticeBox: { borderRadius: Radius.md, padding: Spacing.three, marginTop: Spacing.two },
  noticeText: { fontSize: 14 },
});
