import { StyleSheet, Text, View } from 'react-native';

import { Chip } from '@/components/ui';
import { useTheme } from '@/hooks/use-theme';
import type { Visibility } from '@/domain/types';

/**
 * 공개 범위 4칩(P11, 목업 문구 그대로) + "볼 수 있는 사람" 줄. 문구는 `constants/terms.ts`를
 * 바꾸지 않고 여기 폼 쪽 상수로 둔다(스펙 P11).
 */
const OPTIONS: { value: Visibility; label: string }[] = [
  { value: 'PRIVATE', label: '🔒 나만' },
  { value: 'SHARED_PERSONAL', label: '👥 지정한 사람' },
  { value: 'PARENTS', label: '👪 부모님' },
  { value: 'FAMILY', label: '🏠 가족 모두' },
];

export function VisibilityChips({
  value,
  onChange,
  visibleToLabel,
}: {
  value: Visibility;
  onChange: (v: Visibility) => void;
  visibleToLabel: string;
}) {
  const theme = useTheme();
  return (
    <View>
      <View style={styles.row}>
        {OPTIONS.map((o) => (
          <Chip key={o.value} label={o.label} selected={value === o.value} onPress={() => onChange(o.value)} />
        ))}
      </View>
      <Text style={[styles.note, { color: theme.textSecondary }]}>👁 볼 수 있는 사람: {visibleToLabel}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  note: { fontSize: 12, marginTop: 6 },
});
