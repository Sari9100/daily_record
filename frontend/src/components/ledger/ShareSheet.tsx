import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { useQueryClient } from '@tanstack/react-query';
import { format } from 'date-fns';

import { Badge, Banner, BottomSheetModal, Button, Chip, MemberAvatar, TextField, Toggle } from '@/components/ui';
import { LimitMeter, limitPct } from './LimitMeter';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useAccountLimits, useSetAccountGrant } from '@/api/ledger';
import { useFamilyMembers } from '@/api/schedule';
import { api } from '@/api/client';
import { useAuthStore } from '@/store/auth';
import { confirmAsync } from '@/lib/confirm';
import { formatWon } from '@/lib/amount';
import type { Account } from '@/domain/ledger';

/** [UX-4 W4] 월 한도 칩 — 값이 이 중에 없으면 "{N}원" 칩을 하나 더 보여 준다. */
const LIMIT_PRESETS: { value: number | null; label: string }[] = [
  { value: 100_000, label: '10만' },
  { value: 200_000, label: '20만' },
  { value: 300_000, label: '30만' },
  { value: 500_000, label: '50만' },
  { value: null, label: '한도 없음' },
];

type GrantState = { canSpend: boolean; canViewAll: boolean; monthlyLimit: number | null };

/**
 * 계좌 공유 설정 시트(UX-4 §2.3, D9). `AccountsView`의 계좌 수정 시트 안에 있던 공유 줄을 옮겨 왔다 —
 * 켤 때 확인 문구·monthlyLimit 보존(S7) 동작은 그대로 유지한다(W1: 즉시 적용, 묶음 저장 없음).
 */
export function ShareSheet({ account, onClose }: { account: Account | null; onClose: () => void }) {
  const theme = useTheme();
  const qc = useQueryClient();
  const me = useAuthStore((s) => s.me);
  const familyQ = useFamilyMembers();
  const grantMut = useSetAccountGrant();
  const thisMonth = format(new Date(), 'yyyy-MM');
  const usageQ = useAccountLimits(account?.id ?? null, thisMonth);

  const [error, setError] = useState<string | null>(null);
  const [customLimitFor, setCustomLimitFor] = useState<number | null>(null);
  const [customLimitText, setCustomLimitText] = useState('');
  const [unsharing, setUnsharing] = useState(false);

  const members = (familyQ.data ?? []).filter((m) => m.personId !== me?.personId);
  const usageByPersonId = new Map((usageQ.data ?? []).map((g) => [g.personId, g]));
  const grantByPersonId = new Map((account?.grants ?? []).map((g) => [g.personId, g]));

  const nameOf = (personId: number) => members.find((m) => m.personId === personId)?.name ?? '구성원';

  const close = () => {
    setCustomLimitFor(null);
    setCustomLimitText('');
    setError(null);
    onClose();
  };

  const toggleGrant = async (
    personId: number,
    current: GrantState,
    field: 'canSpend' | 'canViewAll',
    nextValue: boolean,
  ) => {
    if (!account) return;
    if (field === 'canViewAll' && nextValue) {
      const ok = await confirmAsync(
        `내가 '나만 보기'로 쓴 내역은 ${nameOf(personId)}에게 날짜와 '🔒 비공개'로만 보여요. 금액과 내용은 보이지 않아요.`,
        '켜기',
      );
      if (!ok) return;
    }
    setError(null);
    try {
      await grantMut.mutateAsync({ accountId: account.id, personId, body: { ...current, [field]: nextValue } });
    } catch (e) {
      setError(e instanceof Error ? e.message : '공유 설정에 실패했습니다.');
    }
  };

  const setMonthlyLimit = async (personId: number, current: GrantState, monthlyLimit: number | null) => {
    if (!account) return;
    setError(null);
    try {
      await grantMut.mutateAsync({ accountId: account.id, personId, body: { ...current, monthlyLimit } });
    } catch (e) {
      setError(e instanceof Error ? e.message : '공유 설정에 실패했습니다.');
    }
  };

  const quickShare = async (personId: number) => {
    if (!account) return;
    setError(null);
    try {
      await grantMut.mutateAsync({
        accountId: account.id,
        personId,
        body: { canSpend: true, canViewAll: false, monthlyLimit: null },
      });
    } catch (e) {
      setError(e instanceof Error ? e.message : '공유 설정에 실패했습니다.');
    }
  };

  const applyCustomLimit = async (personId: number, current: GrantState) => {
    const value = Number(customLimitText);
    if (!customLimitText || !Number.isFinite(value) || value <= 0) {
      setError('한도는 0보다 큰 숫자로 입력하세요.');
      return;
    }
    await setMonthlyLimit(personId, current, Math.round(value));
    setCustomLimitFor(null);
    setCustomLimitText('');
  };

  const unshareAll = async () => {
    if (!account) return;
    const ok = await confirmAsync(
      `${account.name}의 공유를 모두 해제할까요? 공유받은 사람은 이 계좌를 더 이상 쓰거나 볼 수 없어요.`,
      '해제',
    );
    if (!ok) return;
    setUnsharing(true);
    setError(null);
    try {
      const shared = (account.grants ?? []).filter((g) => g.canSpend || g.canViewAll);
      for (const g of shared) {
        await api.delete(`/accounts/${account.id}/grants/${g.personId}`);
      }
      await qc.invalidateQueries({ queryKey: ['accounts'] });
      await qc.invalidateQueries({ queryKey: ['accountLimits'] });
    } catch (e) {
      setError(e instanceof Error ? e.message : '공유 해제에 실패했습니다.');
    } finally {
      setUnsharing(false);
    }
  };

  const anyShared = (account?.grants ?? []).some((g) => g.canSpend || g.canViewAll);

  return (
    <BottomSheetModal visible={account != null} onClose={close} title={`${account?.name ?? ''} 공유`}>
      <Text style={[styles.hint, { color: theme.textSecondary }]}>공유는 부모 소유 계좌에서만 할 수 있어요.</Text>

      {account &&
        members.map((m) => {
          const grant = grantByPersonId.get(m.personId);
          const canSpend = grant?.canSpend ?? false;
          const canViewAll = grant?.canViewAll ?? false;
          const monthlyLimit = grant?.monthlyLimit ?? null;
          const shared = canSpend || canViewAll;
          const grantState: GrantState = { canSpend, canViewAll, monthlyLimit };
          const usage = usageByPersonId.get(m.personId);
          const pct = usage ? limitPct(usage.used, usage.limit) : null;
          const extraChip =
            monthlyLimit != null && !LIMIT_PRESETS.some((p) => p.value === monthlyLimit) ? monthlyLimit : null;

          return (
            <View key={m.personId} style={[styles.card, { backgroundColor: theme.surfaceMuted }]}>
              <View style={styles.cardHead}>
                <MemberAvatar personId={m.personId} size="md" />
                <Text style={[styles.cardName, { color: theme.text }]}>{m.name}</Text>
                {shared ? (
                  <Badge label="공유 중" variant="good" />
                ) : (
                  <>
                    <Badge label="공유 안 함" />
                    <Pressable onPress={() => quickShare(m.personId)} hitSlop={8}>
                      <Text style={[styles.shareLink, { color: theme.primaryInk }]}>공유하기</Text>
                    </Pressable>
                  </>
                )}
              </View>

              {shared && (
                <>
                  <View style={styles.row}>
                    <Text style={[styles.rowLabel, { color: theme.textSecondary }]}>지출 허용</Text>
                    <Toggle
                      value={canSpend}
                      onValueChange={(v) => toggleGrant(m.personId, grantState, 'canSpend', v)}
                      accessibilityLabel={`${m.name} 지출 허용`}
                    />
                  </View>
                  <View style={styles.row}>
                    <Text style={[styles.rowLabel, { color: theme.textSecondary }]}>내역 전체 보기</Text>
                    <Toggle
                      value={canViewAll}
                      onValueChange={(v) => toggleGrant(m.personId, grantState, 'canViewAll', v)}
                      accessibilityLabel={`${m.name} 내역 전체 보기`}
                    />
                  </View>

                  {canSpend && (
                    <View style={styles.limitBox}>
                      <Text style={[styles.rowLabel, { color: theme.textSecondary }]}>월 한도</Text>
                      <View style={styles.chipRow}>
                        {LIMIT_PRESETS.map((p) => (
                          <Chip
                            key={p.label}
                            label={p.label}
                            selected={monthlyLimit === p.value}
                            onPress={() => setMonthlyLimit(m.personId, grantState, p.value)}
                          />
                        ))}
                        {extraChip != null && (
                          <Chip label={`${formatWon(extraChip)}원`} selected onPress={() => {}} />
                        )}
                        <Chip
                          label="직접 입력"
                          selected={customLimitFor === m.personId}
                          onPress={() => {
                            setCustomLimitFor(customLimitFor === m.personId ? null : m.personId);
                            setCustomLimitText('');
                          }}
                        />
                      </View>

                      {customLimitFor === m.personId && (
                        <View style={styles.customRow}>
                          <TextField
                            label=""
                            value={customLimitText}
                            onChangeText={setCustomLimitText}
                            placeholder="금액"
                            keyboardType="number-pad"
                            style={styles.customInput}
                          />
                          <Text style={[styles.customSuffix, { color: theme.textSecondary }]}>원</Text>
                          <Button label="적용" onPress={() => applyCustomLimit(m.personId, grantState)} style={styles.customApplyBtn} />
                        </View>
                      )}

                      {usage && (
                        <>
                          <Text
                            style={[styles.usageText, { color: pct != null && pct >= 80 ? theme.warnInk : theme.textSecondary }]}>
                            {pct != null && pct >= 80 ? '⚠ ' : ''}
                            이번 달 {formatWon(usage.used)}원 사용{pct != null ? ` (${pct}%)` : ''}
                          </Text>
                          <LimitMeter used={usage.used} limit={usage.limit} />
                        </>
                      )}
                    </View>
                  )}
                </>
              )}
            </View>
          );
        })}

      <Text style={[styles.notice, { color: theme.textSecondary }]}>
        ℹ &apos;내역 전체 보기&apos;를 켜도 내가 &apos;나만 보기&apos;로 쓴 거래는 날짜와 🔒 비공개로만 보여요.
      </Text>

      {error && <Banner variant="crit" message={error} onClose={() => setError(null)} />}

      <View style={styles.actions}>
        {anyShared && (
          <Button label="공유 모두 해제" variant="danger" onPress={unshareAll} loading={unsharing} disabled={unsharing} style={styles.flexBtn} />
        )}
        <Button label="닫기" variant="outline" onPress={close} style={styles.flexBtn} />
      </View>
    </BottomSheetModal>
  );
}

const styles = StyleSheet.create({
  hint: { fontSize: 12, marginBottom: 4 },
  card: { borderRadius: 14, padding: Spacing.three, gap: Spacing.two, marginBottom: Spacing.two },
  cardHead: { flexDirection: 'row', alignItems: 'center', gap: Spacing.two },
  cardName: { fontSize: 15, fontWeight: '700', flex: 1 },
  shareLink: { fontSize: 14, fontWeight: '600' },
  row: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  rowLabel: { fontSize: 13 },
  limitBox: { gap: 6, marginTop: 2 },
  chipRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  customRow: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  customInput: { flex: 1 },
  customSuffix: { fontSize: 13 },
  customApplyBtn: { paddingVertical: 10, paddingHorizontal: 14 },
  usageText: { fontSize: 12 },
  notice: { fontSize: 12, marginTop: 4 },
  actions: { flexDirection: 'row', gap: 12, marginTop: 14 },
  flexBtn: { flex: 1 },
});
