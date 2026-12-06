import { type ReactNode } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Ionicons } from '@expo/vector-icons';

import { Button, SegmentedControl, Toggle, type SegmentOption } from '@/components/ui';
import { MemberPalette, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useColorScheme } from '@/hooks/use-color-scheme';
import { useSettings, useUpdateSettings, useUpdateMemberColor, type DetailLevel, type ViewMode } from '@/api/settings';
import { useFamilyMembers } from '@/api/schedule';
import { useAuthStore } from '@/store/auth';
import type { MemberColor } from '@/domain/types';

const LEVEL_OPTIONS: SegmentOption<DetailLevel>[] = [
  { value: 'FULL', label: '상세' },
  { value: 'SUMMARY', label: '요약(바쁨)' },
];
const VIEW_OPTIONS: SegmentOption<ViewMode>[] = [
  { value: 'INLINE', label: '인라인' },
  { value: 'CALENDAR', label: '캘린더' },
];

const COLOR_KEYS: MemberColor[] = ['ORANGE', 'AMBER', 'VIOLET', 'TEAL', 'ROSE', 'SKY', 'LIME', 'BROWN'];

export default function SettingsScreen() {
  const theme = useTheme();
  const settingsQ = useSettings();
  const updateMut = useUpdateSettings();

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['bottom']}>
      <View style={styles.container}>
        <SettingRow
          label="지정한 사람 일정 표시 수준"
          help='다른 구성원이 내 "지정한 사람(SHARED_PERSONAL)" 일정을 볼 때, 제목·장소를 그대로 보여줄지(상세) 또는 "바쁨"으로 가릴지(요약) 정합니다.'>
          {settingsQ.isLoading ? (
            <ActivityIndicator />
          ) : (
            <SegmentedControl
              options={LEVEL_OPTIONS}
              value={settingsQ.data?.sharedScheduleDetailLevel ?? 'FULL'}
              onChange={(v) => updateMut.mutate({ sharedScheduleDetailLevel: v })}
            />
          )}
        </SettingRow>

        <SettingRow label="가계부 기본 보기" help="가계부 화면을 열었을 때 인라인(목록)과 캘린더 중 무엇을 먼저 보여줄지 정합니다.">
          {settingsQ.isLoading ? (
            <ActivityIndicator />
          ) : (
            <SegmentedControl
              options={VIEW_OPTIONS}
              value={settingsQ.data?.ledgerDefaultView ?? 'INLINE'}
              onChange={(v) => updateMut.mutate({ ledgerDefaultView: v })}
            />
          )}
        </SettingRow>

        <SettingRow label="일정 기본 보기" help="일정 화면의 기본 보기를 정합니다.">
          {settingsQ.isLoading ? (
            <ActivityIndicator />
          ) : (
            <SegmentedControl
              options={VIEW_OPTIONS}
              value={settingsQ.data?.scheduleDefaultView ?? 'INLINE'}
              onChange={(v) => updateMut.mutate({ scheduleDefaultView: v })}
            />
          )}
        </SettingRow>

        <SettingRow label="기록 기본 보기" help="기록 화면의 기본 보기를 정합니다.">
          {settingsQ.isLoading ? (
            <ActivityIndicator />
          ) : (
            <SegmentedControl
              options={VIEW_OPTIONS}
              value={settingsQ.data?.diaryDefaultView ?? 'INLINE'}
              onChange={(v) => updateMut.mutate({ diaryDefaultView: v })}
            />
          )}
        </SettingRow>

        {updateMut.isPending && <Text style={{ color: theme.textSecondary, fontSize: 13 }}>저장 중…</Text>}
        {updateMut.isError && (
          <Text style={{ color: theme.danger, fontSize: 13 }}>
            {updateMut.error instanceof Error ? updateMut.error.message : '저장에 실패했습니다.'}
          </Text>
        )}

        <MemberColorSection />
        <ShareLedgerSection />
      </View>
    </SafeAreaView>
  );
}

/** 구성원 색(S2). 8칩, 내 실제 색(`GET /family`) 강조, 다른 구성원이 쓰는 색은 비활성. */
function MemberColorSection() {
  const theme = useTheme();
  const scheme = useColorScheme();
  const mode = scheme === 'dark' ? 'dark' : 'light';
  const me = useAuthStore((s) => s.me);
  const familyQ = useFamilyMembers();
  const colorMut = useUpdateMemberColor();

  const myColor = familyQ.data?.find((m) => m.personId === me?.personId)?.color ?? null;

  return (
    <SettingRow label="구성원 색" help="가계부·일정에서 나를 나타내는 색입니다. 다른 구성원이 쓰는 색은 고를 수 없어요.">
      <View style={styles.colorGrid}>
        {COLOR_KEYS.map((c) => {
          const takenByName = familyQ.data?.find((m) => m.color === c && m.personId !== me?.personId)?.name ?? null;
          const mine = myColor === c;
          const swatch = MemberPalette[c][mode];
          return (
            <Pressable
              key={c}
              disabled={!!takenByName || colorMut.isPending}
              onPress={() => colorMut.mutate(c)}
              style={styles.colorChipWrap}>
              <View
                style={[
                  styles.colorSwatch,
                  { backgroundColor: swatch.bg, opacity: takenByName ? 0.35 : 1 },
                  mine && { borderWidth: 3, borderColor: theme.text },
                ]}>
                {mine && <Ionicons name="checkmark" size={18} color={swatch.text} />}
              </View>
              {takenByName && (
                <Text style={[styles.colorChipLabel, { color: theme.textMuted }]} numberOfLines={1}>
                  {takenByName}
                </Text>
              )}
            </Pressable>
          );
        })}
      </View>

      <Button
        label="기본값으로"
        variant="outline"
        onPress={() => colorMut.mutate(null)}
        disabled={colorMut.isPending || myColor == null}
        style={styles.resetBtn}
      />

      {colorMut.isError && (
        <Text style={{ color: theme.danger, fontSize: 13 }}>
          {colorMut.error instanceof Error ? colorMut.error.message : '색 변경에 실패했습니다.'}
        </Text>
      )}
    </SettingRow>
  );
}

/** 자녀 전용(S2). 꺼도 부모 계좌 거래·명시적 공개 거래는 여전히 보인다(11번 §3.3, 목업 F2·F4). */
function ShareLedgerSection() {
  const theme = useTheme();
  const role = useAuthStore((s) => s.me?.role);
  const settingsQ = useSettings();
  const updateMut = useUpdateSettings();

  if (role !== 'CHILD') return null;

  const shared = settingsQ.data?.shareLedgerWithParents ?? true;

  return (
    <View style={styles.row}>
      <View style={styles.toggleRow}>
        <Text style={[styles.label, { color: theme.text }]}>부모님께 가계부 공개</Text>
        <Toggle value={shared} onValueChange={(v) => updateMut.mutate({ shareLedgerWithParents: v })} disabled={settingsQ.isLoading} />
      </View>
      <Text style={[styles.help, { color: theme.textSecondary }]}>
        끄면: 부모님이 내 가계부를 자동으로 볼 수 없어요.{'\n'}
        그래도 보이는 것: 부모님 계좌로 쓴 내역, 부모님께 공개로 저장한 내역
      </Text>
    </View>
  );
}

function SettingRow({ label, help, children }: { label: string; help: string; children: ReactNode }) {
  const theme = useTheme();
  return (
    <View style={styles.row}>
      <Text style={[styles.label, { color: theme.text }]}>{label}</Text>
      <Text style={[styles.help, { color: theme.textSecondary }]}>{help}</Text>
      {children}
    </View>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  container: { padding: 20, gap: Spacing.five },
  row: { gap: Spacing.two },
  label: { fontSize: 15, fontWeight: '700' },
  help: { fontSize: 13, lineHeight: 19 },
  toggleRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  colorGrid: { flexDirection: 'row', flexWrap: 'wrap', gap: Spacing.three },
  colorChipWrap: { alignItems: 'center', gap: 4, width: 56 },
  colorSwatch: { width: 40, height: 40, borderRadius: 20, alignItems: 'center', justifyContent: 'center' },
  colorChipLabel: { fontSize: 11 },
  resetBtn: { alignSelf: 'flex-start', marginTop: Spacing.two, paddingHorizontal: Spacing.four },
});
