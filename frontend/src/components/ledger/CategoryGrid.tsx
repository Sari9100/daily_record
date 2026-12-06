import { useState, type ComponentProps } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

import { Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { useRecentLedger } from '@/hooks/use-recent-ledger';
import { useCategories } from '@/api/ledger';
import type { CategoryType } from '@/domain/ledger';

type IconName = ComponentProps<typeof Ionicons>['name'];

const SHOW_COUNT = 6;

/**
 * 카테고리 그리드(UX-2 §3.5). 최근 사용 상위 6개 + ➕더보기로 시작하고, 누르면 전체를 펼친다.
 * 카테고리는 선택 사항 — 선택된 항목을 다시 누르면 해제된다. 이체에는 카테고리가 없으므로 호출하지 않는다.
 */
export function CategoryGrid({
  type,
  value,
  onChange,
}: {
  type: CategoryType;
  value: number | null;
  onChange: (id: number | null) => void;
}) {
  const theme = useTheme();
  const breakpoint = useBreakpoint();
  const cols = breakpoint === 'mobile' ? 4 : 6;
  const categoriesQ = useCategories(type);
  const { topCategories, rankCategories } = useRecentLedger();
  const [expanded, setExpanded] = useState(false);

  const categories = categoriesQ.data ?? [];
  const full = rankCategories(categories, type);
  const top = topCategories(categories, type, SHOW_COUNT);
  const shown = expanded ? full : top;
  const hasMore = !expanded && full.length > top.length;

  if (categoriesQ.isLoading) {
    return <Text style={[styles.muted, { color: theme.textMuted }]}>불러오는 중…</Text>;
  }
  if (categories.length === 0) {
    return <Text style={[styles.muted, { color: theme.textMuted }]}>카테고리가 없습니다.</Text>;
  }

  return (
    <View style={styles.grid}>
      {shown.map((c) => {
        const selected = value === c.id;
        const icon = (c.icon as IconName | null) ?? (type === 'INCOME' ? 'cash-outline' : 'pricetag-outline');
        return (
          <Pressable
            key={c.id}
            onPress={() => onChange(selected ? null : c.id)}
            style={[styles.cell, { width: `${100 / cols}%` }]}
            accessibilityRole="button"
            accessibilityState={{ selected }}
            accessibilityLabel={c.name}>
            <View
              style={[
                styles.iconWrap,
                {
                  backgroundColor: selected ? theme.primarySurface : theme.backgroundElement,
                  borderColor: selected ? theme.primary : 'transparent',
                },
              ]}>
              <Ionicons name={icon} size={20} color={selected ? theme.primary : theme.textSecondary} />
            </View>
            <Text style={[styles.label, { color: selected ? theme.primary : theme.textSecondary }]} numberOfLines={1}>
              {c.name}
            </Text>
          </Pressable>
        );
      })}

      {hasMore && (
        <Pressable
          onPress={() => setExpanded(true)}
          style={[styles.cell, { width: `${100 / cols}%` }]}
          accessibilityRole="button"
          accessibilityLabel="카테고리 더보기">
          <View style={[styles.iconWrap, { backgroundColor: theme.backgroundElement }]}>
            <Ionicons name="add" size={20} color={theme.textSecondary} />
          </View>
          <Text style={[styles.label, { color: theme.textSecondary }]}>더보기</Text>
        </Pressable>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  grid: { flexDirection: 'row', flexWrap: 'wrap' },
  cell: { alignItems: 'center', gap: 4, paddingVertical: Spacing.two, minHeight: 44 },
  iconWrap: { width: 44, height: 44, borderRadius: 22, alignItems: 'center', justifyContent: 'center', borderWidth: 1.5 },
  label: { fontSize: 12 },
  muted: { fontSize: 13 },
});
