import { StyleSheet, Text, View } from 'react-native';
import { format } from 'date-fns';

import { Badge, Button, MemberAvatar } from '@/components/ui';
import { LimitMeter, limitPct } from './LimitMeter';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useAccountLimits } from '@/api/ledger';
import { useAuthStore } from '@/store/auth';
import { accountLabel } from '@/lib/accountLabel';
import { formatWon } from '@/lib/amount';
import type { Account } from '@/domain/ledger';
import type { FamilyMember } from '@/domain/schedule';

const RELATION_TAG: Record<Account['relation'], string> = {
  OWNER: '개인',
  FAMILY: '가족 공용',
  GRANTEE: '공유받은 계좌',
  CHILD_VIEW: '읽기 전용',
  CREATOR: '읽기 전용',
};

/**
 * 계좌 카드(UX-4 §2.2.2, D4/D8). 묶음(내 계좌·공유받은 계좌·가족 공용·자녀 계좌) 공통으로 쓴다.
 * 카드 자체는 누를 수 없다(실수 방지) — 동작은 [공유 설정]/[수정] 버튼으로만.
 */
export function AccountCard({
  account,
  members,
  spending,
  onShare,
  onEdit,
}: {
  account: Account;
  members: FamilyMember[];
  /** 이번 달 사용액(원) — 거래가 없으면 0(W2, `useAccountSpending` 맵에서 없으면 0으로 본다). */
  spending: number;
  /** 있으면 [공유 설정] 버튼을 보인다(부모·소유자·PERSON 계좌일 때만 호출부가 넘긴다). */
  onShare?: () => void;
  /** 있으면 [수정] 버튼을 보인다(관리 권한). */
  onEdit?: () => void;
}) {
  const theme = useTheme();
  const me = useAuthStore((s) => s.me);
  const thisMonth = format(new Date(), 'yyyy-MM');

  const hasSharing = account.relation === 'OWNER' && (account.grants?.length ?? 0) > 0;
  const myLimit = account.relation === 'GRANTEE' ? account.myGrant?.monthlyLimit ?? null : null;
  const needsUsage = hasSharing || myLimit != null;
  const usageQ = useAccountLimits(needsUsage ? account.id : null, thisMonth);

  const label = accountLabel(account, members);
  const myUsage = usageQ.data?.find((u) => u.personId === me?.personId);

  return (
    <View style={[styles.card, { backgroundColor: theme.surface, borderColor: theme.ring }]}>
      <View style={styles.head}>
        <Text style={[styles.title, { color: theme.text }]} numberOfLines={1}>
          {label.title}
        </Text>
        <Badge label={RELATION_TAG[account.relation]} />
      </View>

      <Text style={[styles.sub, { color: theme.textSecondary }]}>
        이번 달 사용 {formatWon(spending)}원
        {account.relation === 'OWNER' && !hasSharing ? ' · 공유 안 함' : ''}
      </Text>

      {hasSharing && (
        <>
          <View style={[styles.sep, { backgroundColor: theme.grid }]} />
          <Text style={[styles.sharedLabel, { color: theme.text }]}>공유 중</Text>
          {(account.grants ?? []).map((g) => {
            const usage = usageQ.data?.find((u) => u.personId === g.personId);
            const used = usage?.used ?? 0;
            const pct = limitPct(used, g.monthlyLimit);
            const name = members.find((m) => m.personId === g.personId)?.name ?? '구성원';
            const over = pct != null && pct >= 80;
            return (
              <View key={g.personId} style={styles.grantGroup}>
                <View style={styles.grantRow}>
                  <MemberAvatar personId={g.personId} size="sm" />
                  <Text style={[styles.grantName, { color: theme.text }]}>
                    {name} · {g.monthlyLimit != null ? `월 ${formatWon(g.monthlyLimit)}원` : '한도 없음'}
                  </Text>
                  <Text style={[styles.grantUsage, { color: over ? theme.warnInk : theme.text, fontWeight: over ? '700' : '400' }]}>
                    {over ? '⚠ ' : ''}
                    {formatWon(used)}
                    {pct != null ? ` (${pct}%)` : ''}
                  </Text>
                </View>
                <LimitMeter used={used} limit={g.monthlyLimit} />
              </View>
            );
          })}
        </>
      )}

      {account.relation === 'GRANTEE' && account.myGrant && (
        <>
          <View style={[styles.sep, { backgroundColor: theme.grid }]} />
          <Text style={[styles.grantScope, { color: theme.textSecondary }]}>
            {account.myGrant.canSpend ? '지출 가능' : '보기 전용'}
            {account.myGrant.canViewAll ? ' · 내역 전체 보기 허용됨' : ''}
          </Text>
          {myLimit != null && myUsage && (
            <>
              <View style={styles.row}>
                <Text style={[styles.rowLabel, { color: theme.textSecondary }]}>내 사용액</Text>
                <Text style={[styles.rowValue, { color: theme.text }]}>
                  {formatWon(myUsage.used)} / {formatWon(myLimit)}원
                  {limitPct(myUsage.used, myLimit) != null ? ` (${limitPct(myUsage.used, myLimit)}%)` : ''}
                </Text>
              </View>
              <LimitMeter used={myUsage.used} limit={myLimit} />
              {myUsage.remaining != null && (
                <Text style={[styles.remaining, { color: theme.textMuted }]}>
                  남은 한도 {formatWon(myUsage.remaining)}원 · 이번 달
                </Text>
              )}
            </>
          )}
        </>
      )}

      {(onShare || onEdit) && (
        <View style={styles.btnRow}>
          {onShare && <Button label="공유 설정" size="sm" variant="outline" onPress={onShare} style={styles.flexBtn} />}
          {onEdit && <Button label="수정" size="sm" variant="outline" onPress={onEdit} style={styles.flexBtn} />}
        </View>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  card: { borderWidth: 1, borderRadius: Radius.lg, padding: 16, gap: 6 },
  head: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: Spacing.two },
  title: { fontSize: 17, fontWeight: '700', flex: 1 },
  sub: { fontSize: 13 },
  sep: { height: 1, marginVertical: 6 },
  sharedLabel: { fontSize: 13, fontWeight: '700' },
  grantGroup: { gap: 4, marginTop: 8 },
  grantRow: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  grantName: { fontSize: 13, flex: 1 },
  grantUsage: { fontSize: 13 },
  grantScope: { fontSize: 13 },
  row: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'baseline', marginTop: 4 },
  rowLabel: { fontSize: 13 },
  rowValue: { fontSize: 13, fontWeight: '700' },
  remaining: { fontSize: 11, marginTop: 2 },
  btnRow: { flexDirection: 'row', gap: 8, marginTop: 12 },
  flexBtn: { flex: 1 },
});
