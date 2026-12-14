import { type ReactNode, useEffect, useMemo, useRef, useState } from 'react';
import { KeyboardAvoidingView, Platform, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { AxiosError } from 'axios';
import { useQueryClient } from '@tanstack/react-query';
import { Ionicons } from '@expo/vector-icons';
import { format, parseISO } from 'date-fns';

import { Banner, Button, Card, MemberAvatar, SegmentedControl, Toggle, type SegmentOption } from '@/components/ui';
import { AccountPicker } from './AccountPicker';
import { AmountInput } from './AmountInput';
import { CategoryGrid } from './CategoryGrid';
import { DatePill } from './DatePill';
import { LimitMeter, limitPct as calcLimitPct } from './LimitMeter';
import { VisibilitySelector } from './VisibilitySelector';
import { Radius, Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { useRecentLedger } from '@/hooks/use-recent-ledger';
import { useAccountLimits, useAccounts, useCreateTransaction, useDeleteTransaction, useUpdateTransaction } from '@/api/ledger';
import { useFamilyMembers } from '@/api/schedule';
import { useSettings } from '@/api/settings';
import { useTags } from '@/api/tag';
import { useAuthStore } from '@/store/auth';
import { useToastStore } from '@/store/toast';
import { confirmAsync } from '@/lib/confirm';
import { formatWon } from '@/lib/amount';
import { subjectJosa } from '@/lib/josa';
import { today } from '@/lib/occurredAt';
import { setLastQuickAdd } from '@/lib/prefs';
import { visibleTo } from '@/lib/visibleTo';
import type { Transaction, TransactionCreate, TransactionType } from '@/domain/ledger';
import type { FamilyRole, Visibility } from '@/domain/types';

/** [S7 §2.2-3] 저장 뒤 토스트에 붙는 한도 경고 문구. 서버 응답(warnings)이 기준이다. */
function warningSuffix(tx: Transaction): string {
  const w = tx.warnings?.[0];
  if (!w) return '';
  if (w.code === 'LIMIT_EXCEEDED') return ` · 이번 달 한도를 ${formatWon(-w.remaining)}원 넘었어요`;
  const pct = w.limit > 0 ? Math.round((w.used / w.limit) * 100) : 0;
  return ` · 이번 달 한도의 ${pct}%를 썼어요`;
}

const TYPE_OPTIONS: SegmentOption<TransactionType>[] = [
  { value: 'EXPENSE', label: '지출' },
  { value: 'INCOME', label: '수입' },
  { value: 'TRANSFER', label: '이체' },
];

/** 구 거래입력폼이 썼던 초기값 모양을 그대로 유지 + edit에 필요한 `id`만 추가(§11). */
export type TransactionInitial = {
  id?: number;
  type?: TransactionType;
  amount?: string;
  sourceId?: number | null;
  targetId?: number | null;
  categoryId?: number | null;
  visibility?: Visibility;
  memo?: string;
  occurredAt?: string;
  collectionId?: number | null;
  tags?: string[];
  /** [UX-4 §2.4, O5] 공유받은 사람에게도 보이기 — 수정 폼은 거래의 저장된 값을 넣는다. */
  visibleToGrantees?: boolean;
  /** [problems/32 B2] 대상 인물 — 폼엔 입력 UI가 없지만(텔레그램 등 다른 경로로만 채워짐), 수정 저장
   * 때마다 그대로 돌려보내야 한다. 안 보내면(또는 null로 보내면) 매번 지워진다(기존 결함) + 소유자
   * 수정은 잠긴 필드라 저장값과 다르면 422. */
  subjectPersonId?: number | null;
};

/**
 * 빠른 지출 입력(UX-2). 구 거래입력폼을 대체 — 새 거래/편집 모두 이 컴포넌트 하나를 쓴다.
 * 컨테이너(모바일 하단 시트 vs 그 외 SidePanel)는 라우트 파일이 맡는다. 이 컴포넌트는 폼 내용만 그린다.
 */
export function TransactionEntry({
  mode,
  initial,
  onSaved,
  onDelete,
  onClose,
  ownerEdit,
  children,
}: {
  mode: 'create' | 'edit';
  initial?: TransactionInitial;
  onSaved: (tx: Transaction) => void;
  onDelete?: () => void;
  /** D-2(UX-3 §4): 있고 모바일이면 유형 세그먼트 줄에 ✕를 그린다(모바일 시트는 자체 머리줄이 없을 수 있어서). */
  onClose?: () => void;
  /**
   * [S6 H19, UX-7 U9·U10·U11] 계좌 소유자가 작성자의 거래를 수정할 때만 넘긴다 — 유형·계좌·공개 범위·
   * 공유받은 사람에게 보이기는 서버가 422(OWNER_EDIT_RESTRICTED)로 막으므로, 여기서도 해당 조작을
   * `locked` prop으로 잠근다(안 넘기면 기존과 100% 동일). `authorPersonId`·`authorRole`·
   * `authorLedgerShared`는 "볼 수 있는 사람"을 작성자 기준으로 계산하는 데만 쓴다(U9) — 작성자 본인이
   * 수정할 때는 이 prop 자체가 없으므로 자연히 `me` 기준으로 계산된다.
   */
  ownerEdit?: {
    authorName: string;
    authorPersonId: number;
    authorRole: FamilyRole;
    authorLedgerShared: boolean;
  };
  /** [S6 H14] 거래 상세의 접힌 [변경 이력 ▸](`TransactionHistoryList`) — edit 모드에서만 호출부가 넘긴다. */
  children?: ReactNode;
}) {
  const locked = !!ownerEdit;
  const theme = useTheme();
  const isMobile = useBreakpoint() === 'mobile';
  const qc = useQueryClient();
  const me = useAuthStore((s) => s.me);
  const showToast = useToastStore((s) => s.showToast);

  const [type, setType] = useState<TransactionType>(initial?.type ?? 'EXPENSE');
  const [amount, setAmount] = useState(initial?.amount ?? '');
  const [sourceId, setSourceId] = useState<number | null>(initial?.sourceId ?? null);
  const [targetId, setTargetId] = useState<number | null>(initial?.targetId ?? null);
  const [categoryId, setCategoryId] = useState<number | null>(initial?.categoryId ?? null);
  const [visibility, setVisibility] = useState<Visibility>(initial?.visibility ?? 'PRIVATE');
  const [memo, setMemo] = useState(initial?.memo ?? '');
  const [collectionId, setCollectionId] = useState<number | null>(initial?.collectionId ?? null);
  const [selectedTagIds, setSelectedTagIds] = useState<number[]>([]);
  const [tagsInitialized, setTagsInitialized] = useState(false);
  const [occurredAt, setOccurredAt] = useState(() => initial?.occurredAt ?? today());
  const [formError, setFormError] = useState<string | null>(null);
  const [visibleToGrantees, setVisibleToGrantees] = useState(initial?.visibleToGrantees ?? false);

  // 유형/공개범위가 "사용자 조작"으로 바뀐 적이 있는지 — 자동 보정(계좌 클리어·가족 모두 기본값)을 한 번만 허용하는 가드.
  const [typeTouched, setTypeTouched] = useState(false);
  const [visibilityTouched, setVisibilityTouched] = useState(false);
  const autoSelectedRef = useRef(false);

  const accountsQ = useAccounts();
  const familyQ = useFamilyMembers();
  const settingsQ = useSettings();
  const tagsQ = useTags();
  const { rankAccounts } = useRecentLedger();

  const createMut = useCreateTransaction();
  const updateMut = useUpdateTransaction(initial?.id ?? -1);
  const deleteMut = useDeleteTransaction();
  const pending = mode === 'create' ? createMut.isPending : updateMut.isPending;

  // 편집 시 initial.tags(이름 배열)를 태그 목록 로드 후 id로 매칭해 한 번만 초기 선택(S1 패턴 유지).
  const initialTagIds = useMemo(() => {
    if (!initial?.tags || !tagsQ.data) return [];
    const byName = new Map(tagsQ.data.map((t) => [t.name, t.id]));
    return initial.tags.map((name) => byName.get(name)).filter((id): id is number => id != null);
  }, [initial?.tags, tagsQ.data]);

  useEffect(() => {
    if (!tagsInitialized && tagsQ.data) {
      setSelectedTagIds(initialTagIds);
      setTagsInitialized(true);
    }
  }, [tagsInitialized, tagsQ.data, initialTagIds]);

  // 유형 변경(사용자 조작) → 카테고리/반대쪽 계좌 클리어(S1 패턴 유지).
  useEffect(() => {
    if (!typeTouched) return;
    setCategoryId(null);
    if (type === 'EXPENSE') setTargetId(null);
    if (type === 'INCOME') setSourceId(null);
  }, [type, typeTouched]);

  // 신규 입력 최초 1회: 최근 1순위이면서 사용 가능한 계좌를 기본 선택(§3.4). 없으면 미선택.
  useEffect(() => {
    if (mode !== 'create' || autoSelectedRef.current) return;
    const accounts = accountsQ.data;
    if (!accounts || accounts.length === 0) return;
    autoSelectedRef.current = true;
    if ((type === 'EXPENSE' || type === 'TRANSFER') && sourceId == null) {
      const role = type === 'TRANSFER' ? 'transfer-source' : 'expense-source';
      const usableKey = type === 'TRANSFER' ? 'transferSource' : 'expense';
      const pick = rankAccounts(accounts, role).find((a) => a.usable[usableKey].ok);
      if (pick) setSourceId(pick.id);
    }
    if ((type === 'INCOME' || type === 'TRANSFER') && targetId == null) {
      const role = type === 'TRANSFER' ? 'transfer-target' : 'income-target';
      const usableKey = type === 'TRANSFER' ? 'transferTarget' : 'income';
      const pick = rankAccounts(accounts, role).find((a) => a.usable[usableKey].ok);
      if (pick) setTargetId(pick.id);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [accountsQ.data]);

  const selectedAccounts = useMemo(
    () => (accountsQ.data ?? []).filter((a) => a.id === sourceId || a.id === targetId),
    [accountsQ.data, sourceId, targetId],
  );
  const allFamilyAccounts = selectedAccounts.length > 0 && selectedAccounts.every((a) => a.relation === 'FAMILY');
  const members = familyQ.data ?? [];

  // [S7 §2.2] 한도 상자 — 지출이고 고른 출금 계좌가 공유받은 계좌일 때만.
  const sourceAccount = accountsQ.data?.find((a) => a.id === sourceId);
  const showLimitBox = type === 'EXPENSE' && sourceAccount?.relation === 'GRANTEE';
  const ownerName = members.find((m) => m.personId === sourceAccount?.ownerPersonId)?.name ?? '소유자';
  const limit = showLimitBox ? sourceAccount?.myGrant?.monthlyLimit ?? null : null;
  const limitMonth = format(parseISO(occurredAt), 'yyyy-MM');
  const limitsAccountId = showLimitBox && limit != null && sourceId != null ? sourceId : null;
  const limitsQ = useAccountLimits(limitsAccountId, limitMonth);
  const myUsage = limitsQ.data?.find((g) => g.personId === me?.personId);
  // 수정 모드이고 원래 거래가 같은 계좌·EXPENSE·같은 달이면, 그 금액은 used 에 이미 들어있으므로 빼고 새 금액을 더한다.
  const originalSameContext =
    mode === 'edit' &&
    initial?.type === 'EXPENSE' &&
    initial?.sourceId === sourceId &&
    initial?.occurredAt != null &&
    format(parseISO(initial.occurredAt), 'yyyy-MM') === limitMonth;
  const originalAmount = originalSameContext ? Number(initial?.amount ?? 0) : 0;
  const enteredAmount = amount ? Number(amount) : 0;
  const expected = (myUsage?.used ?? 0) - originalAmount + enteredAmount;
  const limitPct = limit != null ? calcLimitPct(expected, limit) ?? 0 : 0;
  const overLimit = limit != null && expected > limit;

  // [UX-4 §2.4, O5] 공유받은 사람에게도 보이기 — 부모가 본인 PERSON 계좌에서 쓴 EXPENSE/TRANSFER·나만 보기일 때만.
  const eligibleVisibleToGrantees =
    me?.role === 'PARENT' &&
    (type === 'EXPENSE' || type === 'TRANSFER') &&
    sourceAccount?.relation === 'OWNER' &&
    sourceAccount?.ownerType === 'PERSON' &&
    visibility === 'PRIVATE';
  const viewAllGrantees = sourceAccount?.grants?.filter((g) => g.canViewAll) ?? [];
  const showVisibleToGranteesToggle = eligibleVisibleToGrantees && viewAllGrantees.length > 0;
  const granteeNames = viewAllGrantees
    .map((g) => members.find((m) => m.personId === g.personId)?.name)
    .filter((n): n is string => !!n)
    .join(', ');

  // 선택된 계좌가 전부 가족 공용일 때만 공개 범위 기본값이 '가족 모두'로 바뀐다(§3.6 — 일부만 공용이면
  // VisibilitySelector가 그 선택지를 자녀에게 보여주지 않으므로, 일부만으로 자동 전환하면 선택 불가능한
  // 값이 되어 저장 시 서버가 VISIBILITY_NOT_ALLOWED로 거부한다). 사용자가 직접 바꾼 뒤에는 자동 변경하지 않는다.
  useEffect(() => {
    if (visibilityTouched) return;
    if (allFamilyAccounts && visibility !== 'FAMILY') setVisibility('FAMILY');
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [allFamilyAccounts]);

  const changeType = (t: TransactionType) => {
    setTypeTouched(true);
    setType(t);
  };

  const changeVisibility = (v: Visibility) => {
    setVisibilityTouched(true);
    setVisibility(v);
  };

  // [UX-7 U9] 소유자 수정이면 "쓴 사람" 기준 — ownerEdit가 없으면(작성자 본인 수정·신규 입력) 기존처럼 me 기준.
  const myShareLedgerWithParents = ownerEdit ? ownerEdit.authorLedgerShared : settingsQ.data?.shareLedgerWithParents ?? false;
  const authorBasis = ownerEdit
    ? { personId: ownerEdit.authorPersonId, name: ownerEdit.authorName, role: ownerEdit.authorRole }
    : undefined;

  const visibleToResult = useMemo(() => {
    if (!me) return { label: '나', reasons: [] as string[], people: [] as { personId: number | null; text: string }[] };
    return visibleTo({
      me: { personId: me.personId, name: me.name, role: me.role },
      author: authorBasis,
      members: members.map((m) => ({ personId: m.personId, name: m.name, role: m.role })),
      visibility,
      accounts: selectedAccounts.map((a) => ({ ownerPersonId: a.ownerPersonId, relation: a.relation })),
      myShareLedgerWithParents,
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [me, members, visibility, selectedAccounts, myShareLedgerWithParents, ownerEdit]);

  const validate = (): string | null => {
    const value = amount ? Number(amount) : 0;
    if (!amount || value <= 0) return '금액을 올바르게 입력하세요.';
    if (type === 'EXPENSE' && sourceId == null) return '결제 계좌를 선택하세요.';
    if (type === 'INCOME' && targetId == null) return '입금 계좌를 선택하세요.';
    if (type === 'TRANSFER') {
      if (sourceId == null || targetId == null) return '출금·입금 계좌를 모두 선택하세요.';
      if (sourceId === targetId) return '이체는 출금·입금 계좌가 달라야 합니다.';
    }
    return null;
  };

  // [problems/32 B2] 소유자 수정(locked)은 잠긴 6필드(유형·출금·입금·공개범위·공유토글·대상인물)를
  // 폼 상태가 아니라 initial(저장된 값) 그대로 보낸다 — 화면은 no-op 콜백으로 잠겨 있어 폼 상태도 보통
  // 같지만, eligibleVisibleToGrantees처럼 "지금 보는 사람" 기준으로 계산되는 값은 소유자 쪽에서 false로
  // 어긋날 수 있어 서버가 422(OWNER_EDIT_RESTRICTED)로 막는다 — initial을 신뢰 소스로 삼아 피한다.
  const buildBody = (): TransactionCreate => ({
    transactionType: locked ? (initial?.type ?? type) : type,
    amount: amount ? Number(amount) : 0,
    currency: 'KRW',
    sourceAccountId: locked ? (initial?.sourceId ?? null) : (type === 'INCOME' ? null : sourceId),
    targetAccountId: locked ? (initial?.targetId ?? null) : (type === 'EXPENSE' ? null : targetId),
    categoryId: type === 'TRANSFER' ? null : categoryId,
    visibility: locked ? (initial?.visibility ?? visibility) : visibility,
    occurredAt,
    memo: memo.trim() ? memo.trim() : null,
    collectionId,
    tagIds: selectedTagIds,
    // 대상 인물은 이 폼에 입력 UI가 없다(텔레그램 등 다른 경로로만 채워짐) — 항상 initial 그대로
    // 돌려보낸다. 안 그러면 작성자 본인의 일반 수정마다 조용히 null로 지워진다(기존 결함, 이번에 같이 고침).
    subjectPersonId: initial?.subjectPersonId ?? null,
    // [UX-4 W5] eligible이면 토글 상태(숨겨져 있어도 원래 값)를, 아니면 항상 false — 필드를 안 보내면
    // 서버가 null로 보지 않고 수정마다 false로 되돌리므로(O5) 매번 명시해서 보낸다.
    visibleToGrantees: locked ? (initial?.visibleToGrantees ?? false) : (eligibleVisibleToGrantees ? visibleToGrantees : false),
  });

  /** [S7 §2.2-2] 예상이 한도를 넘으면 저장 전에 한 번 더 확인한다. Z3: 알림 문장 없음. 취소하면 false. */
  const confirmOverLimitIfNeeded = async (): Promise<boolean> => {
    if (limit == null || !overLimit) return true;
    const over = expected - limit;
    return confirmAsync(`이번 달 한도를 넘어요\n한도를 ${formatWon(over)}원 넘어요. 그래도 저장할까요?`, '저장');
  };

  const notifyUndoableCreate = (tx: Transaction) => {
    setLastQuickAdd('EXPENSE'); // 유형이 수입·이체여도 '지출' 타일로 기억한다(18번 §3.8, 문자 그대로).
    showToast({
      message: `저장했어요${warningSuffix(tx)}`,
      actionLabel: '실행 취소',
      onAction: async () => {
        try {
          await deleteMut.mutateAsync(tx.id);
          showToast({ message: '취소했어요' });
        } catch {
          showToast({ message: '취소에 실패했어요' });
        }
      },
    });
  };

  // 422는 폼 위 배너 + (ACCOUNT_NOT_USABLE이면) 계좌 재조회, 그 외(네트워크·5xx)는 입력 유지 + 토스트 재시도.
  const handleSubmitError = (e: unknown, retry: () => void) => {
    const status = e instanceof AxiosError ? e.response?.status : undefined;
    if (status === 422) {
      const reason = (e as AxiosError & { reason?: string }).reason;
      setFormError(e instanceof Error ? e.message : '저장에 실패했습니다.');
      if (reason === 'ACCOUNT_NOT_USABLE') {
        qc.invalidateQueries({ queryKey: ['accounts'] });
      }
      return;
    }
    showToast({
      message: '저장하지 못했어요 · 다시 시도',
      actionLabel: '다시 시도',
      onAction: retry,
    });
  };

  const submit = async () => {
    const err = validate();
    if (err) {
      setFormError(err);
      return;
    }
    if (!(await confirmOverLimitIfNeeded())) return;
    setFormError(null);
    const body = buildBody();
    try {
      if (mode === 'create') {
        const tx = await createMut.mutateAsync(body);
        notifyUndoableCreate(tx);
        onSaved(tx);
      } else {
        const tx = await updateMut.mutateAsync(body);
        showToast({ message: `수정했어요${warningSuffix(tx)}` });
        onSaved(tx);
      }
    } catch (e) {
      handleSubmitError(e, submit);
    }
  };

  const saveAndAddMore = async () => {
    const err = validate();
    if (err) {
      setFormError(err);
      return;
    }
    if (!(await confirmOverLimitIfNeeded())) return;
    setFormError(null);
    const body = buildBody();
    try {
      const tx = await createMut.mutateAsync(body);
      notifyUndoableCreate(tx);
      setAmount('');
    } catch (e) {
      handleSubmitError(e, saveAndAddMore);
    }
  };

  const handleDelete = async () => {
    if (!onDelete) return;
    if (await confirmAsync('이 거래를 삭제할까요?')) {
      onDelete();
    }
  };

  if (!me) return null;

  return (
    <KeyboardAvoidingView style={[styles.flex, { backgroundColor: theme.surface }]} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
      <ScrollView contentContainerStyle={styles.container} keyboardShouldPersistTaps="handled">
        {ownerEdit && (
          // [UX-7 U10·U15] 목업 배너 — ✎ + 첫 문장 보통 + 둘째 문장(이력·알림) 굵게. "가/이"는 subjectJosa.
          <Banner variant="info">
            <Text style={styles.bannerIcon}>✎</Text>
            <Text style={[styles.ownerEditText, { color: theme.text }]}>
              {ownerEdit.authorName}
              {subjectJosa(ownerEdit.authorName)} 쓴 거래를 수정하는 중이에요.{' '}
              <Text style={styles.bold}>
                변경 이력이 남고 {ownerEdit.authorName}에게 알림이 가요.
              </Text>
            </Text>
          </Banner>
        )}

        <View style={styles.segRow}>
          {onClose && isMobile && (
            <Pressable onPress={onClose} hitSlop={8} accessibilityRole="button" accessibilityLabel="닫기">
              <Ionicons name="close" size={22} color={theme.text} />
            </Pressable>
          )}
          <View style={styles.segTrack}>
            <SegmentedControl options={TYPE_OPTIONS} value={type} onChange={changeType} locked={locked} />
          </View>
          {onClose && isMobile && <View style={styles.closeSpacer} />}
        </View>

        {formError && (
          <View accessibilityRole="alert">
            <Banner variant="crit">
              <Ionicons name="alert-circle-outline" size={18} color={theme.dangerInk} />
              <Text style={[styles.errorText, { color: theme.dangerInk }]}>{formError}</Text>
            </Banner>
          </View>
        )}

        <AmountInput value={amount} onChange={setAmount} type={type} initialPadOpen={mode === 'create'} />

        <DatePill value={occurredAt} onChange={setOccurredAt} />

        <AccountPicker
          type={type}
          sourceId={sourceId}
          targetId={targetId}
          onSourceChange={setSourceId}
          onTargetChange={setTargetId}
          keepSourceId={mode === 'edit' ? initial?.sourceId ?? null : null}
          keepTargetId={mode === 'edit' ? initial?.targetId ?? null : null}
          mePersonId={me.personId}
          locked={locked}
        />

        {showLimitBox && (
          <View style={[styles.limitBox, { backgroundColor: theme.surfaceMuted }]}>
            <Text style={[styles.limitLine, { color: theme.textSecondary }]}>
              {ownerName} 계좌에서 나가요. {ownerName}의 가계부와 통계에 표시돼요.
            </Text>
            {limit != null && (
              <>
                <View style={styles.limitRow}>
                  <Text style={[styles.limitLabel, { color: theme.textSecondary }]}>이번 달 한도 (이번 입력 포함)</Text>
                  <Text style={[styles.limitValue, { color: overLimit ? theme.danger : theme.text }]}>
                    {overLimit ? '⚠ ' : ''}
                    {formatWon(expected)} / {formatWon(limit)}원 ({limitPct}%)
                  </Text>
                </View>
                <LimitMeter used={expected} limit={limit} />
              </>
            )}
          </View>
        )}

        {type !== 'TRANSFER' && (
          <CategoryGrid type={type === 'INCOME' ? 'INCOME' : 'EXPENSE'} value={categoryId} onChange={setCategoryId} />
        )}

        <VisibilitySelector
          role={me.role}
          visibility={visibility}
          onChange={changeVisibility}
          allFamilyAccounts={allFamilyAccounts}
          memo={memo}
          onMemoChange={setMemo}
          collectionId={collectionId}
          onCollectionChange={setCollectionId}
          tagIds={selectedTagIds}
          onTagIdsChange={setSelectedTagIds}
          defaultExpanded={mode === 'edit'}
          locked={locked}
        />

        {locked && (
          <View style={styles.noteLine}>
            <Text style={[styles.noteLineText, { color: theme.textSecondary }]}>
              🔒 유형·계좌·공개 범위는 쓴 사람({ownerEdit?.authorName})만 바꿀 수 있어요.
            </Text>
          </View>
        )}

        {/* [UX-4 §2.4, A4] VisibilitySelector는 수정 대상이 아니라서(§3 허용 파일 밖) 바로 다음에 둔다. */}
        {showVisibleToGranteesToggle && (
          <View style={[styles.visibleGranteesBox, { backgroundColor: theme.surfaceMuted }]}>
            <View style={styles.visibleGranteesRow}>
              <View style={styles.flexShrink}>
                <Text style={[styles.visibleGranteesTitle, { color: theme.text }]}>공유받은 사람에게도 보이기</Text>
                <Text style={[styles.visibleGranteesDesc, { color: theme.textSecondary }]}>
                  꺼 두면 {granteeNames}에게는 날짜와 🔒 비공개만 보여요.
                </Text>
              </View>
              <Toggle
                value={visibleToGrantees}
                onValueChange={setVisibleToGrantees}
                disabled={locked}
                accessibilityLabel="공유받은 사람에게도 보이기"
              />
            </View>
            <Text style={[styles.visibleGranteesHint, { color: theme.textSecondary }]}>
              &apos;내역 전체 보기&apos;가 켜진 사람에게만 적용돼요. 이 거래만 켜고 끌 수 있어요.
            </Text>
          </View>
        )}

        {/* [UX-7 U10] 입력 화면(create)은 모양 그대로 한 줄, edit은 목업 D2의 아바타 카드로 바뀐다. */}
        {mode === 'edit' ? (
          <Card title="볼 수 있는 사람">
            <View style={styles.peopleRow}>
              <View style={styles.avatarsRow}>
                {visibleToResult.people
                  .filter((p) => p.personId != null)
                  .map((p) => (
                    <MemberAvatar key={p.personId} personId={p.personId as number} size="sm" />
                  ))}
              </View>
              <Text style={[styles.peopleText, { color: theme.textSecondary }]}>
                {visibleToResult.people.map((p) => p.text).join(' · ')}
                {showVisibleToGranteesToggle && visibleToGrantees && granteeNames ? ` · ${granteeNames}` : ''}
              </Text>
            </View>
          </Card>
        ) : (
          <View style={styles.visibleToRow}>
            <Ionicons name="eye-outline" size={14} color={theme.textSecondary} style={styles.visibleToIcon} />
            <Text style={[styles.visibleToText, { color: theme.textSecondary }]}>
              볼 수 있는 사람: {visibleToResult.label}
              {showVisibleToGranteesToggle && visibleToGrantees && granteeNames ? ` · ${granteeNames}` : ''}
            </Text>
          </View>
        )}

        {/* [UX-7 §2] 변경 내역 카드(children, edit 모드에서만 호출부가 넘긴다) — 버튼 줄 위. */}
        {children}

        <View style={styles.actions}>
          {mode === 'create' && (
            <Button label="저장하고 하나 더" variant="outline" onPress={saveAndAddMore} disabled={pending} style={styles.flexBtn} />
          )}
          {mode === 'edit' && onDelete && (
            <Button label="삭제" variant="danger" onPress={handleDelete} disabled={deleteMut.isPending} style={styles.flexBtn} />
          )}
          <Button label="저장" onPress={submit} loading={pending} disabled={pending} style={styles.flexBtn} />
        </View>
      </ScrollView>
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  container: { padding: Spacing.three, gap: Spacing.three },
  bannerIcon: { fontSize: 16 },
  ownerEditText: { fontSize: 13, lineHeight: 18, flex: 1 },
  bold: { fontWeight: '700' },
  segRow: { flexDirection: 'row', justifyContent: 'center', alignItems: 'center', gap: Spacing.two },
  segTrack: { width: 220 },
  closeSpacer: { width: 40 },
  errorText: { fontSize: 14, flex: 1 },
  noteLine: { marginTop: -Spacing.two },
  noteLineText: { fontSize: 12 },
  visibleToRow: { flexDirection: 'row', gap: 6, alignItems: 'flex-start' },
  visibleToIcon: { marginTop: 1 },
  visibleToText: { fontSize: 12 },
  peopleRow: { gap: 8 },
  avatarsRow: { flexDirection: 'row', gap: 4 },
  peopleText: { fontSize: 13 },
  actions: { flexDirection: 'row', gap: Spacing.two },
  flexBtn: { flex: 1 },
  limitBox: { borderRadius: Radius.lg, padding: Spacing.three, gap: Spacing.two },
  limitLine: { fontSize: 13 },
  limitRow: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'flex-start', gap: Spacing.two },
  limitLabel: { fontSize: 12 },
  limitValue: { fontSize: 12, fontWeight: '700' },
  visibleGranteesBox: { borderRadius: Radius.lg, padding: Spacing.three, gap: 8 },
  visibleGranteesRow: { flexDirection: 'row', alignItems: 'flex-start', gap: Spacing.two },
  flexShrink: { flex: 1 },
  visibleGranteesTitle: { fontSize: 15, fontWeight: '600' },
  visibleGranteesDesc: { fontSize: 13, marginTop: 2 },
  visibleGranteesHint: { fontSize: 12 },
});
