import { type ComponentProps } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { format, parseISO } from 'date-fns';
import { Ionicons } from '@expo/vector-icons';

import { MemberAvatar } from '@/components/ui';
import { Radius } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { subjectJosa } from '@/lib/josa';
import type { Account, AccountRef, Transaction, TransactionType } from '@/domain/ledger';
import type { FamilyMember } from '@/domain/schedule';

type IconName = ComponentProps<typeof Ionicons>['name'];

const TYPE_ICON: Record<TransactionType, IconName> = {
  EXPENSE: 'pricetag-outline',
  INCOME: 'cash-outline',
  TRANSFER: 'swap-horizontal',
};

function accountLabel(ref: AccountRef | null, accounts: Account[]): string {
  if (!ref) return '비공개';
  const full = accounts.find((a) => a.id === ref.id);
  return full?.ownerType === 'FAMILY' ? `${ref.name} · 공용` : ref.name;
}

/** 유형별 계좌 태그 문구(D1 §2.3). */
function accountTagText(type: TransactionType, sourceAccount: AccountRef | null, targetAccount: AccountRef | null, accounts: Account[]): string {
  if (type === 'EXPENSE') return accountLabel(sourceAccount, accounts);
  if (type === 'INCOME') return accountLabel(targetAccount, accounts);
  return `${accountLabel(sourceAccount, accounts)} → ${accountLabel(targetAccount, accounts)}`;
}

function amountColor(type: TransactionType, theme: ReturnType<typeof useTheme>): string {
  if (type === 'EXPENSE') return theme.text;
  if (type === 'INCOME') return theme.primaryInk;
  return theme.textSecondary;
}

function amountText(type: TransactionType, amount: number): string {
  const sign = type === 'EXPENSE' ? '-' : type === 'INCOME' ? '+' : '';
  return `${sign}${Math.round(amount).toLocaleString('ko-KR')}`;
}

/**
 * 거래 행(D1 §2.3). 가계부 내역·데스크톱 목록·F2 미리보기가 공유한다.
 * `onPress` 없으면 누를 수 없다(미리보기 등). 마스킹 행은 항상 누를 수 없다.
 */
export function TxRow({
  t,
  accounts,
  onPress,
  selecting = false,
  checked = false,
  selected = false,
  myPersonId,
  members,
}: {
  t: Transaction;
  accounts: Account[];
  onPress?: () => void;
  /** 선택 모드(X2) 활성 여부 — 체크박스를 보일지. */
  selecting?: boolean;
  /** 선택 모드에서 이 행이 체크됐는지. */
  checked?: boolean;
  /** 데스크톱 2단에서 이 행이 현재 상세 칸에 열려 있는지(옅은 파랑 강조). */
  selected?: boolean;
  myPersonId: number | undefined;
  members: FamilyMember[] | undefined;
}) {
  const theme = useTheme();

  // [S3, architecture/25 §4.4 → UX-3 §2.3] 마스킹 행 — 날짜만 있고 금액·내용은 없다. 누를 수도 선택할 수도 없다.
  if (t.masked) {
    const dateLabel = format(parseISO(t.occurredAt), 'M/d HH:mm');
    return (
      <View style={[styles.row, styles.maskedRow]} accessibilityLabel={`비공개 거래, ${dateLabel}`}>
        <View style={[styles.icoBox, styles.maskedIcoBox, { borderColor: theme.base }]}>
          <Ionicons name="lock-closed-outline" size={20} color={theme.textSecondary} />
        </View>
        <View style={styles.grow}>
          <Text style={[styles.title, { color: theme.textSecondary }]}>비공개</Text>
        </View>
        <Text style={[styles.amount, { color: theme.textSecondary, letterSpacing: 3 }]}>•••</Text>
      </View>
    );
  }

  const type = t.transactionType ?? 'EXPENSE';
  const title = t.memo ?? t.category?.name ?? '(미분류)';
  const icon = (t.category?.icon as IconName | null) ?? TYPE_ICON[type];
  const writer = t.createdBy != null && t.createdBy !== myPersonId ? members?.find((m) => m.personId === t.createdBy) : undefined;
  const mine = t.createdBy != null && t.createdBy === myPersonId;
  // [S6 H7] 작성자가 아닌 사람이 마지막으로 고쳤을 때만 — "✎ {이름}가 수정" 배지.
  const modifier = t.modifiedBy != null ? members?.find((m) => m.personId === t.modifiedBy) : undefined;

  const content = (
    <>
      {selecting && (
        <Ionicons
          name={checked ? 'checkbox' : 'square-outline'}
          size={22}
          color={checked ? theme.primaryInk : theme.textMuted}
        />
      )}
      <View style={[styles.icoBox, { backgroundColor: theme.grid }]}>
        <Ionicons name={icon} size={20} color={theme.textSecondary} />
      </View>
      <View style={styles.grow}>
        <Text style={[styles.title, { color: theme.text }]} numberOfLines={1}>
          {title}
        </Text>
        <View style={styles.subRow}>
          {writer && (
            <>
              <MemberAvatar personId={writer.personId} size="sm" />
              <Text style={[styles.subText, { color: theme.textSecondary }]}>
                {writer.name}
                {subjectJosa(writer.name)} 사용
              </Text>
            </>
          )}
          <Text style={[styles.tagPlain, { backgroundColor: theme.grid, color: theme.text }]}>
            {accountTagText(type, t.sourceAccount, t.targetAccount, accounts)}
          </Text>
          {t.visibility === 'PRIVATE' && mine && (
            <View style={[styles.tagBox, { backgroundColor: theme.grid }]}>
              <Ionicons name="lock-closed-outline" size={11} color={theme.text} />
              <Text style={[styles.tagText, { color: theme.text }]}>나만</Text>
            </View>
          )}
          {t.visibleToGrantees && (
            <View style={[styles.tagBox, { backgroundColor: theme.primarySurface }]}>
              <Ionicons name="eye-outline" size={11} color={theme.primaryInk} />
              <Text style={[styles.tagText, { color: theme.primaryInk }]}>공유받은 사람에게도 보임</Text>
            </View>
          )}
          {modifier && (
            <View style={[styles.tagBox, { backgroundColor: theme.grid }]}>
              <Ionicons name="pencil-outline" size={11} color={theme.text} />
              <Text style={[styles.tagText, { color: theme.text }]}>
                {modifier.name}
                {subjectJosa(modifier.name)} 수정
              </Text>
            </View>
          )}
          {/* [UX-9 W17] 마스킹 행은 이 지점에 오지 않는다(위에서 먼저 분기). */}
          {(t.commentCount ?? 0) > 0 && (
            <Text style={[styles.tagPlain, { backgroundColor: theme.grid, color: theme.text }]}>💬 {t.commentCount}</Text>
          )}
        </View>
      </View>
      <Text style={[styles.amount, { color: amountColor(type, theme), fontVariant: ['tabular-nums'] }]}>
        {amountText(type, t.amount ?? 0)}
      </Text>
    </>
  );

  if (!onPress) {
    return <View style={[styles.row, selected && [styles.selectedRow, { backgroundColor: theme.primarySurface }]]}>{content}</View>;
  }

  return (
    <Pressable
      onPress={onPress}
      style={[styles.row, selected && [styles.selectedRow, { backgroundColor: theme.primarySurface }]]}>
      {content}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', paddingVertical: 10, gap: 12 },
  selectedRow: { marginHorizontal: -14, paddingHorizontal: 14 },
  maskedRow: { opacity: 0.92 },
  icoBox: { width: 40, height: 40, borderRadius: Radius.lg, alignItems: 'center', justifyContent: 'center' },
  maskedIcoBox: { borderWidth: 1 },
  grow: { flex: 1, minWidth: 0, gap: 2 },
  title: { fontSize: 16, fontWeight: '600' },
  subRow: { flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: 6 },
  subText: { fontSize: 12 },
  tagPlain: { height: 22, lineHeight: 22, paddingHorizontal: 8, borderRadius: 11, fontSize: 12 },
  tagBox: { height: 22, paddingHorizontal: 8, borderRadius: 11, flexDirection: 'row', alignItems: 'center', gap: 4 },
  tagText: { fontSize: 12 },
  amount: { fontSize: 16, fontWeight: '700' },
});
