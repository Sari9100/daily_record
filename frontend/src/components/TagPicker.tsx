import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';

import { Button, Chip, TextField } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useCreateTag, useTags } from '@/api/tag';

/**
 * 태그 다중선택 칩 + 인라인 새 태그 생성. `CollectionPicker`의 태그 선택 UI와 동일한 패턴을
 * 거래/기록 폼에서도 재사용하기 위해 분리했다.
 */
export function TagPicker({
  value,
  onChange,
}: {
  value: number[];
  onChange: (ids: number[]) => void;
}) {
  const theme = useTheme();
  const tagsQ = useTags();
  const createTagMut = useCreateTag();
  const [newTagName, setNewTagName] = useState('');
  const [error, setError] = useState<string | null>(null);

  const selected = new Set(value);

  const toggle = (id: number) => {
    const next = new Set(selected);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    onChange([...next]);
  };

  const addNewTag = async () => {
    const trimmed = newTagName.trim();
    if (!trimmed) return;
    try {
      const tag = await createTagMut.mutateAsync(trimmed);
      onChange([...selected, tag.id]);
      setNewTagName('');
      setError(null);
    } catch (e) {
      setError(e instanceof Error ? e.message : '태그 생성에 실패했습니다.');
    }
  };

  return (
    <View style={styles.wrap}>
      <View style={styles.chips}>
        {(tagsQ.data ?? []).map((t) => (
          <Chip key={t.id} label={t.name} selected={selected.has(t.id)} onPress={() => toggle(t.id)} />
        ))}
      </View>
      <View style={styles.newTagRow}>
        <View style={styles.newTagInput}>
          <TextField label="새 태그" value={newTagName} onChangeText={setNewTagName} placeholder="예) 여행" onSubmitEditing={addNewTag} />
        </View>
        <Button label="추가" variant="outline" onPress={addNewTag} loading={createTagMut.isPending} disabled={createTagMut.isPending} style={styles.addTagBtn} />
      </View>
      {error && <Text style={{ color: theme.danger, fontSize: 14 }}>{error}</Text>}
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: { gap: Spacing.two },
  chips: { flexDirection: 'row', flexWrap: 'wrap', gap: Spacing.two },
  newTagRow: { flexDirection: 'row', gap: Spacing.two, alignItems: 'flex-end' },
  newTagInput: { flex: 1 },
  addTagBtn: { paddingHorizontal: Spacing.three },
});
