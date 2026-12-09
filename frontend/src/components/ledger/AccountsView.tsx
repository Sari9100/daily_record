import { useState } from 'react';
import { ActivityIndicator, FlatList, Pressable, StyleSheet, Text, View } from 'react-native';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { format } from 'date-fns';

import { ChipGroup, type ChipOption } from '@/components/ChipGroup';
import { Banner, BottomSheetModal, Button, Chip, EmptyState, ListRow, TextField, Toggle } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import {
  useAccountLimits,
  useAccounts,
  useCreateAccount,
  useDeleteAccount,
  useSetAccountGrant,
  useUpdateAccount,
} from '@/api/ledger';
import { useFamilyMembers } from '@/api/schedule';
import { ASSET_TYPE_LABEL, type Account, type AccountOwnerType, type AssetType } from '@/domain/ledger';
import { useAuthStore } from '@/store/auth';
import { confirmAsync } from '@/lib/confirm';
import { formatWon } from '@/lib/amount';

const ASSET_OPTIONS: ChipOption<AssetType>[] = [
  { value: 'BANK', label: '은행' },
  { value: 'SECURITIES', label: '증권' },
  { value: 'CASH', label: '현금' },
];
const OWNER_OPTIONS: ChipOption<AccountOwnerType>[] = [
  { value: 'PERSON', label: '개인' },
  { value: 'FAMILY', label: '가족공용' },
];

/** [S7, architecture/28 Z4] 월 한도 칩 — 값이 이 중에 없으면 "{N}원" 칩을 하나 더 보여 준다. */
const LIMIT_PRESETS: { value: number | null; label: string }[] = [
  { value: 100_000, label: '10만' },
  { value: 200_000, label: '20만' },
  { value: 300_000, label: '30만' },
  { value: 500_000, label: '50만' },
  { value: null, label: '한도 없음' },
];

/** [S7 §2.2·§2.3] 한도 막대 색 — 80% 미만 primary, 80~100% warn, 초과 danger. */
function meterColor(pct: number, theme: ReturnType<typeof useTheme>): string {
  if (pct > 100) return theme.danger;
  if (pct >= 80) return theme.warn;
  return theme.primary;
}

/**
 * 계좌 세그먼트 본문(UX-3 §2.5). `app/accounts.tsx`에서 그대로 옮겼다 — 로직·모양은 바꾸지 않는다(UX-4 몫).
 * 맨 위 "카테고리 관리" 줄과 "＋ 계좌 추가" 버튼만 새로 추가한다(가계부 탭 전역 ＋ 와 겹치는 FAB을 뺀 자리).
 */
export function AccountsView() {
  const theme = useTheme();
  const router = useRouter();
  const me = useAuthStore((s) => s.me);
  const accountsQ = useAccounts();
  const familyQ = useFamilyMembers();
  const createMut = useCreateAccount();
  const updateMut = useUpdateAccount();
  const deleteMut = useDeleteAccount();
  const grantMut = useSetAccountGrant();
  const thisMonth = format(new Date(), 'yyyy-MM');

  const [open, setOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [name, setName] = useState('');
  const [assetType, setAssetType] = useState<AssetType>('BANK');
  const [ownerType, setOwnerType] = useState<AccountOwnerType>('PERSON');
  const [error, setError] = useState<string | null>(null);
  const [grantError, setGrantError] = useState<string | null>(null);

  const members = familyQ.data ?? [];
  const nameOf = (personId: number) => members.find((m) => m.personId === personId)?.name ?? '구성원';

  const openCreate = () => {
    setEditingId(null);
    setName('');
    setAssetType('BANK');
    setOwnerType('PERSON');
    setError(null);
    setGrantError(null);
    setOpen(true);
  };

  const openEdit = (a: Account) => {
    setEditingId(a.id);
    setName(a.name);
    setAssetType(a.assetType as AssetType);
    setOwnerType(a.ownerType as AccountOwnerType);
    setError(null);
    setGrantError(null);
    setOpen(true);
  };

  const editing = editingId != null ? accountsQ.data?.find((a) => a.id === editingId) ?? null : null;
  const usageQ = useAccountLimits(editing?.id ?? null, thisMonth);
  const usageByPersonId = new Map((usageQ.data ?? []).map((g) => [g.personId, g]));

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
    }
  };

  /** current.monthlyLimit 를 항상 같이 보낸다 — 안 보내면 PUT이 null로 덮어써서 토글마다 한도가 지워진다(버그 예방, §2.3-1). */
  const toggleGrant = async (
    accountId: number,
    personId: number,
    current: { canSpend: boolean; canViewAll: boolean; monthlyLimit: number | null },
    field: 'canSpend' | 'canViewAll',
    nextValue: boolean,
  ) => {
    if (field === 'canViewAll' && nextValue) {
      const ok = await confirmAsync(
        `내가 '나만 보기'로 쓴 내역은 ${nameOf(personId)}에게 날짜와 '🔒 비공개'로만 보여요. 금액과 내용은 보이지 않아요.`,
        '켜기',
      );
      if (!ok) return;
    }
    setGrantError(null);
    try {
      await grantMut.mutateAsync({
        accountId,
        personId,
        body: { ...current, [field]: nextValue },
      });
    } catch (e) {
      setGrantError(e instanceof Error ? e.message : '공유 설정에 실패했습니다.');
    }
  };

  const setMonthlyLimit = async (
    accountId: number,
    personId: number,
    current: { canSpend: boolean; canViewAll: boolean },
    monthlyLimit: number | null,
  ) => {
    setGrantError(null);
    try {
      await grantMut.mutateAsync({ accountId, personId, body: { ...current, monthlyLimit } });
    } catch (e) {
      setGrantError(e instanceof Error ? e.message : '공유 설정에 실패했습니다.');
    }
  };

  const saving = createMut.isPending || updateMut.isPending;

  const showGrantSection =
    editing != null && editing.relation === 'OWNER' && editing.ownerType === 'PERSON' && me?.role === 'PARENT';
  const grantByPersonId = new Map((editing?.grants ?? []).map((g) => [g.personId, g]));

  return (
    <View style={styles.flex}>
      {accountsQ.isLoading ? (
        <View style={styles.center}>
          <ActivityIndicator />
        </View>
      ) : (
        <FlatList
          data={accountsQ.data ?? []}
          keyExtractor={(a) => String(a.id)}
          ItemSeparatorComponent={() => <View style={[styles.sep, { backgroundColor: theme.surfaceMuted }]} />}
          contentContainerStyle={(accountsQ.data?.length ?? 0) === 0 ? styles.emptyBox : styles.list}
          ListHeaderComponent={
            <View style={styles.listHead}>
              <ListRow
                title="카테고리 관리"
                onPress={() => router.push('/categories')}
                trailing={<Ionicons name="chevron-forward" size={18} color={theme.textMuted} />}
              />
              <Button label="＋ 계좌 추가" variant="outline" onPress={openCreate} style={styles.addBtn} />
            </View>
          }
          ListEmptyComponent={<EmptyState text="계좌가 없습니다. + 로 추가하세요." />}
          renderItem={({ item }) => (
            <ListRow
              title={item.name}
              subtitle={`${ASSET_TYPE_LABEL[item.assetType as AssetType] ?? item.assetType} · ${item.ownerType === 'FAMILY' ? '가족공용' : '개인'}${subtitleSuffix(item, nameOf)}`}
              onPress={item.canManage ? () => openEdit(item) : undefined}
              trailing={
                item.canManage ? (
                  <Pressable hitSlop={10} onPress={() => remove(item)}>
                    <Ionicons name="trash-outline" size={20} color={theme.danger} />
                  </Pressable>
                ) : undefined
              }
            />
          )}
        />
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

        {showGrantSection && editing != null && (
          <View style={styles.grantSection}>
            <Text style={[styles.label, { color: theme.textSecondary }]}>공유</Text>
            {members
              .filter((m) => m.personId !== me?.personId)
              .map((m) => {
                const grant = grantByPersonId.get(m.personId);
                const canSpend = grant?.canSpend ?? false;
                const canViewAll = grant?.canViewAll ?? false;
                const monthlyLimit = grant?.monthlyLimit ?? null;
                const grantState = { canSpend, canViewAll, monthlyLimit };
                const usage = usageByPersonId.get(m.personId);
                const pct = usage?.limit != null && usage.limit > 0 ? Math.round((usage.used / usage.limit) * 100) : null;
                const extraChip =
                  monthlyLimit != null && !LIMIT_PRESETS.some((p) => p.value === monthlyLimit) ? monthlyLimit : null;
                return (
                  <View key={m.personId} style={styles.grantRow}>
                    <Text style={[styles.grantName, { color: theme.text }]}>{m.name}</Text>
                    <View style={styles.grantToggle}>
                      <Text style={[styles.grantToggleLabel, { color: theme.textSecondary }]}>지출 허용</Text>
                      <Toggle
                        value={canSpend}
                        onValueChange={(v) => toggleGrant(editing.id, m.personId, grantState, 'canSpend', v)}
                        accessibilityLabel={`${m.name} 지출 허용`}
                      />
                    </View>
                    <View style={styles.grantToggle}>
                      <Text style={[styles.grantToggleLabel, { color: theme.textSecondary }]}>내역 전체 보기</Text>
                      <Toggle
                        value={canViewAll}
                        onValueChange={(v) => toggleGrant(editing.id, m.personId, grantState, 'canViewAll', v)}
                        accessibilityLabel={`${m.name} 내역 전체 보기`}
                      />
                    </View>

                    {canSpend && (
                      <View style={styles.limitBox}>
                        <Text style={[styles.grantToggleLabel, { color: theme.textSecondary }]}>월 한도</Text>
                        <View style={styles.limitChipRow}>
                          {LIMIT_PRESETS.map((p) => (
                            <Chip
                              key={p.label}
                              label={p.label}
                              selected={monthlyLimit === p.value}
                              onPress={() => setMonthlyLimit(editing.id, m.personId, { canSpend, canViewAll }, p.value)}
                            />
                          ))}
                          {extraChip != null && (
                            <Chip label={`${formatWon(extraChip)}원`} selected onPress={() => {}} />
                          )}
                        </View>
                        {usage && (
                          <>
                            <Text
                              style={[
                                styles.usageText,
                                { color: pct != null && pct >= 80 ? theme.warnInk : theme.textSecondary },
                              ]}>
                              {pct != null && pct >= 80 ? '⚠ ' : ''}
                              이번 달 {formatWon(usage.used)}원 사용{pct != null ? ` (${pct}%)` : ''}
                            </Text>
                            {pct != null && (
                              <View style={[styles.meterTrack, { backgroundColor: theme.grid }]}>
                                <View
                                  style={[
                                    styles.meterFill,
                                    { width: `${Math.min(pct, 100)}%`, backgroundColor: meterColor(pct, theme) },
                                  ]}
                                />
                              </View>
                            )}
                          </>
                        )}
                      </View>
                    )}
                  </View>
                );
              })}
            <Text style={[styles.limitHelp, { color: theme.textSecondary }]}>
              한도를 넘어도 막지는 않아요. 입력할 때 알려 줘요.
            </Text>
            {grantError && <Banner variant="crit" message={grantError} onClose={() => setGrantError(null)} />}
          </View>
        )}

        <View style={styles.modalActions}>
          <Button label="취소" variant="outline" onPress={() => setOpen(false)} style={styles.flexBtn} />
          <Button label="저장" onPress={save} loading={saving} disabled={saving} style={styles.flexBtn} />
        </View>
      </BottomSheetModal>
    </View>
  );
}

/** 목록 부제 추가분 — 소유자면 공유 중인 사람들, grantee면 공유받은 조건. */
function subtitleSuffix(item: Account, nameOf: (personId: number) => string): string {
  if (item.relation === 'OWNER' && item.grants && item.grants.length > 0) {
    return ` · 공유 중: ${item.grants.map((g) => nameOf(g.personId)).join(', ')}`;
  }
  if (item.relation === 'GRANTEE') {
    return ` · 공유받음(${item.myGrant?.canSpend ? '지출 가능' : '보기 전용'})`;
  }
  return '';
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center' },
  list: { paddingHorizontal: Spacing.three, paddingVertical: Spacing.two, paddingBottom: 96 },
  listHead: { gap: Spacing.two, marginBottom: Spacing.two },
  addBtn: { alignSelf: 'stretch' },
  emptyBox: { flexGrow: 1 },
  sep: { height: 1 },
  label: { fontSize: 13, fontWeight: '600', marginTop: 6 },
  modalActions: { flexDirection: 'row', gap: 12, marginTop: 14 },
  flexBtn: { flex: 1 },
  grantSection: { gap: Spacing.two, marginTop: 6 },
  grantRow: { gap: 4, paddingVertical: 6 },
  grantName: { fontSize: 14, fontWeight: '600' },
  grantToggle: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  grantToggleLabel: { fontSize: 13 },
  limitBox: { gap: 6, marginTop: 4 },
  limitChipRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  usageText: { fontSize: 12 },
  meterTrack: { height: 6, borderRadius: 3, overflow: 'hidden' },
  meterFill: { height: 6, borderRadius: 3 },
  limitHelp: { fontSize: 12, marginTop: 2 },
});
