import { useState, type ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

import { CollectionPicker } from '@/components/CollectionPicker';
import { TagPicker } from '@/components/TagPicker';
import { ChipGroup, type ChipOption } from '@/components/ChipGroup';
import { PermissionBadge, TextField } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { TERM, VISIBILITY_LABEL } from '@/constants/terms';
import { useTheme } from '@/hooks/use-theme';
import type { FamilyRole, Visibility } from '@/domain/types';

/**
 * "더 입력" 접기(공개 범위·메모·이벤트·태그, UX-2 §3.6). 접힌 상태에서도 현재 공개 범위 배지를 보여 준다.
 * 가족 모두는 부모는 항상, 자녀는 선택한 계좌가 모두 가족 공용(`allFamilyAccounts`)일 때만 선택지에 나온다.
 * [UX-7 U11] `locked`는 **공개 범위 칩 줄만** 잠근다 — 메모·이벤트·태그는 그대로 편집 가능(안 넘기면
 * 지금과 100% 같다).
 */
export function VisibilitySelector({
  role,
  visibility,
  onChange,
  allFamilyAccounts,
  memo,
  onMemoChange,
  collectionId,
  onCollectionChange,
  tagIds,
  onTagIdsChange,
  defaultExpanded = false,
  locked = false,
}: {
  role: FamilyRole;
  visibility: Visibility;
  onChange: (v: Visibility) => void;
  allFamilyAccounts: boolean;
  memo: string;
  onMemoChange: (v: string) => void;
  collectionId: number | null;
  onCollectionChange: (v: number | null) => void;
  tagIds: number[];
  onTagIdsChange: (v: number[]) => void;
  defaultExpanded?: boolean;
  locked?: boolean;
}) {
  const theme = useTheme();
  const [expanded, setExpanded] = useState(defaultExpanded);

  const options: ChipOption<Visibility>[] = [
    { value: 'PRIVATE', label: VISIBILITY_LABEL.PRIVATE },
    { value: 'PARENTS', label: VISIBILITY_LABEL.PARENTS },
    ...(role === 'PARENT' || allFamilyAccounts ? [{ value: 'FAMILY' as const, label: VISIBILITY_LABEL.FAMILY }] : []),
  ];

  return (
    <View style={styles.wrap}>
      <Pressable
        onPress={() => setExpanded((p) => !p)}
        style={styles.toggleRow}
        accessibilityRole="button"
        accessibilityLabel="더 입력 (공개 범위, 메모, 이벤트, 태그)"
        accessibilityState={{ expanded }}
        hitSlop={8}>
        <Ionicons name={expanded ? 'chevron-down' : 'chevron-forward'} size={14} color={theme.textSecondary} />
        <Text style={[styles.toggleText, { color: theme.textSecondary }]}>
          더 입력 (공개 범위 · 메모 · {TERM.event} · 태그)
        </Text>
        <PermissionBadge visibility={visibility} />
      </Pressable>

      {expanded && (
        <View style={styles.body}>
          <Field label="공개 범위" locked={locked}>
            <View style={locked && styles.locked} pointerEvents={locked ? 'none' : 'auto'}>
              <ChipGroup options={options} value={visibility} onChange={onChange} />
            </View>
          </Field>

          <TextField label="메모 (선택)" value={memo} onChangeText={onMemoChange} placeholder="메모" />

          <Field label={`${TERM.event} (선택)`}>
            <CollectionPicker value={collectionId} onChange={onCollectionChange} allowCreate={false} />
          </Field>

          <Field label="태그 (선택)">
            <TagPicker value={tagIds} onChange={onTagIdsChange} />
          </Field>
        </View>
      )}
    </View>
  );
}

function Field({ label, children, locked = false }: { label: string; children: ReactNode; locked?: boolean }) {
  const theme = useTheme();
  return (
    <View style={styles.field}>
      <View style={styles.fieldLabelRow}>
        {locked && <Ionicons name="lock-closed" size={14} color={theme.textSecondary} />}
        <Text style={[styles.fieldLabel, { color: theme.textSecondary }]}>{label}</Text>
      </View>
      {children}
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: { gap: Spacing.two },
  toggleRow: { flexDirection: 'row', alignItems: 'center', gap: 6, minHeight: 44, paddingVertical: 10 },
  toggleText: { fontSize: 14, flex: 1 },
  // Field 라벨이 자체 marginTop:12를 갖게 되어(바로 아래) 중복 간격을 피하려 gap을 줄인다(TextField 등
  // Field로 감싸지 않은 항목과의 최소 간격만 여기서 담당).
  body: { gap: Spacing.one, paddingTop: Spacing.one },
  // 필드 라벨이 각자 marginTop/marginBottom을 갖도록 바꿔(§3 row 4) field 자체 gap은 제거한다.
  field: {},
  fieldLabelRow: { flexDirection: 'row', alignItems: 'center', gap: 6, marginTop: 12, marginBottom: 2 },
  fieldLabel: { fontSize: 12, fontWeight: '600' },
  locked: { opacity: 0.6 },
});
