import { StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

import { VISIBILITY_LABEL } from '@/constants/terms';
import { useTheme } from '@/hooks/use-theme';
import type { Visibility } from '@/domain/types';

const ICON: Record<Visibility, keyof typeof Ionicons.glyphMap> = {
  PRIVATE: 'lock-closed',
  PARENTS: 'people',
  FAMILY: 'home',
  SHARED_PERSONAL: 'person-add',
};

/** 공개 범위 배지(4.1). 색만으로 구분하지 않고 아이콘 + 텍스트를 함께 쓴다. */
export function PermissionBadge({ visibility }: { visibility: Visibility }) {
  const theme = useTheme();
  return (
    <View style={styles.row}>
      <Ionicons name={ICON[visibility]} size={14} color={theme.textSecondary} />
      <Text style={[styles.text, { color: theme.textSecondary }]}>{VISIBILITY_LABEL[visibility]}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: 4 },
  text: { fontSize: 13 },
});
