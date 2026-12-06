import { Children, Fragment, isValidElement, type ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { useTheme } from '@/hooks/use-theme';

/** 제목+부제+trailing(아이콘/버튼) 행. 계좌·카테고리·가족·가계부 목록에서 공통 사용. */
export function ListRow({
  title,
  subtitle,
  leading,
  trailing,
  onPress,
  disabled,
}: {
  title: string;
  subtitle?: string;
  /** 제목 앞에 붙는 아이콘 등(카테고리 아이콘 등). */
  leading?: ReactNode;
  trailing?: ReactNode;
  onPress?: () => void;
  disabled?: boolean;
}) {
  const theme = useTheme();
  const content = (
    <View style={styles.row}>
      {leading}
      <View style={styles.left}>
        <Text style={[styles.title, { color: theme.text }]} numberOfLines={1}>
          {title}
        </Text>
        {subtitle ? (
          <Text style={[styles.subtitle, { color: theme.textSecondary }]} numberOfLines={1}>
            {subtitle}
          </Text>
        ) : null}
      </View>
      {trailing}
    </View>
  );
  if (!onPress) return content;
  return (
    <Pressable style={disabled ? styles.disabled : undefined} onPress={onPress} disabled={disabled}>
      {content}
    </Pressable>
  );
}

/**
 * `ListRow`를 묶는 그룹 래퍼(목업 `.group`) — 바탕 surface + 반경 16 + ring 외곽,
 * 자식(행) 사이에 1px grid 구분선을 넣는다. FlatList처럼 자체 separator/header를
 * 쓰는 화면은 이 래퍼 대신 기존 구조를 유지한다(§5 — 로직 변경 범위 밖).
 */
export function ListRowGroup({ children }: { children: ReactNode }) {
  const theme = useTheme();
  const items = Children.toArray(children);
  return (
    <View style={[styles.group, { backgroundColor: theme.surface, borderColor: theme.ring }]}>
      {items.map((child, i) => (
        <Fragment key={isValidElement(child) && child.key != null ? child.key : i}>
          {i > 0 ? <View style={[styles.separator, { backgroundColor: theme.grid }]} /> : null}
          {child}
        </Fragment>
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', paddingVertical: 12, paddingHorizontal: 14, gap: 16 },
  left: { flex: 1, gap: 3 },
  title: { fontSize: 16, fontWeight: '500' },
  subtitle: { fontSize: 13 },
  disabled: { opacity: 1 },
  group: { borderWidth: 1, borderRadius: 16, overflow: 'hidden' },
  separator: { height: 1 },
});
