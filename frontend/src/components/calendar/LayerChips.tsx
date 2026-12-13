import { StyleSheet, View } from 'react-native';

import { Chip } from '@/components/ui';
import type { CalendarLayers } from './useCalendarMonth';

/** 레이어 칩(Z5) — [일정][기록][지출] 켜고 끄기. 세션 동안만 유지(저장 안 함). */
export function LayerChips({ layers, onChange }: { layers: CalendarLayers; onChange: (next: CalendarLayers) => void }) {
  const toggle = (key: keyof CalendarLayers) => onChange({ ...layers, [key]: !layers[key] });
  return (
    <View style={styles.row}>
      <Chip label="일정" selected={layers.schedule} onPress={() => toggle('schedule')} />
      <Chip label="기록" selected={layers.diary} onPress={() => toggle('diary')} />
      <Chip label="지출" selected={layers.expense} onPress={() => toggle('expense')} />
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
});
