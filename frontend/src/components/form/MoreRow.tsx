import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

import { useTheme } from '@/hooks/use-theme';

/** 접기 줄(목업 `.more` 14px/text2, 오른쪽 ▸, 값은 `.tag`, §2.2). */
export function MoreRow({
  label,
  valueLabel,
  open,
  onPress,
}: {
  label: string;
  valueLabel?: string;
  open: boolean;
  onPress: () => void;
}) {
  const theme = useTheme();
  return (
    <Pressable style={styles.row} onPress={onPress}>
      <View style={styles.left}>
        <Text style={[styles.label, { color: theme.textSecondary }]}>{label}</Text>
        {valueLabel ? (
          <View style={[styles.tag, { backgroundColor: theme.grid }]}>
            <Text style={[styles.tagText, { color: theme.text }]} numberOfLines={1}>
              {valueLabel}
            </Text>
          </View>
        ) : null}
      </View>
      <Ionicons name={open ? 'chevron-down' : 'chevron-forward'} size={16} color={theme.textSecondary} />
    </Pressable>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingVertical: 10 },
  left: { flexDirection: 'row', alignItems: 'center', gap: 8, flexShrink: 1 },
  label: { fontSize: 14 },
  tag: { paddingHorizontal: 8, height: 20, borderRadius: 10, justifyContent: 'center' },
  tagText: { fontSize: 12, fontWeight: '600' },
});
