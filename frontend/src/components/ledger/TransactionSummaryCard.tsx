import { StyleSheet, Text, View } from 'react-native';
import { format, parseISO } from 'date-fns';
import { ko } from 'date-fns/locale';

import { MemberAvatar, PermissionBadge } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { subjectJosa } from '@/lib/josa';
import type { Account, AccountRef, Transaction, TransactionType } from '@/domain/ledger';
import type { FamilyMember } from '@/domain/schedule';

/**
 * 유형별 노출 계좌. 그 계좌를 볼 수 없으면 null(=mask, frontend/CLAUDE.md §2).
 * 마스킹 거래는 이 함수들을 타지 않는다 — 호출부가 먼저 분기한다.
 */
export function accountLabel(ref: AccountRef | null, accounts: Account[]): string {
  if (!ref) return '비공개';
  const full = accounts.find((a) => a.id === ref.id);
  return full?.ownerType === 'FAMILY' ? `${ref.name} · 공용` : ref.name;
}

export function accountText(type: TransactionType, sourceAccount: AccountRef | null, targetAccount: AccountRef | null, accounts: Account[]): string {
  if (type === 'EXPENSE') return accountLabel(sourceAccount, accounts);
  if (type === 'INCOME') return accountLabel(targetAccount, accounts);
  return `${accountLabel(sourceAccount, accounts)} → ${accountLabel(targetAccount, accounts)}`;
}

export function amountText(type: TransactionType, amount: number): string {
  const sign = type === 'EXPENSE' ? '-' : type === 'INCOME' ? '+' : '';
  return `${sign}${Math.round(amount).toLocaleString('ko-KR')}`;
}

/**
 * [UX-9 W3] 거래 읽기 전용 요약 카드 — 기존 `TransactionDetailBody`의 읽기 전용 화면과 코멘트 탭 머리글이
 * 함께 쓴다(모양은 기존 읽기 전용 화면 그대로). `t.masked`·`t.transactionType==null` 거래는 호출하지 않는다.
 */
export function TransactionSummaryCard({ t, accounts, writer }: { t: Transaction; accounts: Account[]; writer: FamilyMember | undefined }) {
  const theme = useTheme();
  const type: TransactionType = t.transactionType ?? 'EXPENSE';
  const visibility = t.visibility ?? 'PRIVATE';

  return (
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
          {accountText(type, t.sourceAccount, t.targetAccount, accounts)}
        </Text>
        <PermissionBadge visibility={visibility} />
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  grow: { flex: 1, minWidth: 0 },
  summaryCard: { borderWidth: 1, borderRadius: 16, padding: Spacing.three, gap: Spacing.two },
  summaryCardHead: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'flex-start', gap: Spacing.two },
  summaryCardTitle: { fontSize: 20, fontWeight: '700' },
  summaryCardSub: { fontSize: 13, marginTop: 4 },
  summaryCardTags: { flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: Spacing.two },
  summaryTagText: { fontSize: 13 },
  tagPlain: { height: 22, lineHeight: 22, paddingHorizontal: 8, borderRadius: 11, fontSize: 12 },
  stat: { fontSize: 26, fontWeight: '700', letterSpacing: -0.02 },
});
