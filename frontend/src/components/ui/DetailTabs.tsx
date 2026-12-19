import { Pressable, StyleSheet, Text, View, type StyleProp, type ViewStyle } from 'react-native';

import { useTheme } from '@/hooks/use-theme';

export type DetailTabOption<K extends string> = { value: K; label: string };

/**
 * [UX-9 W1·W16] 상세 화면 공용 탭 바 — 모양은 기존 이벤트 상세 탭(`EventDetailBody`)을 그대로 뽑은 것.
 * gap 18·14px, 활성 탭 = 진한 글자+bold+아래 2px `primary` 밑줄, 줄 전체 아래 1px `grid` 테두리.
 */
export function DetailTabs<K extends string>({
  tabs,
  value,
  onChange,
  style,
}: {
  tabs: DetailTabOption<K>[];
  value: K;
  onChange: (value: K) => void;
  style?: StyleProp<ViewStyle>;
}) {
  const theme = useTheme();
  return (
    <View style={[styles.tabs, { borderBottomColor: theme.grid }, style]}>
      {tabs.map((t) => {
        const active = t.value === value;
        return (
          <Pressable key={t.value} onPress={() => onChange(t.value)} style={styles.tabItem}>
            <Text
              style={[
                styles.tabLabel,
                { color: active ? theme.text : theme.textSecondary, fontWeight: active ? '700' : '400' },
                active && { borderBottomColor: theme.primary, borderBottomWidth: 2 },
              ]}>
              {t.label}
            </Text>
          </Pressable>
        );
      })}
    </View>
  );
}

const styles = StyleSheet.create({
  tabs: { flexDirection: 'row', gap: 18, borderBottomWidth: 1 },
  tabItem: { paddingVertical: 8 },
  tabLabel: { fontSize: 14 },
});
