import { StyleSheet, View } from 'react-native';

import { Chip } from '@/components/ui';
import { useFamilyMembers } from '@/api/schedule';
import { MemberPalette } from '@/constants/theme';
import { useColorScheme } from '@/hooks/use-color-scheme';

/** 구성원 칩(Z6) — [전체] + 가족 구성원(색 점 + 이름). 여러 명 선택 가능, 아무도 안 고르면 전체. */
export function MemberChips({ memberIds, onChange }: { memberIds: number[]; onChange: (next: number[]) => void }) {
  const familyQ = useFamilyMembers();
  const mode = useColorScheme() === 'dark' ? 'dark' : 'light';

  const toggle = (id: number) => {
    const set = new Set(memberIds);
    if (set.has(id)) set.delete(id);
    else set.add(id);
    onChange([...set]);
  };

  return (
    <View style={styles.row}>
      <Chip label="전체" selected={memberIds.length === 0} onPress={() => onChange([])} />
      {(familyQ.data ?? []).map((m) => {
        const swatch = MemberPalette[m.color][mode];
        return (
          <Chip
            key={m.personId}
            label={m.name}
            selected={memberIds.includes(m.personId)}
            onPress={() => toggle(m.personId)}
            leading={<View style={[styles.dot, { backgroundColor: swatch.bg }]} />}
          />
        );
      })}
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  dot: { width: 8, height: 8, borderRadius: 4 },
});
