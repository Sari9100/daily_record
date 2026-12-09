import { useEffect, useMemo, useRef, useState } from 'react';
import { KeyboardAvoidingView, Platform, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { AxiosError } from 'axios';
import { useQueryClient } from '@tanstack/react-query';
import { Ionicons } from '@expo/vector-icons';

import { Banner, Button, SegmentedControl, type SegmentOption } from '@/components/ui';
import { AccountPicker } from './AccountPicker';
import { AmountInput } from './AmountInput';
import { CategoryGrid } from './CategoryGrid';
import { DatePill } from './DatePill';
import { VisibilitySelector } from './VisibilitySelector';
import { Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { useRecentLedger } from '@/hooks/use-recent-ledger';
import { useAccounts, useCreateTransaction, useDeleteTransaction, useUpdateTransaction } from '@/api/ledger';
import { useFamilyMembers } from '@/api/schedule';
import { useSettings } from '@/api/settings';
import { useTags } from '@/api/tag';
import { useAuthStore } from '@/store/auth';
import { useToastStore } from '@/store/toast';
import { confirmAsync } from '@/lib/confirm';
import { today } from '@/lib/occurredAt';
import { setLastQuickAdd } from '@/lib/prefs';
import { visibleTo } from '@/lib/visibleTo';
import type { Transaction, TransactionCreate, TransactionType } from '@/domain/ledger';
import type { Visibility } from '@/domain/types';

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
}: {
  mode: 'create' | 'edit';
  initial?: TransactionInitial;
  onSaved: (tx: Transaction) => void;
  onDelete?: () => void;
  /** D-2(UX-3 §4): 있고 모바일이면 유형 세그먼트 줄에 ✕를 그린다(모바일 시트는 자체 머리줄이 없을 수 있어서). */
  onClose?: () => void;
}) {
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

  const members = familyQ.data ?? [];
  const myShareLedgerWithParents = settingsQ.data?.shareLedgerWithParents ?? false;

  const visibleToResult = useMemo(() => {
    if (!me) return { label: '나', reasons: [] as string[] };
    return visibleTo({
      me: { personId: me.personId, name: me.name, role: me.role },
      members: members.map((m) => ({ personId: m.personId, name: m.name, role: m.role })),
      visibility,
      accounts: selectedAccounts.map((a) => ({ ownerPersonId: a.ownerPersonId, relation: a.relation })),
      myShareLedgerWithParents,
    });
  }, [me, members, visibility, selectedAccounts, myShareLedgerWithParents]);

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

  const buildBody = (): TransactionCreate => ({
    transactionType: type,
    amount: amount ? Number(amount) : 0,
    currency: 'KRW',
    sourceAccountId: type === 'INCOME' ? null : sourceId,
    targetAccountId: type === 'EXPENSE' ? null : targetId,
    categoryId: type === 'TRANSFER' ? null : categoryId,
    visibility,
    occurredAt,
    memo: memo.trim() ? memo.trim() : null,
    collectionId,
    tagIds: selectedTagIds,
  });

  const notifyUndoableCreate = (tx: Transaction) => {
    setLastQuickAdd('EXPENSE'); // 유형이 수입·이체여도 '지출' 타일로 기억한다(18번 §3.8, 문자 그대로).
    showToast({
      message: '저장했어요',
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
    setFormError(null);
    const body = buildBody();
    try {
      if (mode === 'create') {
        const tx = await createMut.mutateAsync(body);
        notifyUndoableCreate(tx);
        onSaved(tx);
      } else {
        const tx = await updateMut.mutateAsync(body);
        showToast({ message: '수정했어요' });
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
        <View style={styles.segRow}>
          {onClose && isMobile && (
            <Pressable onPress={onClose} hitSlop={8} accessibilityRole="button" accessibilityLabel="닫기">
              <Ionicons name="close" size={22} color={theme.text} />
            </Pressable>
          )}
          <View style={styles.segTrack}>
            <SegmentedControl options={TYPE_OPTIONS} value={type} onChange={changeType} />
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
        />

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
        />

        <View style={styles.visibleToRow}>
          <Ionicons name="eye-outline" size={14} color={theme.textSecondary} style={styles.visibleToIcon} />
          <Text style={[styles.visibleToText, { color: theme.textSecondary }]}>볼 수 있는 사람: {visibleToResult.label}</Text>
        </View>

        <View style={styles.actions}>
          {mode === 'create' && (
            <Button label="저장하고 하나 더" variant="outline" onPress={saveAndAddMore} disabled={pending} style={styles.flexBtn} />
          )}
          <Button label={mode === 'create' ? '저장' : '수정'} onPress={submit} loading={pending} disabled={pending} style={styles.flexBtn} />
        </View>

        {mode === 'edit' && onDelete && (
          <Button label="삭제" variant="danger" onPress={handleDelete} disabled={deleteMut.isPending} />
        )}
      </ScrollView>
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  container: { padding: Spacing.three, gap: Spacing.three },
  segRow: { flexDirection: 'row', justifyContent: 'center', alignItems: 'center', gap: Spacing.two },
  segTrack: { width: 220 },
  closeSpacer: { width: 40 },
  errorText: { fontSize: 14, flex: 1 },
  visibleToRow: { flexDirection: 'row', gap: 6, alignItems: 'flex-start' },
  visibleToIcon: { marginTop: 1 },
  visibleToText: { fontSize: 12 },
  actions: { flexDirection: 'row', gap: Spacing.two },
  flexBtn: { flex: 1 },
});
