import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

import { MemberAvatar } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { commentTimeLabel, splitMentions } from '@/lib/comment';
import type { Comment } from '@/domain/comment';

/** [W7] 코멘트 한 줄(목업 `.cm`) — 줄 사이 구분선은 목록(`CommentList`)이 그린다(첫 줄은 없음). */
export function CommentItem({ comment, onMenu }: { comment: Comment; onMenu?: () => void }) {
  const theme = useTheme();
  const showMenu = comment.canEdit || comment.canDelete;
  const segments = splitMentions(comment.body, comment.mentions);
  const timeLabel = commentTimeLabel(comment.createdAt, new Date()) + (comment.editedAt ? ' · 수정됨' : '');

  return (
    <View style={styles.row}>
      <MemberAvatar personId={comment.author.personId} />
      <View style={styles.grow}>
        <View style={styles.head}>
          <Text style={[styles.name, { color: theme.text }]} numberOfLines={1}>
            {comment.author.name}
          </Text>
          <Text style={[styles.time, { color: theme.textSecondary }]}>{timeLabel}</Text>
          {showMenu && (
            <Pressable onPress={onMenu} hitSlop={8} style={styles.kebab} accessibilityLabel="코멘트 메뉴">
              <Ionicons name="ellipsis-horizontal" size={16} color={theme.textSecondary} />
            </Pressable>
          )}
        </View>
        <Text style={[styles.body, { color: theme.text }]}>
          {segments.map((seg, i) =>
            seg.mention ? (
              <Text key={i} style={[styles.mention, { color: theme.primaryInk }]}>
                {seg.text}
              </Text>
            ) : (
              <Text key={i}>{seg.text}</Text>
            ),
          )}
        </Text>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', gap: 10, paddingVertical: 11 },
  grow: { flex: 1, minWidth: 0 },
  head: { flexDirection: 'row', alignItems: 'baseline', gap: 6 },
  name: { fontSize: 14, fontWeight: '700' },
  time: { fontSize: 12 },
  kebab: { marginLeft: 'auto', padding: 2 },
  body: { fontSize: 15, lineHeight: 22, marginTop: Spacing.half + 1 },
  mention: { fontWeight: '700' },
});
