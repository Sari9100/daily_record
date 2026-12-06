import { type ReactNode } from 'react';
import { ScrollView, StyleSheet, Text, View } from 'react-native';

import { Chip } from '@/components/ui/Chip';
import { useTheme } from '@/hooks/use-theme';

export type ChipOption<T extends string | number> = {
  value: T;
  label: string;
  disabled?: boolean;
  hint?: string;
  leading?: ReactNode;
};

/** 단일 선택 칩 그룹 (유형·계좌·카테고리·공개범위 선택용). */
export function ChipGroup<T extends string | number>({
  options,
  value,
  onChange,
  emptyText,
  onDisabledPress,
  variant = 'pill',
  scroll = false,
}: {
  options: ChipOption<T>[];
  value: T | null | undefined;
  onChange: (value: T) => void;
  emptyText?: string;
  onDisabledPress?: (opt: ChipOption<T>) => void;
  /** 'pill'(기본, 알약) | 'card'(두 줄 카드형 — 계좌 선택 등). 그룹 전체에 적용. */
  variant?: 'pill' | 'card';
  /** true면 가로 스크롤 한 줄(스크롤바 숨김), 기본은 줄바꿈. */
  scroll?: boolean;
}) {
  const theme = useTheme();
  if (options.length === 0) {
    return <Text style={[styles.empty, { color: theme.textMuted }]}>{emptyText ?? '선택지가 없습니다.'}</Text>;
  }

  const chips = options.map((opt) => (
    <Chip
      key={String(opt.value)}
      label={opt.label}
      selected={opt.value === value}
      onPress={() => onChange(opt.value)}
      disabled={opt.disabled}
      hint={opt.hint}
      leading={opt.leading}
      onDisabledPress={onDisabledPress ? () => onDisabledPress(opt) : undefined}
      variant={variant}
    />
  ));

  if (scroll) {
    return (
      <ScrollView
        horizontal
        showsHorizontalScrollIndicator={false}
        contentContainerStyle={styles.scrollRow}>
        {chips}
      </ScrollView>
    );
  }

  return <View style={styles.row}>{chips}</View>;
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  scrollRow: { flexDirection: 'row', gap: 8 },
  empty: { fontSize: 13 },
});
