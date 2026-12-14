import { useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { AxiosError } from 'axios';
import { Ionicons } from '@expo/vector-icons';
import { format, parseISO } from 'date-fns';
import { ko } from 'date-fns/locale';

import { EmptyState, MemberAvatar, PermissionBadge } from '@/components/ui';
import { TransactionEntry, type TransactionInitial } from './TransactionEntry';
import { TransactionHistoryList } from './TransactionHistoryList';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useAccounts, useDeleteTransaction, useTransaction } from '@/api/ledger';
import { useFamilyMembers } from '@/api/schedule';
import { useSettings } from '@/api/settings';
import { useAuthStore } from '@/store/auth';
import { subjectJosa } from '@/lib/josa';
import { visibleTo } from '@/lib/visibleTo';
import { TRANSACTION_TYPE_LABEL, type Account, type AccountRef, type Transaction, type TransactionType } from '@/domain/ledger';

/**
 * 유형별 노출 계좌. 그 계좌를 볼 수 없으면 null(=mask, frontend/CLAUDE.md §2).
 * 마스킹 거래는 이 함수들을 타지 않는다 — 호출부가 먼저 분기한다.
 */
function accountLabel(ref: AccountRef | null, accounts: Account[]): string {
  if (!ref) return '비공개';
  const full = accounts.find((a) => a.id === ref.id);
  return full?.ownerType === 'FAMILY' ? `${ref.name} · 공용` : ref.name;
}

function accountText(type: TransactionType, sourceAccount: AccountRef | null, targetAccount: AccountRef | null, accounts: Account[]): string {
  if (type === 'EXPENSE') return accountLabel(sourceAccount, accounts);
  if (type === 'INCOME') return accountLabel(targetAccount, accounts);
  return `${accountLabel(sourceAccount, accounts)} → ${accountLabel(targetAccount, accounts)}`;
}

function amountText(type: TransactionType, amount: number): string {
  const sign = type === 'EXPENSE' ? '-' : type === 'INCOME' ? '+' : '';
  return `${sign}${Math.round(amount).toLocaleString('ko-KR')}`;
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
 */
export function TransactionDetailBody({
  id,
  onClose,
  keepOpenOnSave = false,
}: {
  id: number;
  onClose: () => void;
  /** true면 수정 저장 후 onClose를 호출하지 않는다(가계부 데스크톱 2단 전용). */
  keepOpenOnSave?: boolean;
}) {
  const theme = useTheme();

  const txQ = useTransaction(id);
  const familyQ = useFamilyMembers();
  const accountsQ = useAccounts();
  const settingsQ = useSettings();
  const me = useAuthStore((s) => s.me);
  const deleteMut = useDeleteTransaction();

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

  // [S3, architecture/25 §2.4] 마스킹 거래 — 날짜만 있고 나머지는 null. 수정·삭제 불가.
  if (t.masked) {
    return <EmptyState text="비공개 거래예요. 금액과 내용은 작성자만 볼 수 있어요." />;
  }

  // [S6 H2·H6] canEdit = editRole != null(작성자 AUTHOR 또는 계좌 소유자 OWNER). 둘 다 아니면 읽기 전용.
  if (t.editRole == null) {
    const authorName = familyQ.data?.find((m) => m.personId === t.createdBy)?.name ?? '알 수 없음';

    // §3.7 한 줄은 "입력값 대신 거래 값"으로 계산 — 거래의 출금·입금 계좌를 내가 보는 Account 목록에서 찾아 relation을 쓴다.
    const txAccounts = (accountsQ.data ?? []).filter(
      (a) => a.id === t.sourceAccount?.id || a.id === t.targetAccount?.id,
    );
    // 마스킹(위에서 처리)이 아닌 한 이 지점의 transactionType/amount/visibility 는 항상 서버가 채워 준다.
    const type: TransactionType = t.transactionType ?? 'EXPENSE';
    const visibility = t.visibility ?? 'PRIVATE';
    const writer = t.createdBy != null ? familyQ.data?.find((m) => m.personId === t.createdBy) : undefined;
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
      <ScrollView contentContainerStyle={styles.summary}>
        <View style={[styles.summaryCard, { backgroundColor: theme.surface, borderColor: theme.ring }]}>
          <View style={styles.summaryCardHead}>
            <View style={styles.grow}>
              <Text style={[styles.summaryCardTitle, { color: theme.text }]} numberOfLines={1}>
                {t.memo ?? t.category?.name ?? '(미분류)'}
              </Text>
              <Text style={[styles.summaryCardSub, { color: theme.textSecondary }]}>
                {format(parseISO(t.occurredAt), 'M월 d일 (E)', { locale: ko })} · {t.category?.name ?? '(미분류)'}
              </Text>
            </View>
            <Text style={[styles.stat, { color: theme.text }]}>{amountText(type, t.amount ?? 0)}</Text>
          </View>
          <View style={styles.summaryCardTags}>
            {writer && (
              <>
                <MemberAvatar personId={writer.personId} size="sm" />
                <Text style={[styles.summaryTagText, { color: theme.textSecondary }]}>
                  {writer.name}
                  {subjectJosa(writer.name)} 사용
                </Text>
              </>
            )}
            <Text style={[styles.tagPlain, { backgroundColor: theme.grid, color: theme.text }]}>
              {accountText(type, t.sourceAccount, t.targetAccount, accountsQ.data ?? [])}
            </Text>
            <PermissionBadge visibility={visibility} />
          </View>
        </View>

        <SummaryRow label="금액" value={amountText(type, t.amount ?? 0)} />
        <SummaryRow label="유형" value={TRANSACTION_TYPE_LABEL[type]} />
        <SummaryRow label="카테고리" value={t.category?.name ?? '(미분류)'} />
        <SummaryRow label="계좌" value={accountText(type, t.sourceAccount, t.targetAccount, accountsQ.data ?? [])} />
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
    visibleToGrantees: t.visibleToGrantees,
    subjectPersonId: t.subjectPersonId,
  };

  // [S6 H19] 소유자 수정 — 유형·계좌·공개범위·공유토글을 TransactionEntry 가 읽기 전용으로 보인다.
  const authorName = familyQ.data?.find((m) => m.personId === t.createdBy)?.name ?? '작성자';
  const ownerEdit = t.editRole === 'OWNER' ? { authorName } : undefined;

  return (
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
      <HistorySection transactionId={id} />
    </TransactionEntry>
  );
}

/** [S6 H14] 접힌 [변경 이력 ▸] — 작성자·소유자만 이 분기(editRole != null)까지 온다. */
function HistorySection({ transactionId }: { transactionId: number }) {
  const theme = useTheme();
  const [open, setOpen] = useState(false);
  return (
    <View style={styles.historySection}>
      <Pressable onPress={() => setOpen((v) => !v)} style={styles.historyToggle} hitSlop={8}>
        <Text style={[styles.historyToggleText, { color: theme.textSecondary }]}>변경 이력</Text>
        <Ionicons name={open ? 'chevron-up' : 'chevron-down'} size={16} color={theme.textSecondary} />
      </Pressable>
      {open && <TransactionHistoryList transactionId={transactionId} />}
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
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', paddingVertical: 60 },
  summary: { padding: Spacing.three, gap: Spacing.three },
  grow: { flex: 1, minWidth: 0 },
  summaryCard: { borderWidth: 1, borderRadius: 16, padding: Spacing.three, gap: Spacing.two },
  summaryCardHead: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'flex-start', gap: Spacing.two },
  summaryCardTitle: { fontSize: 20, fontWeight: '700' },
  summaryCardSub: { fontSize: 13, marginTop: 4 },
  summaryCardTags: { flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: 8 },
  summaryTagText: { fontSize: 13 },
  tagPlain: { height: 22, lineHeight: 22, paddingHorizontal: 8, borderRadius: 11, fontSize: 12 },
  stat: { fontSize: 26, fontWeight: '700', letterSpacing: -0.02 },
  summaryRow: { gap: 2 },
  summaryLabel: { fontSize: 13, fontWeight: '600' },
  summaryValue: { fontSize: 16 },
  visibleToText: { fontSize: 13 },
  noticeBox: { borderRadius: Radius.md, padding: Spacing.three, marginTop: Spacing.two },
  noticeText: { fontSize: 14 },
  historySection: { marginTop: Spacing.two },
  historyToggle: { flexDirection: 'row', alignItems: 'center', gap: 4, paddingVertical: Spacing.two },
  historyToggleText: { fontSize: 13, fontWeight: '600' },
});
