import { useMemo } from 'react';
import { Platform, Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { usePathname, useRouter } from 'expo-router';
import { format, parse } from 'date-fns';
import { ko } from 'date-fns/locale';

import { formatEventPeriod } from '@/components/event/format';
import { BottomSheetModal } from '@/components/ui/BottomSheetModal';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useQuickAddStore } from '@/store/quickAdd';
import { useEventCreateStore } from '@/store/eventCreate';
import { useToastStore } from '@/store/toast';
import { useCollection, useLinkCollectionItems } from '@/api/collection';
import { uploadPhoto } from '@/api/photo';
import { pickImagesWeb } from '@/lib/pickImage';
import { getLastQuickAdd, setLastQuickAdd, type QuickAddKind } from '@/lib/prefs';

type TileKey = QuickAddKind | 'PHOTO_ONLY';
type Tile = { key: TileKey; label: string; subtitle: string; icon: keyof typeof Ionicons.glyphMap };

const EXPENSE: Tile = { key: 'EXPENSE', label: '지출', subtitle: '금액 · 계좌', icon: 'cash-outline' };
const SCHEDULE: Tile = { key: 'SCHEDULE', label: '일정', subtitle: '날짜 · 참여자', icon: 'calendar-outline' };
const DIARY: Tile = { key: 'DIARY', label: '기록', subtitle: '사진 · 글', icon: 'image-outline' };
const EVENT: Tile = { key: 'EVENT', label: '이벤트', subtitle: '여행·행사 묶기', icon: 'sparkles-outline' };
/** [X17] 웹에서만 — 이벤트 문맥 타일 줄 끝에만 붙는다(§2.6). */
const PHOTO_ONLY: Tile = { key: 'PHOTO_ONLY', label: '사진만', subtitle: '갤러리에서 고르기', icon: 'images-outline' };

const ROUTE: Record<'EXPENSE' | 'SCHEDULE' | 'DIARY', string> = {
  EXPENSE: '/transaction/new',
  SCHEDULE: '/schedule/new',
  DIARY: '/diary/new',
};

type Context = { title: string; tiles: Tile[] };

/**
 * 현재 위치에 따라 맨 앞 타일을 정한다(13번 §5.3, 18번 §2.5). 날짜 문맥(`dateCtx`, UX-6b Z12)이
 * 이벤트 문맥(`collectionId`, X20)보다 우선 — 캘린더 날짜 섹션/패널의 "＋ 추가"가 연다. 둘 다 없고
 * `/calendar` 경로이면(Z17) 세그먼트와 무관하게 항상 [일정][기록][지출][이벤트] 순이다.
 */
function resolveContext(pathname: string, collectionId: number | null, dateCtx: string | null): Context {
  if (dateCtx != null) {
    return { title: '이 날짜에 추가', tiles: [EXPENSE, SCHEDULE, DIARY] };
  }
  if (collectionId != null) {
    const tiles = Platform.OS === 'web' ? [EXPENSE, SCHEDULE, DIARY, PHOTO_ONLY] : [EXPENSE, SCHEDULE, DIARY];
    return { title: '이 이벤트에 추가', tiles };
  }
  if (pathname.startsWith('/ledger')) {
    return { title: '빠른 추가', tiles: [EXPENSE, SCHEDULE, DIARY, EVENT] };
  }
  if (pathname.startsWith('/calendar')) {
    return { title: '빠른 추가', tiles: [SCHEDULE, DIARY, EXPENSE, EVENT] };
  }
  // 홈·그 외: 마지막으로 쓴 항목이 맨 앞.
  const base = [EXPENSE, SCHEDULE, DIARY, EVENT];
  const last = getLastQuickAdd();
  const leading = last ? base.find((t) => t.key === last) : undefined;
  const tiles = leading ? [leading, ...base.filter((t) => t.key !== leading.key)] : base;
  return { title: '빠른 추가', tiles };
}

/** ＋ 빠른 추가 시트(A5·A6, 18번 §2.5, UX-5 X20). 셸에 한 번만 렌더한다. */
export function QuickAddSheet() {
  const theme = useTheme();
  const router = useRouter();
  const pathname = usePathname();
  const visible = useQuickAddStore((s) => s.visible);
  const storeCollectionId = useQuickAddStore((s) => s.collectionId);
  const dateCtx = useQuickAddStore((s) => s.date);
  const close = useQuickAddStore((s) => s.close);
  const openEventCreate = useEventCreateStore((s) => s.open);
  const showToast = useToastStore((s) => s.showToast);
  const linkMut = useLinkCollectionItems();

  // X20: 문맥 우선순위 — 스토어 collectionId(이벤트 상세의 "＋ 이 이벤트에 추가") → 경로(`/collection/:id`,
  // 모바일·태블릿 전체화면). 데스크톱 2단은 경로가 `/events`라 스토어가 있어야만 문맥을 알 수 있다.
  // Z12: 날짜 문맥은 스토어(`openForDate`)에만 있다 — `/calendar`는 선택한 날짜를 경로에 싣지 않는다.
  const pathMatch = pathname.match(/^\/collection\/(\d+)/);
  const collectionId = dateCtx == null ? (storeCollectionId ?? (pathMatch ? Number(pathMatch[1]) : null)) : null;
  const collectionQ = useCollection(collectionId ?? -1);

  const { title, tiles } = useMemo(
    () => resolveContext(pathname, collectionId, dateCtx),
    [pathname, collectionId, dateCtx],
  );

  const eventPeriod = collectionQ.data ? formatEventPeriod(collectionQ.data.startedAt, collectionQ.data.endedAt) : null;
  const dateLabel = dateCtx ? format(parse(dateCtx, 'yyyy-MM-dd', new Date()), 'M월 d일 (E)', { locale: ko }) : null;
  const heading = dateCtx != null ? `${dateLabel}에 추가` : collectionId != null ? `${collectionQ.data?.name ?? '이벤트'}에 추가` : title;
  const guidance =
    collectionId != null
      ? `이벤트가 자동으로 연결돼요.${eventPeriod ? ` 날짜는 ${eventPeriod} 안에서 골라요.` : ''}`
      : '무엇을 추가할까요?';

  /** [architecture/57 P1] 시트가 바로 닫혀 화면상 진행 신호가 없던 경로 — 순차 업로드로 바꿔
   * 장마다 토스트로 진행 카운트를 보여준다. 한 장이 실패해도 나머지는 계속 올리고, 끝나면
   * 성공한 사진만 연결 + 집계 토스트를 보여준다. */
  const pickPhotoOnly = async () => {
    if (collectionId == null) return;
    const files = await pickImagesWeb();
    if (files.length === 0) return;
    close();

    const total = files.length;
    const photoIds: number[] = [];
    let failedCount = 0;
    let missingTakenAt = false;
    for (let i = 0; i < total; i++) {
      try {
        const photo = await uploadPhoto(files[i], null);
        photoIds.push(photo.id);
        if (!photo.takenAt) missingTakenAt = true;
      } catch {
        failedCount++;
      }
      showToast({ message: `사진 업로드 중 (${i + 1}/${total})` });
    }

    try {
      if (photoIds.length > 0) {
        await linkMut.mutateAsync({ id: collectionId, body: { photoIds } });
      }
    } catch (e) {
      showToast({ message: e instanceof Error ? e.message : '사진 연결에 실패했습니다.' });
      return;
    }

    const summary = failedCount === 0 ? `사진 ${total}장을 올렸어요.` : `사진 ${total}장 중 ${failedCount}장을 올리지 못했어요.`;
    showToast({ message: missingTakenAt ? `${summary} 촬영 시각이 없는 사진은 타임라인에 보이지 않아요.` : summary });
  };

  const handlePress = (tile: Tile) => {
    if (tile.key === 'EVENT') {
      close();
      openEventCreate();
      return;
    }
    if (tile.key === 'PHOTO_ONLY') {
      void pickPhotoOnly();
      return;
    }
    close();
    setLastQuickAdd(tile.key);
    const base = ROUTE[tile.key];
    const target =
      dateCtx != null ? `${base}?date=${dateCtx}` : collectionId != null ? `${base}?collectionId=${collectionId}` : base;
    router.push(target as never);
  };

  // BottomSheetModal 을 항상 마운트해 두고 자기 visible prop으로 닫힘 애니메이션을 재생하게 한다
  // (여기서 조기에 return null 하면 애니메이션 없이 즉시 사라진다).
  return (
    <BottomSheetModal visible={visible} onClose={close} title={heading}>
      <Text style={[styles.subtitle, { color: theme.textSecondary }]}>{guidance}</Text>
      <View style={styles.grid}>
        {tiles.map((tile, i) => {
          const hot = i === 0;
          return (
            <Pressable
              key={tile.key}
              accessibilityLabel={tile.label}
              hitSlop={8}
              onPress={() => handlePress(tile)}
              style={[
                styles.tile,
                {
                  // 선택 링은 primary 그대로(채움용), 바탕은 surface/surface 전수 분류 대상(시트 위 타일).
                  borderWidth: hot ? 2 : 1,
                  borderColor: hot ? theme.primary : theme.ring,
                  backgroundColor: hot ? theme.primarySurface : theme.surface,
                },
              ]}>
              <View style={[styles.iconCircle, { backgroundColor: theme.grid }]}>
                <Ionicons name={tile.icon} size={22} color={hot ? theme.primaryInk : theme.textSecondary} />
              </View>
              <Text style={[styles.tileLabel, { color: hot ? theme.primaryInk : theme.text }]}>{tile.label}</Text>
              <Text style={[styles.tileSubtitle, { color: theme.textSecondary }]}>{tile.subtitle}</Text>
            </Pressable>
          );
        })}
      </View>
    </BottomSheetModal>
  );
}

const styles = StyleSheet.create({
  subtitle: { fontSize: 12 },
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: Spacing.two },
  tile: {
    width: '47%',
    minHeight: 88,
    borderRadius: 16,
    alignItems: 'center',
    justifyContent: 'center',
    gap: Spacing.one,
    padding: 16,
  },
  iconCircle: { width: 40, height: 40, borderRadius: 20, alignItems: 'center', justifyContent: 'center' },
  tileLabel: { fontSize: 15, fontWeight: '700' },
  tileSubtitle: { fontSize: 12 },
});
