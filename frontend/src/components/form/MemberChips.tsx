import { StyleSheet, View } from 'react-native';

import { Chip, MemberAvatar } from '@/components/ui';
import type { FamilyMember } from '@/domain/schedule';

/** 참여자 칩(P6) — 아바타 + 이름, 다중 선택. */
export function MemberChips({
  members,
  selected,
  onToggle,
}: {
  members: FamilyMember[];
  selected: Set<number>;
  onToggle: (id: number) => void;
}) {
  return (
    <View style={styles.row}>
      {members.map((m) => (
        <Chip
          key={m.personId}
          label={m.name}
          selected={selected.has(m.personId)}
          onPress={() => onToggle(m.personId)}
          leading={<MemberAvatar personId={m.personId} size="sm" />}
        />
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
});
