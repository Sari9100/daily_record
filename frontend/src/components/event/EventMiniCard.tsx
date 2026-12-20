import { Pressable, StyleSheet, Text, View } from 'react-native';

import { Radius, Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import type { Collection } from '@/domain/collection';
import { formatWon } from '@/lib/amount';
import { EventCover } from './EventCover';
import { formatEventPeriod } from './format';

/** 작은 카드(`.ev-mini`, §2.1) — 다가오는·지난·날짜 미정 묶음의 격자에 쓴다. 모바일 2열, 데스크톱 3열. */
export function EventMiniCard({ collection, onPress }: { collection: Collection; onPress: () => void }) {
  const theme = useTheme();
  const breakpoint = useBreakpoint();
  const widthPct = breakpoint === 'desktop' || breakpoint === 'wide' ? '31.5%' : '48%';
  const period = formatEventPeriod(collection.startedAt, collection.endedAt);

  return (
    <Pressable
      onPress={onPress}
      style={[styles.card, { width: widthPct, backgroundColor: theme.surface, borderColor: theme.ring }]}>
      <EventCover id={collection.id} imageUrl={collection.coverUrl} height={84} />
      <View style={styles.body}>
        <Text style={[styles.title, { color: theme.text }]} numberOfLines={1}>
          {collection.name}
        </Text>
        {period && (
          <Text style={[styles.line, { color: theme.textSecondary }]} numberOfLines={1}>
            {period}
          </Text>
        )}
        <Text style={[styles.line, { color: theme.textSecondary }]} numberOfLines={1}>
          {`₩${formatWon(collection.visibleExpense)} · 사진 ${collection.photoCount}`}
          {collection.commentCount > 0 ? ` · 💬 ${collection.commentCount}` : ''}
        </Text>
      </View>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  card: { borderWidth: 1, borderRadius: Radius.lg, overflow: 'hidden' },
  body: { padding: 10, gap: 2 },
  title: { fontSize: 14, fontWeight: '700', marginBottom: 2 },
  line: { fontSize: 12 },
});
