import { Image, Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { format, parseISO } from 'date-fns';

import { MemberAvatar } from '@/components/ui';
import { Radius } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useToggleDone } from '@/api/schedule';
import { mediaUrl } from '@/domain/config';
import { formatWon } from '@/lib/amount';
import type { Schedule } from '@/domain/schedule';
import type { Transaction } from '@/domain/ledger';
import type { TimelineItem } from '@/domain/types';

export type DayRowItem =
  | { kind: 'SCHEDULE'; schedule: Schedule }
  | { kind: 'TRANSACTION'; transaction: Transaction }
  | { kind: 'DIARY'; item: TimelineItem };

const ICON: Record<DayRowItem['kind'], keyof typeof Ionicons.glyphMap> = {
  SCHEDULE: 'calendar-outline',
  TRANSACTION: 'cash-outline',
  DIARY: 'document-text-outline',
};

function scheduleTime(s: Schedule): string {
  if (s.allDay) return '종일';
  return s.startedAt ? format(parseISO(s.startedAt), 'HH:mm') : '';
}

function scheduleFirstMember(s: Schedule): number | null {
  return s.subjects[0] ?? s.participants[0] ?? null;
}

function amountStyle(t: Transaction, theme: ReturnType<typeof useTheme>): { prefix: string; color: string } {
  if (t.transactionType === 'EXPENSE') return { prefix: '-', color: theme.danger };
  if (t.transactionType === 'INCOME') return { prefix: '+', color: theme.success };
  return { prefix: '', color: theme.textSecondary };
}

/**
 * 시트·패널·피드 공통 행(Z8) — UX-5 `EventTimeline`의 `.tl` 행과 같은 모양(시각/종류 상자/제목/금액).
 * `showFullSync`(데스크톱 패널)면 동기화 상태를 "Google 캘린더 동기화됨" 줄로, 아니면 작은 "Google" 글자로.
 */
export function DayItemRow({ item, onPress, showFullSync = false }: { item: DayRowItem; onPress: () => void; showFullSync?: boolean }) {
  const theme = useTheme();
  const toggleMut = useToggleDone();

  if (item.kind === 'SCHEDULE') {
    const s = item.schedule;
    const checkable = s.scheduleType === 'TODO' || s.scheduleType === 'REMINDER';
    const memberId = scheduleFirstMember(s);
    return (
      <Pressable style={styles.row} onPress={onPress}>
        <Text style={[styles.time, { color: theme.textSecondary }]}>{scheduleTime(s)}</Text>
        <View style={[styles.kindBox, { backgroundColor: theme.grid }]}>
          <Ionicons name={ICON.SCHEDULE} size={14} color={theme.textSecondary} />
        </View>
        <View style={styles.grow}>
          <View style={styles.titleLine}>
            {checkable && (
              <Pressable hitSlop={8} onPress={() => toggleMut.mutate(s.id)}>
                <Ionicons name={s.isDone ? 'checkmark-circle' : 'ellipse-outline'} size={18} color={s.isDone ? theme.success : theme.textMuted} />
              </Pressable>
            )}
            <Text
              style={[styles.title, { color: theme.text }, s.isDone && { textDecorationLine: 'line-through', color: theme.textMuted }]}
              numberOfLines={1}>
              {s.title}
            </Text>
            {memberId != null && <MemberAvatar personId={memberId} size="sm" />}
            {!showFullSync && s.syncStatus === 'SYNCED' && <Text style={[styles.syncTag, { color: theme.textMuted }]}>Google</Text>}
          </View>
          {showFullSync && s.syncStatus === 'SYNCED' && (
            <Text style={[styles.syncLine, { color: theme.textMuted }]}>Google 캘린더 동기화됨</Text>
          )}
        </View>
      </Pressable>
    );
  }

  if (item.kind === 'TRANSACTION') {
    const t = item.transaction;
    const amount = amountStyle(t, theme);
    const title = t.memo || t.category?.name || '거래';
    return (
      <Pressable style={styles.row} onPress={onPress}>
        <Text style={[styles.time, { color: theme.textSecondary }]}>{format(parseISO(t.occurredAt), 'HH:mm')}</Text>
        <View style={[styles.kindBox, { backgroundColor: theme.grid }]}>
          <Ionicons name={ICON.TRANSACTION} size={14} color={theme.textSecondary} />
        </View>
        <View style={styles.titleLine}>
          <Text style={[styles.title, { color: theme.text }]} numberOfLines={1}>
            {title}
          </Text>
          {t.createdBy != null && <MemberAvatar personId={t.createdBy} size="sm" />}
        </View>
        {t.amount != null && (
          <Text style={[styles.amount, { color: amount.color }]}>
            {amount.prefix}
            {formatWon(t.amount)}
          </Text>
        )}
      </Pressable>
    );
  }

  const diary = item.item;
  const photos = (diary.photos ?? []).slice(0, 3);
  return (
    <Pressable style={styles.row} onPress={onPress}>
      <Text style={[styles.time, { color: theme.textSecondary }]}>{diary.time ?? '종일'}</Text>
      <View style={[styles.kindBox, { backgroundColor: theme.grid }]}>
        <Ionicons name={ICON.DIARY} size={14} color={theme.textSecondary} />
      </View>
      <View style={styles.grow}>
        <Text style={[styles.title, { color: theme.text }]} numberOfLines={1}>
          {`"${diary.title ?? '비공개'}"`}
          {(diary.photoCount ?? 0) > 0 && <Text style={{ color: theme.textSecondary, fontWeight: '400' }}> · 사진 {diary.photoCount}장</Text>}
        </Text>
        {photos.length > 0 && (
          <View style={styles.photoRow}>
            {photos.map((p) => (
              <Image key={p.id} source={{ uri: mediaUrl(p.url) }} style={[styles.photoThumb, { backgroundColor: theme.grid }]} resizeMode="cover" />
            ))}
          </View>
        )}
      </View>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', gap: 10, alignItems: 'flex-start', paddingVertical: 7 },
  time: { width: 42, fontSize: 12, paddingTop: 2 },
  kindBox: { width: 26, height: 26, borderRadius: Radius.sm, alignItems: 'center', justifyContent: 'center' },
  grow: { flex: 1, minWidth: 0, gap: 4 },
  titleLine: { flex: 1, flexDirection: 'row', alignItems: 'center', gap: 6 },
  title: { flex: 1, fontSize: 15 },
  amount: { fontSize: 14, fontWeight: '700' },
  syncTag: { fontSize: 11 },
  syncLine: { fontSize: 11, marginTop: 2 },
  photoRow: { flexDirection: 'row', gap: 6 },
  photoThumb: { width: 44, height: 44, borderRadius: Radius.sm },
});
