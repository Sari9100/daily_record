import { StyleSheet, Text, View } from 'react-native';

import { MemberPalette } from '@/constants/theme';
import { useColorScheme } from '@/hooks/use-color-scheme';
import { useFamilyMembers } from '@/api/schedule';

const SIZE = { sm: 24, md: 32, lg: 40 } as const;
const FONT_SIZE = { sm: 11, md: 14, lg: 17 } as const;

/** 구성원 이니셜 아바타(4.1). 색·이름은 `GET /family` 기준, 접근성 라벨은 구성원 이름. */
export function MemberAvatar({ personId, size = 'md' }: { personId: number; size?: 'sm' | 'md' | 'lg' }) {
  const scheme = useColorScheme();
  const mode = scheme === 'dark' ? 'dark' : 'light';
  const familyQ = useFamilyMembers();
  const member = familyQ.data?.find((m) => m.personId === personId);
  const dim = SIZE[size];

  if (!member) {
    return <View style={[styles.circle, { width: dim, height: dim, borderRadius: dim / 2, backgroundColor: 'transparent' }]} />;
  }

  const swatch = MemberPalette[member.color][mode];

  return (
    <View
      style={[styles.circle, { width: dim, height: dim, borderRadius: dim / 2, backgroundColor: swatch.bg }]}
      accessibilityLabel={member.name}>
      <Text style={{ color: swatch.text, fontSize: FONT_SIZE[size], fontWeight: '700' }}>{member.name.charAt(0)}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  circle: { alignItems: 'center', justifyContent: 'center' },
});
