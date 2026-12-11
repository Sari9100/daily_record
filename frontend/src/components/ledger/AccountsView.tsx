import { useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { format } from 'date-fns';

import { ChipGroup, type ChipOption } from '@/components/ChipGroup';
import { BottomSheetModal, Button, EmptyState, ListRow, MemberAvatar, TextField } from '@/components/ui';
import { AccountCard } from './AccountCard';
import { ShareSheet } from './ShareSheet';
import { Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { useAccountSpending, useAccounts, useCreateAccount, useDeleteAccount, useUpdateAccount } from '@/api/ledger';
import { useFamilyMembers } from '@/api/schedule';
import { ASSET_TYPE_LABEL, type Account, type AccountOwnerType, type AssetType } from '@/domain/ledger';
import { useAuthStore } from '@/store/auth';
import { confirmAsync } from '@/lib/confirm';

const ASSET_OPTIONS: ChipOption<AssetType>[] = [
  { value: 'BANK', label: '은행' },
  { value: 'SECURITIES', label: '증권' },
  { value: 'CASH', label: '현금' },
];
const OWNER_OPTIONS: ChipOption<AccountOwnerType>[] = [
  { value: 'PERSON', label: '개인' },
  { value: 'FAMILY', label: '가족공용' },
];

/**
 * 계좌 세그먼트 본문(UX-4 §2.2). 묶음별 카드로 보여준다 — 내 계좌 / 공유받은 계좌 / 가족 공용 / 자녀 계좌.
 * 공유 설정은 별도 시트(`ShareSheet`, D9)로 옮겼다 — 이 수정 시트에는 이름·자산 유형과 삭제만 남는다(W8).
 */
export function AccountsView() {
  const theme = useTheme();
  const router = useRouter();
  const breakpoint = useBreakpoint();
  const me = useAuthStore((s) => s.me);
  const accountsQ = useAccounts();
  const familyQ = useFamilyMembers();
  const thisMonth = format(new Date(), 'yyyy-MM');
  const spendingQ = useAccountSpending(thisMonth);
  const createMut = useCreateAccount();
  const updateMut = useUpdateAccount();
  const deleteMut = useDeleteAccount();

  const [open, setOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [name, setName] = useState('');
  const [assetType, setAssetType] = useState<AssetType>('BANK');
  const [ownerType, setOwnerType] = useState<AccountOwnerType>('PERSON');
  const [error, setError] = useState<string | null>(null);
  // id만 들고 있고 Account는 매 렌더 accountsQ.data에서 다시 찾는다(수정 시트의 editing과 같은 방식) —
  // 시트가 열린 동안 grants가 바뀌어도(공유하기·토글·한도 변경) 옛 객체를 들고 있지 않는다(분석 B1).
  const [shareForId, setShareForId] = useState<number | null>(null);

  const members = familyQ.data ?? [];
  const spendingByAccountId = new Map((spendingQ.data ?? []).map((s) => [s.accountId, s.expense]));
  const shareAccount = shareForId != null ? accountsQ.data?.find((a) => a.id === shareForId) ?? null : null;

  const openCreate = (initialOwnerType: AccountOwnerType = 'PERSON') => {
    setEditingId(null);
    setName('');
    setAssetType('BANK');
    setOwnerType(initialOwnerType);
    setError(null);
    setOpen(true);
  };

  const openEdit = (a: Account) => {
    setEditingId(a.id);
    setName(a.name);
    setAssetType(a.assetType as AssetType);
    setOwnerType(a.ownerType as AccountOwnerType);
    setError(null);
    setOpen(true);
  };

  const editing = editingId != null ? accountsQ.data?.find((a) => a.id === editingId) ?? null : null;

  const save = async () => {
    if (!name.trim()) {
      setError('계좌 이름을 입력하세요.');
      return;
    }
    const body = {
      name: name.trim(),
      assetType,
      // 수정 시 소유자는 바꿀 수 없음(서버 422 ACCOUNT_OWNER_IMMUTABLE) — 기존 값 그대로 보낸다.
      ownerType: editing ? (editing.ownerType as AccountOwnerType) : ownerType,
      ownerPersonId: editing ? editing.ownerPersonId : ownerType === 'PERSON' ? (me?.personId ?? null) : null,
      // 공개 범위 입력은 화면에서 뺐다(architecture/25 G7) — 새 계좌는 PRIVATE, 수정은 기존 값 유지.
      visibility: editing ? editing.visibility : ('PRIVATE' as const),
    };
    try {
      if (editingId == null) await createMut.mutateAsync(body);
      else await updateMut.mutateAsync({ id: editingId, body });
      setOpen(false);
    } catch (e) {
      setError(e instanceof Error ? e.message : '저장에 실패했습니다.');
    }
  };

  const remove = async (a: Account) => {
    if (await confirmAsync(`'${a.name}' 계좌를 삭제할까요? (과거 거래 기록은 유지됩니다)`)) {
      await deleteMut.mutateAsync(a.id);
      setOpen(false);
    }
  };

  const saving = createMut.isPending || updateMut.isPending;

  const accounts = accountsQ.data ?? [];
  const myAccounts = accounts.filter((a) => a.relation === 'OWNER');
  const grantedAccounts = accounts.filter((a) => a.relation === 'GRANTEE');
  const familyAccounts = accounts.filter((a) => a.relation === 'FAMILY');
  const isParent = me?.role === 'PARENT';
  const children = members.filter((m) => m.role === 'CHILD');
  const showChildBundle = isParent && children.length > 0;

  const canShare = (a: Account) => a.relation === 'OWNER' && a.ownerType === 'PERSON' && isParent && a.canManage;

  const renderCard = (a: Account) => (
    <AccountCard
      key={a.id}
      account={a}
      members={members}
      spending={spendingByAccountId.get(a.id) ?? 0}
      onShare={canShare(a) ? () => setShareForId(a.id) : undefined}
      onEdit={a.canManage ? () => openEdit(a) : undefined}
    />
  );

  return (
    <View style={styles.flex}>
      {accountsQ.isLoading ? (
        <View style={styles.center}>
          <ActivityIndicator />
        </View>
      ) : (
        <ScrollView contentContainerStyle={styles.scroll}>
          <View style={[styles.center2, breakpoint !== 'mobile' && styles.wideWrap]}>
            <ListRow
              title="카테고리 관리"
              onPress={() => router.push('/categories')}
              trailing={<Ionicons name="chevron-forward" size={18} color={theme.textMuted} />}
            />

            <BundleHead title="내 계좌" actionLabel="＋ 계좌 추가" onAction={() => openCreate('PERSON')} />
            {myAccounts.length === 0 ? (
              <EmptyState text="계좌를 추가해 보세요." />
            ) : (
              <View style={styles.cardGap}>{myAccounts.map(renderCard)}</View>
            )}

            {grantedAccounts.length > 0 && (
              <>
                <BundleHead title="공유받은 계좌" />
                <View style={styles.cardGap}>{grantedAccounts.map(renderCard)}</View>
              </>
            )}

            {familyAccounts.length > 0 && (
              <>
                <BundleHead title="가족 공용" actionLabel={isParent ? '＋' : undefined} onAction={() => openCreate('FAMILY')} />
                <View style={styles.cardGap}>{familyAccounts.map(renderCard)}</View>
              </>
            )}

            {showChildBundle && (
              <>
                <BundleHead title="자녀 계좌 (공개한 자녀만)" />
                <View style={styles.cardGap}>
                  {children.map((child) => {
                    const locked = child.ledgerShared === false;
                    if (locked) {
                      return (
                        <View key={child.personId} style={[styles.lockedRow, { backgroundColor: theme.surface, borderColor: theme.ring }]}>
                          <MemberAvatar personId={child.personId} size="md" />
                          <View style={styles.lockedBody}>
                            <Text style={[styles.lockedName, { color: theme.text }]}>{child.name}</Text>
                            <Text style={[styles.lockedSub, { color: theme.textSecondary }]}>가계부를 공개하지 않았어요</Text>
                          </View>
                          <Text style={[styles.lockedTag, { color: theme.textSecondary }]}>🔒 비공개</Text>
                        </View>
                      );
                    }
                    const childAccounts = accounts.filter(
                      (a) => a.ownerPersonId === child.personId && (a.relation === 'CHILD_VIEW' || a.relation === 'CREATOR'),
                    );
                    return childAccounts.map(renderCard);
                  })}
                </View>
              </>
            )}
          </View>
        </ScrollView>
      )}

      <BottomSheetModal visible={open} onClose={() => setOpen(false)} title={editingId == null ? '계좌 추가' : '계좌 수정'}>
        <TextField label="이름" value={name} onChangeText={setName} placeholder="예) 신한 주거래" />

        <Text style={[styles.label, { color: theme.textSecondary }]}>자산 유형</Text>
        <ChipGroup options={ASSET_OPTIONS} value={assetType} onChange={setAssetType} />

        {editingId == null && (
          <>
            <Text style={[styles.label, { color: theme.textSecondary }]}>소유</Text>
            <ChipGroup options={OWNER_OPTIONS} value={ownerType} onChange={setOwnerType} />
          </>
        )}

        {error && <Text style={{ color: theme.danger, fontSize: 14, marginTop: 4 }}>{error}</Text>}

        <View style={styles.modalActions}>
          <Button label="취소" variant="outline" onPress={() => setOpen(false)} style={styles.flexBtn} />
          <Button label="저장" onPress={save} loading={saving} disabled={saving} style={styles.flexBtn} />
        </View>

        {editingId != null && editing && (
          <Button label="계좌 삭제" variant="danger" onPress={() => remove(editing)} style={styles.deleteBtn} />
        )}
      </BottomSheetModal>

      <ShareSheet account={shareAccount} onClose={() => setShareForId(null)} />
    </View>
  );
}

/** 묶음 머리줄(`.day` 스타일) — 오른쪽에 선택적으로 링크를 둔다. */
function BundleHead({ title, actionLabel, onAction }: { title: string; actionLabel?: string; onAction?: () => void }) {
  const theme = useTheme();
  return (
    <View style={styles.bundleHead}>
      <Text style={[styles.bundleTitle, { color: theme.textSecondary }]}>{title}</Text>
      {actionLabel && onAction && (
        <Pressable onPress={onAction} hitSlop={8}>
          <Text style={[styles.bundleAction, { color: theme.primaryInk }]}>{actionLabel}</Text>
        </Pressable>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center' },
  scroll: { paddingHorizontal: Spacing.three, paddingVertical: Spacing.two, paddingBottom: 96, gap: Spacing.two },
  center2: { gap: Spacing.two },
  wideWrap: { maxWidth: 720, alignSelf: 'center', width: '100%' },
  cardGap: { gap: Spacing.two },
  bundleHead: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', marginTop: Spacing.two },
  bundleTitle: { fontSize: 13, fontWeight: '600' },
  bundleAction: { fontSize: 14, fontWeight: '600' },
  lockedRow: { flexDirection: 'row', alignItems: 'center', gap: Spacing.two, borderWidth: 1, borderRadius: 16, padding: 16 },
  lockedBody: { flex: 1, gap: 2 },
  lockedName: { fontSize: 15, fontWeight: '700' },
  lockedSub: { fontSize: 13 },
  lockedTag: { fontSize: 13 },
  label: { fontSize: 13, fontWeight: '600', marginTop: 6 },
  modalActions: { flexDirection: 'row', gap: 12, marginTop: 14 },
  flexBtn: { flex: 1 },
  deleteBtn: { marginTop: 12 },
});
