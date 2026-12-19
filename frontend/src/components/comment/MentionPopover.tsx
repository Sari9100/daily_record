import { Pressable, StyleSheet, Text, View } from 'react-native';

import { MemberAvatar } from '@/components/ui';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import type { Mentionable } from '@/domain/comment';

/**
 * [W11] 멘션 입력 팝업(목업 `.mention-pop`) — 입력창 바로 위에 띄운다(호출부가 위치를 잡는다).
 * 후보 목록은 이미 글자로 걸러진 상태로 받는다(필터링은 `CommentComposer`가 한다).
 * 탭/클릭 선택만 구현한다 — 웹 화살표키·Enter 선택은 스펙상 필수가 아니다(W11).
 */
export function MentionPopover({ candidates, onPick }: { candidates: Mentionable[]; onPick: (m: Mentionable) => void }) {
  const theme = useTheme();
  if (candidates.length === 0) return null;

  return (
    <View style={[styles.pop, { backgroundColor: theme.surface }]}>
      <Text style={[styles.hint, { color: theme.textSecondary }]}>멘션할 사람 (이 항목을 볼 수 있는 사람)</Text>
      {candidates.map((m) => (
        <Pressable
          key={m.personId}
          onPress={() => onPick(m)}
          style={({ pressed }) => [styles.item, pressed && { backgroundColor: theme.primarySurface }]}>
          <MemberAvatar personId={m.personId} size="sm" />
          <Text style={[styles.name, { color: theme.text }]}>{m.name}</Text>
        </Pressable>
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  pop: {
    borderRadius: 14,
    padding: 6,
    shadowOpacity: 0.15,
    shadowRadius: 12,
    shadowOffset: { width: 0, height: 2 },
    elevation: 6,
  },
  hint: { fontSize: 11, paddingHorizontal: Spacing.two, paddingTop: 4, paddingBottom: 2 },
  item: { flexDirection: 'row', alignItems: 'center', gap: 10, padding: Spacing.two, borderRadius: Radius.md },
  name: { fontSize: 15 },
});
