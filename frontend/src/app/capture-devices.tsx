import { useState } from 'react';
import { ActivityIndicator, Platform, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { format } from 'date-fns';

import { Button, BottomSheetModal, Chip, EmptyState, ListRow, TextField } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import {
  useCaptureDevices,
  useCreateCaptureDevice,
  useRevokeCaptureDevice,
  type CaptureDevice,
  type CaptureDeviceCreateResult,
  type CapturePlatform,
} from '@/api/capture';
import { useToastStore } from '@/store/toast';
import { confirmAsync } from '@/lib/confirm';

const PLATFORM_OPTIONS: { value: CapturePlatform; label: string }[] = [
  { value: 'ANDROID', label: 'Android' },
  { value: 'IOS', label: 'iPhone' },
];

/**
 * architecture/53 §1.2·§1.4 — 결제 알림 자동 연동 기기 설정. 폰(단축어/MacroDroid 등, 원안 §8)이
 * 알림을 보낼 때 쓸 기기 토큰을 발급·조회·폐기한다. 평문 토큰은 발급 직후 한 번만 보인다.
 */
export default function CaptureDevicesScreen() {
  const theme = useTheme();
  const router = useRouter();
  const devicesQ = useCaptureDevices();
  const createMut = useCreateCaptureDevice();
  const revokeMut = useRevokeCaptureDevice();

  const [open, setOpen] = useState(false);
  const [name, setName] = useState('');
  const [platform, setPlatform] = useState<CapturePlatform>('ANDROID');
  const [error, setError] = useState<string | null>(null);
  const [issued, setIssued] = useState<CaptureDeviceCreateResult | null>(null);

  const openCreate = () => {
    setName('');
    setPlatform('ANDROID');
    setError(null);
    setOpen(true);
  };

  const save = async () => {
    if (!name.trim()) {
      setError('기기 이름을 입력하세요.');
      return;
    }
    try {
      const result = await createMut.mutateAsync({ name: name.trim(), platform });
      setOpen(false);
      setIssued(result);
    } catch (e) {
      setError(e instanceof Error ? e.message : '기기 등록에 실패했습니다.');
    }
  };

  const revoke = async (device: CaptureDevice) => {
    if (await confirmAsync(`'${device.name}' 기기를 폐기할까요? 이 기기로는 더 이상 알림을 보낼 수 없어요.`, '폐기')) {
      await revokeMut.mutateAsync(device.id);
    }
  };

  const devices = devicesQ.data ?? [];

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['bottom']}>
      <ScrollView contentContainerStyle={styles.scroll}>
        <ListRow
          title="받은 알림 보기"
          subtitle="이 기기들이 보낸 알림 원문 목록"
          onPress={() => router.push('/capture-notifications' as never)}
          trailing={<Ionicons name="chevron-forward" size={18} color={theme.textMuted} />}
        />

        <View style={styles.headRow}>
          <Text style={[styles.sectionTitle, { color: theme.textSecondary }]}>등록된 기기</Text>
          <Button label="＋ 기기 추가" size="sm" variant="outline" onPress={openCreate} />
        </View>

        {devicesQ.isLoading ? (
          <ActivityIndicator />
        ) : devices.length === 0 ? (
          <EmptyState text="등록된 기기가 없어요. 결제 알림을 자동으로 받으려면 폰에 기기 토큰을 설정하세요." />
        ) : (
          <View style={styles.list}>
            {devices.map((d) => (
              <DeviceRow key={d.id} device={d} onRevoke={() => revoke(d)} />
            ))}
          </View>
        )}
      </ScrollView>

      <BottomSheetModal visible={open} onClose={() => setOpen(false)} title="기기 추가">
        <TextField label="기기 이름" value={name} onChangeText={setName} placeholder="예) 내 폰" />
        <Text style={[styles.label, { color: theme.textSecondary }]}>플랫폼</Text>
        <View style={styles.chipRow}>
          {PLATFORM_OPTIONS.map((o) => (
            <Chip key={o.value} label={o.label} selected={platform === o.value} onPress={() => setPlatform(o.value)} />
          ))}
        </View>
        {error && <Text style={{ color: theme.danger, fontSize: 14, marginTop: 4 }}>{error}</Text>}
        <View style={styles.modalActions}>
          <Button label="취소" variant="outline" onPress={() => setOpen(false)} style={styles.flexBtn} />
          <Button label="등록" onPress={save} loading={createMut.isPending} disabled={createMut.isPending} style={styles.flexBtn} />
        </View>
      </BottomSheetModal>

      <IssuedTokenModal result={issued} onClose={() => setIssued(null)} />
    </SafeAreaView>
  );
}

function DeviceRow({ device, onRevoke }: { device: CaptureDevice; onRevoke: () => void }) {
  const lastSeen = device.lastSeenAt ? format(new Date(device.lastSeenAt), 'MM/dd HH:mm') : '아직 없음';
  const subtitle = `${device.platform === 'IOS' ? 'iPhone' : 'Android'} · 마지막 수신 ${lastSeen}`;
  return (
    <ListRow
      title={device.isRevoked ? `${device.name} (폐기됨)` : device.name}
      subtitle={subtitle}
      trailing={
        device.isRevoked ? null : (
          <Button label="폐기" size="sm" variant="danger" onPress={onRevoke} />
        )
      }
    />
  );
}

/** 발급 직후에만 평문 토큰을 보여준다 — 닫으면 다시 볼 방법이 없다는 점을 분명히 안내한다. */
function IssuedTokenModal({ result, onClose }: { result: CaptureDeviceCreateResult | null; onClose: () => void }) {
  const theme = useTheme();
  const showToast = useToastStore((s) => s.showToast);

  const copy = async () => {
    if (!result) return;
    if (Platform.OS === 'web' && typeof navigator !== 'undefined' && navigator.clipboard) {
      await navigator.clipboard.writeText(result.token);
      showToast({ message: '복사했어요' });
    } else {
      showToast({ message: '토큰을 길게 눌러 복사하세요' });
    }
  };

  return (
    <BottomSheetModal visible={!!result} onClose={onClose} title="기기 토큰 발급됨">
      <Text style={[styles.warn, { color: theme.danger }]}>
        지금만 보여요. 닫으면 다시 볼 수 없으니 바로 복사해서 폰 설정(단축어·MacroDroid)에 붙여넣으세요.
      </Text>
      <Text selectable style={[styles.tokenBox, { color: theme.text, backgroundColor: theme.surface, borderColor: theme.grid }]}>
        {result?.token}
      </Text>
      <View style={styles.modalActions}>
        <Button label="복사" variant="outline" onPress={copy} style={styles.flexBtn} />
        <Button label="확인했어요" onPress={onClose} style={styles.flexBtn} />
      </View>
    </BottomSheetModal>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  scroll: { padding: Spacing.three, gap: Spacing.three, paddingBottom: 96 },
  headRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', marginTop: Spacing.two },
  sectionTitle: { fontSize: 13, fontWeight: '600' },
  list: { gap: Spacing.two },
  label: { fontSize: 13, fontWeight: '600', marginTop: 6 },
  chipRow: { flexDirection: 'row', gap: Spacing.two, marginTop: 4 },
  modalActions: { flexDirection: 'row', gap: 12, marginTop: 14 },
  flexBtn: { flex: 1 },
  warn: { fontSize: 13, lineHeight: 19, marginBottom: 8 },
  tokenBox: { fontSize: 13, fontFamily: Platform.OS === 'web' ? 'monospace' : undefined, padding: 12, borderWidth: 1, borderRadius: 10 },
});
