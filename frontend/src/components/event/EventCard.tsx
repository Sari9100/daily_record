import { Pressable, StyleSheet, Text, View } from 'react-native';

import { MemberAvatar } from '@/components/ui';
import { Radius, Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import type { Collection } from '@/domain/collection';
import { formatWon } from '@/lib/amount';
import { EventCover } from './EventCover';
import { formatDday, formatEventPeriod } from './format';

/**
 * 큰 카드(`.ev-card`, §2.1) — 진행 중 묶음에 쓴다. 넓은 화면은 커버를 왼쪽에 가로 배치(G2).
 * `hideExpense`(UX-6a Y9) — 자녀 뷰어의 홈 카드에서 지출 숫자를 뺀다. 기본값은 지금 동작(보임).
 */
export function EventCard({
  collection,
  selected = false,
  hideExpense = false,
  onPress,
}: {
  collection: Collection;
  selected?: boolean;
  hideExpense?: boolean;
  onPress: () => void;
}) {
  const theme = useTheme();
  const breakpoint = useBreakpoint();
  const horizontal = breakpoint === 'desktop' || breakpoint === 'wide';
  const dday = formatDday(collection.status, collection.startedAt);
  const period = formatEventPeriod(collection.startedAt, collection.endedAt);
  const metaLine = [
    period,
    hideExpense ? null : `지출 ${formatWon(collection.visibleExpense)}원`,
    collection.photoCount > 0 ? `사진 ${collection.photoCount}장` : null,
    collection.commentCount > 0 ? `💬 ${collection.commentCount}` : null,
  ]
    .filter(Boolean)
    .join(' · ');

  const body = (
    <View style={styles.body}>
      <Text style={[styles.title, { color: theme.text }]} numberOfLines={1}>
        {collection.name}
      </Text>
      {metaLine && (
        <Text style={[styles.meta, { color: theme.textSecondary }]} numberOfLines={1}>
          {metaLine}
        </Text>
      )}
      <View style={styles.footerRow}>
        <View style={styles.avatars}>
          {collection.memberIds.map((pid) => (
            <MemberAvatar key={pid} personId={pid} size="sm" />
          ))}
          {collection.guestNames.length > 0 && (
            <Text style={[styles.guestText, { color: theme.textSecondary }]}>외 {collection.guestNames.length}명</Text>
          )}
        </View>
        {collection.tags.length > 0 && (
          <Text style={[styles.tagText, { color: theme.primaryInk }]} numberOfLines={1}>
            {collection.tags.map((t) => `#${t}`).join(' ')}
          </Text>
        )}
      </View>
    </View>
  );

  return (
    <Pressable
      onPress={onPress}
      style={[
        styles.card,
        { backgroundColor: theme.surface, borderColor: theme.ring },
        horizontal && styles.cardHorizontal,
        selected && { borderColor: theme.primary, borderWidth: 2 },
      ]}>
      <EventCover
        id={collection.id}
        imageUrl={collection.coverUrl}
        height={horizontal ? undefined : 130}
        style={horizontal ? styles.coverHorizontal : undefined}>
        {dday && (
          <View style={[styles.ddayTag, { backgroundColor: 'rgba(0,0,0,0.55)' }]}>
            <Text style={styles.ddayText}>{dday}</Text>
          </View>
        )}
      </EventCover>
      {horizontal ? <View style={styles.grow}>{body}</View> : body}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  card: { borderWidth: 1, borderRadius: Radius.lg, overflow: 'hidden', marginTop: Spacing.three },
  cardHorizontal: { flexDirection: 'row', alignItems: 'stretch' },
  coverHorizontal: { width: 150, height: undefined, flexGrow: 1 },
  grow: { flex: 1 },
  body: { padding: Spacing.three, gap: 4 },
  title: { fontSize: 18, fontWeight: '700' },
  meta: { fontSize: 13 },
  footerRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', marginTop: Spacing.two },
  avatars: { flexDirection: 'row', alignItems: 'center', gap: 4 },
  guestText: { fontSize: 12, marginLeft: 4 },
  tagText: { fontSize: 13, fontWeight: '600' },
  ddayTag: { position: 'absolute', top: 10, left: 10, paddingHorizontal: 8, height: 22, borderRadius: 11, justifyContent: 'center' },
  ddayText: { color: '#fff', fontSize: 12, fontWeight: '700' },
});
