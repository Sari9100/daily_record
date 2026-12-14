import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

import { Radius } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';

export type SegmentOption<T extends string> = { value: T; label: string };

/**
 * 2~3개 옵션 중 하나를 즉시 전환하는 스위치형 컨트롤 (인라인/캘린더 뷰 전환 등).
 * [UX-7 U11] `locked`가 true면 선택을 못 바꾸고(`pointerEvents="none"`) 흐려지며(0.6) 앞에 🔒가 붙는다
 * (안 넘기면 지금과 100% 같다).
 */
export function SegmentedControl<T extends string>({
  options,
  value,
  onChange,
  locked = false,
}: {
  options: SegmentOption<T>[];
  value: T;
  onChange: (value: T) => void;
  locked?: boolean;
}) {
  const theme = useTheme();
  return (
    <View style={styles.lockedRow}>
      {locked && <Ionicons name="lock-closed" size={14} color={theme.textSecondary} />}
      <View
        style={[styles.track, { backgroundColor: theme.grid }, locked && styles.locked]}
        pointerEvents={locked ? 'none' : 'auto'}>
        {options.map((opt) => {
          const selected = opt.value === value;
          return (
            <Pressable
              key={opt.value}
              onPress={() => onChange(opt.value)}
              style={[
                styles.segment,
                selected && {
                  backgroundColor: theme.surface,
                  shadowColor: '#000',
                  shadowOpacity: 0.12,
                  shadowRadius: 2,
                  shadowOffset: { width: 0, height: 1 },
                  elevation: 1,
                },
              ]}>
              <Text style={[styles.label, { color: selected ? theme.text : theme.textSecondary, fontWeight: selected ? '700' : '500' }]}>
                {opt.label}
              </Text>
            </Pressable>
          );
        })}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  lockedRow: { flexDirection: 'row', alignItems: 'center', gap: 6 },
  locked: { opacity: 0.6, flex: 1 },
  track: { flexDirection: 'row', borderRadius: Radius.md, padding: 3, gap: 2, flex: 1 },
  segment: { flex: 1, paddingVertical: 10, paddingHorizontal: 4, borderRadius: Radius.sm, alignItems: 'center' },
  label: { fontSize: 14 },
});
