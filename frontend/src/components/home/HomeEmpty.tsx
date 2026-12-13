import { Pressable, StyleSheet, Text, View } from 'react-native';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';

import { Button, Card } from '@/components/ui';
import { useEventCreateStore } from '@/store/eventCreate';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';

/** 빈 상태(Y13, H2) — 이번 달 기록이 전혀 없을 때, 할 일 하나(첫 지출)를 크게 안내한다. */
export function HomeEmpty() {
  const theme = useTheme();
  const router = useRouter();
  const openEventCreate = useEventCreateStore((s) => s.open);

  return (
    <View style={styles.wrap}>
      <Card>
        <Text style={[styles.heading, { color: theme.textSecondary }]}>시작해 볼까요?</Text>
        <Text style={[styles.big, { color: theme.text }]}>첫 지출을 기록해 볼까요?</Text>
        <Text style={[styles.sub, { color: theme.textSecondary }]}>금액만 넣으면 3초면 끝나요.</Text>
        <Button label="＋ 지출 기록하기" onPress={() => router.push('/transaction/new')} style={styles.ctaBtn} />
      </Card>

      <View style={[styles.group, { backgroundColor: theme.surface, borderColor: theme.ring }]}>
        <Pressable style={styles.row} onPress={() => router.push('/schedule/new')}>
          <Ionicons name="calendar-outline" size={20} color={theme.textSecondary} />
          <View style={styles.rowBody}>
            <Text style={[styles.rowTitle, { color: theme.text }]}>일정 추가하기</Text>
            <Text style={[styles.rowSub, { color: theme.textSecondary }]}>가족 일정을 함께 봐요</Text>
          </View>
          <Text style={{ color: theme.textMuted }}>›</Text>
        </Pressable>
        <View style={[styles.sep, { backgroundColor: theme.grid }]} />
        <Pressable style={styles.row} onPress={openEventCreate}>
          <Ionicons name="sparkles-outline" size={20} color={theme.textSecondary} />
          <View style={styles.rowBody}>
            <Text style={[styles.rowTitle, { color: theme.text }]}>이벤트 만들기</Text>
            <Text style={[styles.rowSub, { color: theme.textSecondary }]}>여행·행사를 하나로 묶어요</Text>
          </View>
          <Text style={{ color: theme.textMuted }}>›</Text>
        </Pressable>
      </View>

      <Text style={[styles.note, { color: theme.textSecondary }]}>
        계좌가 없어도 괜찮아요. 입력하면서 이름만 넣어 바로 만들 수 있어요.
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: { gap: Spacing.three },
  heading: { fontSize: 13, fontWeight: '600', marginBottom: 8 },
  big: { fontSize: 22, fontWeight: '700', lineHeight: 29 },
  sub: { fontSize: 13, marginTop: 8 },
  ctaBtn: { marginTop: 12 },
  group: { borderWidth: 1, borderRadius: 16, overflow: 'hidden' },
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, paddingHorizontal: 14, paddingVertical: 12 },
  rowBody: { flex: 1, gap: 2 },
  rowTitle: { fontSize: 15, fontWeight: '500' },
  rowSub: { fontSize: 12 },
  sep: { height: 1 },
  note: { fontSize: 12, paddingHorizontal: 2 },
});
