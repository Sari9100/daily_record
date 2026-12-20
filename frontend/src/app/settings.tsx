import { type ReactNode, useEffect, useRef, useState } from 'react';
import { ActivityIndicator, Platform, Pressable, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Ionicons } from '@expo/vector-icons';

import { Button, Card, SegmentedControl, TextField, Toggle, type SegmentOption } from '@/components/ui';
import { TxRow } from '@/components/ledger/TxRow';
import { MemberPalette, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useColorScheme } from '@/hooks/use-color-scheme';
import {
  useSettings,
  useUpdateSettings,
  useUpdateMemberColor,
  useUpdateNotificationSettings,
  type DetailLevel,
  type ViewMode,
} from '@/api/settings';
import { usePushConfig, useTestPush } from '@/api/push';
import { useAccounts, useTransactions } from '@/api/ledger';
import { useFamilyMembers } from '@/api/schedule';
import { useAuthStore } from '@/store/auth';
import { useToastStore } from '@/store/toast';
import { confirmAsync } from '@/lib/confirm';
import { visibleTo } from '@/lib/visibleTo';
import { disablePush, enablePush, getPushState, pushSupport, type PushState } from '@/lib/push';
import {
  getDisplayScaleKey,
  isMobileWeb,
  setDisplayScaleKey,
  type DisplayScaleKey,
} from '@/lib/displayScale';
import type { MemberColor } from '@/domain/types';
import type { StatsBasis } from '@/domain/ledger';

const LEVEL_OPTIONS: SegmentOption<DetailLevel>[] = [
  { value: 'FULL', label: '상세' },
  { value: 'SUMMARY', label: '요약(바쁨)' },
];
const VIEW_OPTIONS: SegmentOption<ViewMode>[] = [
  { value: 'INLINE', label: '인라인' },
  { value: 'CALENDAR', label: '캘린더' },
];
const BASIS_OPTIONS: SegmentOption<StatsBasis>[] = [
  { value: 'ACCOUNT_OWNER', label: '내 계좌 기준' },
  { value: 'ACTOR', label: '내가 쓴 것 기준' },
];
const DISPLAY_SCALE_OPTIONS: SegmentOption<DisplayScaleKey>[] = [
  { value: 'normal', label: '보통' },
  { value: 'large', label: '크게' },
  { value: 'xlarge', label: '아주 크게' },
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

        <SettingRow label="통계 기본 기준" help="내 계좌 기준: 다른 사람이 내 계좌로 쓴 것도 포함돼요.">
          {settingsQ.isLoading ? (
            <ActivityIndicator />
          ) : (
            <SegmentedControl
              options={BASIS_OPTIONS}
              value={settingsQ.data?.statsDefaultBasis ?? 'ACCOUNT_OWNER'}
              onChange={(v) => updateMut.mutate({ statsDefaultBasis: v })}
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
        <DisplayScaleSection />
        <NotificationSection />
        <ShareLedgerSection />
      </View>
    </SafeAreaView>
  );
}

/**
 * UX-B B7(architecture/48) — 휴대폰 웹에서만 보인다(B2와 같은 조건). 배율을 바꾸면 메타를 즉시
 * 다시 계산하는 대신 새로고침한다(B6 — 런타임 메타 교체만으로는 레이아웃이 안 따라올 위험이 있어서).
 */
function DisplayScaleSection() {
  const [value, setValue] = useState<DisplayScaleKey>(() => getDisplayScaleKey());
  const visible = isMobileWeb();

  if (!visible) return null;

  const handleChange = (next: DisplayScaleKey) => {
    setValue(next);
    setDisplayScaleKey(next);
    if (typeof window !== 'undefined') window.location.reload();
  };

  return (
    <SettingRow label="화면 크기" help="글자·아이콘·여백을 함께 키워요">
      <SegmentedControl options={DISPLAY_SCALE_OPTIONS} value={value} onChange={handleChange} />
    </SettingRow>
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

/** [S5 N13] 공유 계좌 사용 알림 토글 + 금액 하한(비우면 모두 알림). */
function NotificationSection() {
  const theme = useTheme();
  const settingsQ = useSettings();
  const updateMut = useUpdateNotificationSettings();
  const [minAmountText, setMinAmountText] = useState('');
  const seededRef = useRef(false);

  useEffect(() => {
    if (!seededRef.current && settingsQ.data) {
      setMinAmountText(settingsQ.data.notifyMinAmount != null ? String(settingsQ.data.notifyMinAmount) : '');
      seededRef.current = true;
    }
  }, [settingsQ.data]);

  const notifyOn = settingsQ.data?.notifySharedSpend ?? true;
  // [UX-9 W19, N-4a] 다른 알림 토글을 바꿀 때도 이 값들을 항상 같이 보낸다(안 보내면 초기화될 수 있어서).
  const notifyCommentsOn = settingsQ.data?.notifyComments ?? true;
  const notifyDailyBriefOn = settingsQ.data?.notifyDailyBrief ?? true;

  const toggle = (next: boolean) => {
    updateMut.mutate({
      notifySharedSpend: next,
      notifyMinAmount: minAmountText === '' ? null : Number(minAmountText),
      notifyComments: notifyCommentsOn,
      notifyDailyBrief: notifyDailyBriefOn,
    });
  };

  const changeMinAmount = (text: string) => {
    const digits = text.replace(/[^0-9]/g, '');
    setMinAmountText(digits);
    updateMut.mutate({
      notifySharedSpend: notifyOn,
      notifyMinAmount: digits === '' ? null : Number(digits),
      notifyComments: notifyCommentsOn,
      notifyDailyBrief: notifyDailyBriefOn,
    });
  };

  const toggleComments = (next: boolean) => {
    updateMut.mutate({
      notifySharedSpend: notifyOn,
      notifyMinAmount: minAmountText === '' ? null : Number(minAmountText),
      notifyComments: next,
      notifyDailyBrief: notifyDailyBriefOn,
    });
  };

  const toggleDailyBrief = (next: boolean) => {
    updateMut.mutate({
      notifySharedSpend: notifyOn,
      notifyMinAmount: minAmountText === '' ? null : Number(minAmountText),
      notifyComments: notifyCommentsOn,
      notifyDailyBrief: next,
    });
  };

  return (
    <SettingRow label="알림" help="공유받은 계좌로 가족이 지출하면 알려줘요. 하한을 두면 작은 지출은 알리지 않아요(한도 경고는 항상 와요).">
      <View style={styles.toggleRow}>
        <Text style={[styles.label, { color: theme.text }]}>공유 계좌 사용 알림</Text>
        <Toggle value={notifyOn} onValueChange={toggle} disabled={settingsQ.isLoading || updateMut.isPending} />
      </View>
      <TextField
        label="N원 이상만 알림(비우면 모두)"
        value={minAmountText}
        onChangeText={changeMinAmount}
        keyboardType="number-pad"
        placeholder="예: 5000"
        editable={notifyOn}
      />
      <View style={[styles.toggleRow, styles.toggleRowGap]}>
        <Text style={[styles.label, { color: theme.text }]}>코멘트 알림</Text>
        <Toggle value={notifyCommentsOn} onValueChange={toggleComments} disabled={settingsQ.isLoading || updateMut.isPending} />
      </View>
      <Text style={[styles.help, { color: theme.textSecondary }]}>내 항목에 코멘트가 달리거나 나를 언급하면 알려요</Text>

      <View style={styles.sectionGap}>
        <PushSection />
      </View>

      <View style={[styles.toggleRow, styles.toggleRowGap]}>
        <Text style={[styles.label, { color: theme.text }]}>아침 8시 오늘 일정</Text>
        <Toggle value={notifyDailyBriefOn} onValueChange={toggleDailyBrief} disabled={settingsQ.isLoading || updateMut.isPending} />
      </View>
      <Text style={[styles.help, { color: theme.textSecondary }]}>
        오늘 일정이 있으면 아침 8시에 알려요. 이 기기에서 푸시 받기가 켜져 있어야 해요
      </Text>
    </SettingRow>
  );
}

/**
 * [N-4a P20·P21] "이 기기에서 푸시 받기" + 테스트 알림. 네이티브(APK)는 아직 지원하지 않는다(N-4b) —
 * 안내 한 줄만 보인다. 기기 상태(지원 여부·권한·구독 여부)는 전부 브라우저에서 직접 읽는다.
 */
function PushSection() {
  const theme = useTheme();
  const showToast = useToastStore((s) => s.showToast);
  const configQ = usePushConfig();
  const testMut = useTestPush();
  const [state, setState] = useState<PushState>({ permission: 'unsupported', subscribed: false });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const refreshState = async () => {
    setState(await getPushState());
  };

  useEffect(() => {
    if (Platform.OS === 'web') void refreshState();
  }, []);

  if (Platform.OS !== 'web') {
    return <Text style={[styles.help, { color: theme.textSecondary }]}>앱 푸시는 다음 업데이트에서 지원해요</Text>;
  }

  const support = pushSupport();
  const canEnable = support === 'supported' && state.permission !== 'denied' && (configQ.data?.enabled ?? false);
  const disabledReason = !state.subscribed && !canEnable
    ? support === 'unsupported'
      ? '이 브라우저는 푸시를 지원하지 않아요'
      : support === 'ios-needs-home-screen'
        ? 'iPhone은 홈 화면에 추가한 앱에서 켤 수 있어요'
        : state.permission === 'denied'
          ? '알림이 차단돼 있어요. 기기 설정에서 허용해 주세요'
          : '지금은 푸시를 쓸 수 없어요'
    : null;

  // [탭 핸들러 안에서만 Notification.requestPermission 호출 — lib/push.ts enablePush 주석 참고]
  const handleToggle = async (next: boolean) => {
    setError(null);
    setBusy(true);
    try {
      if (next) {
        if (!configQ.data?.vapidPublicKey) throw new Error('지금은 푸시를 쓸 수 없어요.');
        await enablePush(configQ.data.vapidPublicKey);
      } else {
        await disablePush();
      }
      await refreshState();
    } catch (e) {
      setError(e instanceof Error ? e.message : '설정을 바꾸지 못했어요.');
    } finally {
      setBusy(false);
    }
  };

  const handleTest = async () => {
    try {
      await testMut.mutateAsync();
      showToast({ message: '보냈어요' });
    } catch (e) {
      showToast({ message: e instanceof Error ? e.message : '테스트 알림을 보내지 못했어요.' });
    }
  };

  return (
    <View>
      <View style={styles.toggleRow}>
        <Text style={[styles.label, { color: theme.text }]}>이 기기에서 푸시 받기</Text>
        <Toggle value={state.subscribed} onValueChange={handleToggle} disabled={busy || (!state.subscribed && !canEnable)} />
      </View>
      {disabledReason && <Text style={[styles.help, { color: theme.textSecondary }]}>{disabledReason}</Text>}
      {error && <Text style={{ color: theme.danger, fontSize: 13 }}>{error}</Text>}
      {state.subscribed && (
        <Button
          label="테스트 알림 보내기"
          variant="outline"
          size="sm"
          onPress={handleTest}
          loading={testMut.isPending}
          disabled={testMut.isPending}
          style={styles.testBtn}
        />
      )}
    </View>
  );
}

/** 자녀 전용(S2). 꺼도 부모 계좌 거래·명시적 공개 거래는 여전히 보인다(11번 §3.3, 목업 F2·F4). */
/** 부모님께 가계부 공개(자녀만, F2·F4). architecture/26 §3 — 운영 가족에 자녀 계정이 없어 사용자 확인은 생략(§7-5). */
function ShareLedgerSection() {
  const theme = useTheme();
  const me = useAuthStore((s) => s.me);
  const settingsQ = useSettings();
  const updateMut = useUpdateSettings();
  const familyQ = useFamilyMembers();
  const accountsQ = useAccounts();
  const previewQ = useTransactions({ view: 'WRITTEN_BY_ME', page: 0, size: 1 });
  const [previewOpen, setPreviewOpen] = useState(false);

  if (me?.role !== 'CHILD') return null;

  const shared = settingsQ.data?.shareLedgerWithParents ?? true;

  const handleToggle = async (next: boolean) => {
    if (shared && !next) {
      const ok = await confirmAsync(
        '부모님께 공개를 끌까요?\n' +
          '끄면 부모님이 내 계좌와 거래를 볼 수 없어요. 단, 이런 내역은 계속 보여요.\n' +
          "· 부모님 계좌로 쓴 내역\n· 내가 '부모님'으로 공개한 거래\n" +
          '부모님에게 알림은 가지 않아요. 가족 화면에 "비공개"로 표시돼요.',
        '끄기',
      );
      if (!ok) return; // 취소 — 토글은 켜진 상태 그대로.
    }
    updateMut.mutate({ shareLedgerWithParents: next });
  };

  const previewTx = previewQ.data?.content[0] ?? null;
  const previewTxAccounts = (accountsQ.data ?? []).filter(
    (a) => a.id === previewTx?.sourceAccount?.id || a.id === previewTx?.targetAccount?.id,
  );
  // §3.7: 부모 시점에서 이 거래가 실제로 보이는지 — "나"를 자녀로 두고 R2·R3·R5 판정(근사, visibleTo.ts 문서 참조).
  const visibleToParent =
    !me || !previewTx
      ? false
      : visibleTo({
          me: { personId: me.personId, name: me.name, role: me.role },
          members: (familyQ.data ?? []).map((m) => ({ personId: m.personId, name: m.name, role: m.role })),
          visibility: previewTx.visibility ?? 'PRIVATE',
          accounts: previewTxAccounts.map((a) => ({ ownerPersonId: a.ownerPersonId, relation: a.relation })),
          myShareLedgerWithParents: shared,
        }).reasons.length > 0;

  return (
    <View style={styles.shareSection}>
      <Card>
        <View style={styles.toggleRow}>
          <View style={styles.grow}>
            <Text style={[styles.label, { color: theme.text }]}>부모님께 내 가계부 공개</Text>
            <Text style={[styles.statusText, { color: theme.textSecondary }]}>현재: {shared ? '공개 중' : '비공개'}</Text>
          </View>
          <Toggle value={shared} onValueChange={handleToggle} disabled={settingsQ.isLoading || updateMut.isPending} />
        </View>
        <View style={[styles.sep, { backgroundColor: theme.grid }]} />
        <Text style={[styles.help, { color: theme.text }]}>켜 두면 부모님이 내 계좌와 거래(결제 계좌 포함)를 볼 수 있어요.</Text>
        <Text style={[styles.helpMuted, { color: theme.textSecondary }]}>꺼도 이런 내역은 계속 보여요</Text>
        <View style={styles.bulletList}>
          <Text style={[styles.bullet, { color: theme.textSecondary }]}>· 부모님 계좌로 쓴 내역</Text>
          <Text style={[styles.bullet, { color: theme.textSecondary }]}>· 내가 '부모님'으로 공개한 거래</Text>
        </View>
        <Button
          label="부모님에게 이렇게 보여요 ▸"
          size="sm"
          variant="outline"
          onPress={() => setPreviewOpen((v) => !v)}
          style={styles.previewBtn}
        />
      </Card>

      {previewOpen && (
        <Card title="부모님 화면 미리보기">
          {previewQ.isLoading ? (
            <ActivityIndicator />
          ) : !previewTx ? (
            <Text style={{ color: theme.textSecondary, fontSize: 14 }}>아직 쓴 거래가 없어요.</Text>
          ) : visibleToParent ? (
            // myPersonId=-1(부모가 아닌 값) — "{내 이름}{조사} 사용"이 보이도록 작성자≠뷰어로 만든다.
            <TxRow t={previewTx} accounts={accountsQ.data ?? []} myPersonId={-1} members={familyQ.data} />
          ) : (
            <Text style={{ color: theme.textSecondary, fontSize: 14 }}>지금 설정에서는 부모님께 이 거래가 보이지 않아요.</Text>
          )}
        </Card>
      )}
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
  toggleRowGap: { marginTop: Spacing.three },
  sectionGap: { marginTop: Spacing.three, gap: Spacing.two },
  testBtn: { marginTop: Spacing.two, alignSelf: 'flex-start' },
  colorGrid: { flexDirection: 'row', flexWrap: 'wrap', gap: Spacing.three },
  colorChipWrap: { alignItems: 'center', gap: 4, width: 56 },
  colorSwatch: { width: 40, height: 40, borderRadius: 20, alignItems: 'center', justifyContent: 'center' },
  colorChipLabel: { fontSize: 11 },
  resetBtn: { alignSelf: 'flex-start', marginTop: Spacing.two, paddingHorizontal: Spacing.four },
  shareSection: { gap: Spacing.two },
  grow: { flex: 1, gap: 2 },
  statusText: { fontSize: 13 },
  sep: { height: 1, marginVertical: Spacing.two },
  helpMuted: { fontSize: 13, marginTop: Spacing.two },
  bulletList: { marginTop: 4, gap: 2 },
  bullet: { fontSize: 13 },
  previewBtn: { marginTop: Spacing.three, alignSelf: 'stretch' },
});
