import { useState, type ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

import { ChipGroup, type ChipOption } from '@/components/ChipGroup';
import { Button, TextField } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { useRecentLedger } from '@/hooks/use-recent-ledger';
import { useAccounts, useCreateAccount } from '@/api/ledger';
import { useFamilyMembers } from '@/api/schedule';
import { accountLabel } from '@/lib/accountLabel';
import type { AccountRole } from '@/lib/recentRank';
import { useToastStore } from '@/store/toast';
import { ASSET_TYPE_LABEL, type Account, type AssetType, type TransactionType } from '@/domain/ledger';

type UsableKey = 'expense' | 'income' | 'transferSource' | 'transferTarget';

/**
 * 계좌 선택(UX-2 §3.4). 사용 불가 계좌는 숨기지 않고 `disabled` + 이유(hint)로 보여 준다.
 * 편집 모드는 `keepSourceId`/`keepTargetId`로 기존 거래의 계좌를 활성 유지(S1 keepId 규칙의 일반화).
 * [UX-7 U11] `locked`가 true면 전체가 눌리지 않고(`pointerEvents="none"`) 흐려지며(0.6), 각 필드
 * 라벨 앞에 🔒가 붙는다(안 넘기면 지금과 100% 같다).
 */
export function AccountPicker({
  type,
  sourceId,
  targetId,
  onSourceChange,
  onTargetChange,
  keepSourceId = null,
  keepTargetId = null,
  mePersonId,
  locked = false,
}: {
  type: TransactionType;
  sourceId: number | null;
  targetId: number | null;
  onSourceChange: (id: number | null) => void;
  onTargetChange: (id: number | null) => void;
  keepSourceId?: number | null;
  keepTargetId?: number | null;
  mePersonId: number;
  locked?: boolean;
}) {
  const theme = useTheme();
  const breakpoint = useBreakpoint();
  const isMobile = breakpoint === 'mobile';
  const showToast = useToastStore((s) => s.showToast);

  const accountsQ = useAccounts();
  const familyQ = useFamilyMembers();
  const { rankAccounts } = useRecentLedger();

  const accounts = accountsQ.data ?? [];
  const members = familyQ.data ?? [];

  const showSource = type === 'EXPENSE' || type === 'TRANSFER';
  const showTarget = type === 'INCOME' || type === 'TRANSFER';

  const sourceUsableKey: UsableKey = type === 'TRANSFER' ? 'transferSource' : 'expense';
  const targetUsableKey: UsableKey = type === 'TRANSFER' ? 'transferTarget' : 'income';
  const sourceRole: AccountRole = type === 'TRANSFER' ? 'transfer-source' : 'expense-source';
  const targetRole: AccountRole = type === 'TRANSFER' ? 'transfer-target' : 'income-target';

  const buildOptions = (
    list: Account[],
    usableKey: UsableKey,
    keepId: number | null,
    extraDisable?: (a: Account) => string | null,
  ): ChipOption<number>[] =>
    list.map((a) => {
      const { title, subtitle } = accountLabel(a, members);
      const extraReason = extraDisable?.(a) ?? null;
      const usable = a.usable[usableKey];
      const keep = keepId != null && a.id === keepId;
      const reason = extraReason ?? (keep || usable.ok ? null : usable.reason ?? '사용할 수 없는 계좌예요.');
      const disabled = reason != null;
      return {
        value: a.id,
        label: title,
        disabled,
        hint: disabled ? reason! : subtitle,
      };
    });

  const sourceOptions = buildOptions(rankAccounts(accounts, sourceRole), sourceUsableKey, keepSourceId);
  const targetOptions = buildOptions(rankAccounts(accounts, targetRole), targetUsableKey, keepTargetId, (a) =>
    type === 'TRANSFER' && sourceId != null && a.id === sourceId ? '출금 계좌와 같아요' : null,
  );

  const handleDisabledPress = (opt: ChipOption<number>) => {
    showToast({ message: opt.hint ?? '사용할 수 없는 계좌예요.' });
  };

  const isUsableInRole = (id: number | null, usableKey: UsableKey, keepId: number | null): boolean => {
    if (id == null) return true;
    if (keepId != null && id === keepId) return true;
    const acc = accounts.find((a) => a.id === id);
    return acc ? acc.usable[usableKey].ok : false;
  };

  const swap = () => {
    const nextSource = targetId;
    const nextTarget = sourceId;
    onSourceChange(isUsableInRole(nextSource, sourceUsableKey, keepSourceId) ? nextSource : null);
    onTargetChange(isUsableInRole(nextTarget, targetUsableKey, keepTargetId) ? nextTarget : null);
  };

  if (accountsQ.isLoading || familyQ.isLoading) {
    return <Text style={[styles.muted, { color: theme.textMuted }]}>불러오는 중…</Text>;
  }

  if (accounts.length === 0) {
    return (
      <AddAccountInline
        mePersonId={mePersonId}
        onCreated={(id) => {
          if (showSource) onSourceChange(id);
          else if (showTarget) onTargetChange(id);
        }}
      />
    );
  }

  return (
    <View style={[styles.wrap, locked && styles.locked]} pointerEvents={locked ? 'none' : 'auto'}>
      {showSource && (
        <Field label={type === 'TRANSFER' ? '출금 계좌' : '결제 계좌'} locked={locked}>
          <AccountChipRow
            options={sourceOptions}
            value={sourceId}
            onChange={onSourceChange}
            onDisabledPress={handleDisabledPress}
            emptyText="사용할 수 있는 계좌가 없어요."
            isMobile={isMobile}
          />
        </Field>
      )}

      {type === 'TRANSFER' && (
        <View style={styles.swapRow}>
          <Pressable
            onPress={swap}
            accessibilityRole="button"
            accessibilityLabel="출금·입금 바꾸기"
            hitSlop={12}
            style={[styles.swapBtn, { backgroundColor: theme.grid }]}>
            <Ionicons name="swap-vertical" size={20} color={theme.text} />
          </Pressable>
        </View>
      )}

      {showTarget && (
        <Field label="입금 계좌" locked={locked}>
          <AccountChipRow
            options={targetOptions}
            value={targetId}
            onChange={onTargetChange}
            onDisabledPress={handleDisabledPress}
            emptyText="사용할 수 있는 계좌가 없어요."
            isMobile={isMobile}
          />
        </Field>
      )}

      {type === 'TRANSFER' && (
        <Text style={[styles.note, { color: theme.textMuted }]}>이체는 지출·수입 통계에 들어가지 않아요.</Text>
      )}
    </View>
  );
}

function Field({ label, children, locked = false }: { label: string; children: ReactNode; locked?: boolean }) {
  const theme = useTheme();
  return (
    <View style={styles.field}>
      <View style={styles.fieldLabelRow}>
        {locked && <Ionicons name="lock-closed" size={14} color={theme.textSecondary} />}
        <Text style={[styles.fieldLabel, { color: theme.textSecondary }]}>{label}</Text>
      </View>
      {children}
    </View>
  );
}

/** 카드형 칩(§2 `.acct`). mobile = 가로 스크롤 한 줄(줄바꿈 없음), 그 외 = 줄바꿈(ChipGroup 기본 동작). */
function AccountChipRow({
  options,
  value,
  onChange,
  onDisabledPress,
  emptyText,
  isMobile,
}: {
  options: ChipOption<number>[];
  value: number | null;
  onChange: (id: number) => void;
  onDisabledPress: (opt: ChipOption<number>) => void;
  emptyText: string;
  isMobile: boolean;
}) {
  const theme = useTheme();
  if (options.length === 0) {
    return <Text style={[styles.muted, { color: theme.textMuted }]}>{emptyText}</Text>;
  }
  return (
    <ChipGroup
      options={options}
      value={value}
      onChange={onChange}
      onDisabledPress={onDisabledPress}
      variant="card"
      scroll={isMobile}
    />
  );
}

/** 계좌가 하나도 없을 때(H2) — 이름 + 유형만으로 즉시 생성. */
function AddAccountInline({ mePersonId, onCreated }: { mePersonId: number; onCreated: (id: number) => void }) {
  const theme = useTheme();
  const [name, setName] = useState('');
  const [assetType, setAssetType] = useState<AssetType>('BANK');
  const [error, setError] = useState<string | null>(null);
  const createMut = useCreateAccount();

  const assetOptions: ChipOption<AssetType>[] = [
    { value: 'BANK', label: ASSET_TYPE_LABEL.BANK },
    { value: 'SECURITIES', label: ASSET_TYPE_LABEL.SECURITIES },
    { value: 'CASH', label: ASSET_TYPE_LABEL.CASH },
  ];

  const save = async () => {
    if (!name.trim()) {
      setError('계좌 이름을 입력하세요.');
      return;
    }
    setError(null);
    try {
      const created = await createMut.mutateAsync({
        name: name.trim(),
        assetType,
        ownerType: 'PERSON',
        ownerPersonId: mePersonId,
        visibility: 'PRIVATE',
      });
      onCreated(created.id);
    } catch (e) {
      setError(e instanceof Error ? e.message : '계좌 추가에 실패했습니다.');
    }
  };

  return (
    <View style={styles.addWrap}>
      <Text style={[styles.muted, { color: theme.textSecondary }]}>아직 계좌가 없어요. 이름만으로 바로 추가할 수 있어요.</Text>
      <TextField label="계좌 이름" value={name} onChangeText={setName} placeholder="예) 생활비 통장" />
      <ChipGroup options={assetOptions} value={assetType} onChange={setAssetType} />
      {error && <Text style={{ color: theme.danger, fontSize: 13 }}>{error}</Text>}
      <Button label="계좌 추가" onPress={save} loading={createMut.isPending} disabled={createMut.isPending} />
    </View>
  );
}

const styles = StyleSheet.create({
  // 필드 라벨이 각자 marginTop/marginBottom을 갖게 되어(§3 row 4, `.field-label` 패턴) 상위 gap은 제거한다.
  wrap: {},
  locked: { opacity: 0.6 },
  field: {},
  fieldLabelRow: { flexDirection: 'row', alignItems: 'center', gap: 6, marginTop: 12, marginBottom: 2 },
  fieldLabel: { fontSize: 12, fontWeight: '600' },
  muted: { fontSize: 13 },
  swapRow: { alignItems: 'center' },
  swapBtn: {
    width: 36,
    height: 36,
    borderRadius: 18,
    marginVertical: 4,
    alignItems: 'center',
    justifyContent: 'center',
  },
  note: { fontSize: 12, marginTop: 8 },
  addWrap: { gap: Spacing.two },
});
