import { useMemo } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { useGlobalSearchParams, usePathname, useRouter } from 'expo-router';

import { BottomSheetModal } from '@/components/ui/BottomSheetModal';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useQuickAddStore } from '@/store/quickAdd';
import { useEventCreateStore } from '@/store/eventCreate';
import { useCachedCollection } from '@/api/collection';
import { getLastQuickAdd, setLastQuickAdd, type QuickAddKind } from '@/lib/prefs';

type Tile = { key: QuickAddKind; label: string; icon: keyof typeof Ionicons.glyphMap };

const EXPENSE: Tile = { key: 'EXPENSE', label: '지출', icon: 'cash-outline' };
const SCHEDULE: Tile = { key: 'SCHEDULE', label: '일정', icon: 'calendar-outline' };
const DIARY: Tile = { key: 'DIARY', label: '기록', icon: 'image-outline' };
const EVENT: Tile = { key: 'EVENT', label: '이벤트', icon: 'sparkles-outline' };

const ROUTE: Record<'EXPENSE' | 'SCHEDULE' | 'DIARY', string> = {
  EXPENSE: '/transaction/new',
  SCHEDULE: '/schedule/new',
  DIARY: '/diary/new',
};

type Context = { title: string; tiles: Tile[]; collectionId?: number };

/** 현재 위치에 따라 맨 앞 타일을 정한다(13번 §5.3, 18번 §2.5). */
function resolveContext(pathname: string, view: string | undefined): Context {
  const collectionMatch = pathname.match(/^\/collection\/(\d+)/);
  if (collectionMatch) {
    // 이벤트 상세: 지출·일정·기록(이벤트 타일 없음), ?collectionId= 자동 채움.
    return { title: '이 이벤트에 추가', tiles: [EXPENSE, SCHEDULE, DIARY], collectionId: Number(collectionMatch[1]) };
  }
  if (pathname.startsWith('/ledger')) {
    return { title: '빠른 추가', tiles: [EXPENSE, SCHEDULE, DIARY, EVENT] };
  }
  if (pathname.startsWith('/calendar')) {
    return view === 'diary'
      ? { title: '빠른 추가', tiles: [DIARY, SCHEDULE, EXPENSE, EVENT] }
      : { title: '빠른 추가', tiles: [SCHEDULE, DIARY, EXPENSE, EVENT] };
  }
  // 홈·그 외: 마지막으로 쓴 항목이 맨 앞.
  const base = [EXPENSE, SCHEDULE, DIARY, EVENT];
  const last = getLastQuickAdd();
  const leading = last ? base.find((t) => t.key === last) : undefined;
  const tiles = leading ? [leading, ...base.filter((t) => t.key !== leading.key)] : base;
  return { title: '빠른 추가', tiles };
}

/** ＋ 빠른 추가 시트(A5·A6, 18번 §2.5). 셸에 한 번만 렌더한다. */
export function QuickAddSheet() {
  const theme = useTheme();
  const router = useRouter();
  const pathname = usePathname();
  const params = useGlobalSearchParams<{ view?: string }>();
  const visible = useQuickAddStore((s) => s.visible);
  const close = useQuickAddStore((s) => s.close);
  const openEventCreate = useEventCreateStore((s) => s.open);

  const { title, tiles, collectionId } = useMemo(
    () => resolveContext(pathname, params.view),
    [pathname, params.view],
  );
  const collection = useCachedCollection(collectionId ?? -1);
  const heading = collectionId != null ? `${collection?.name ?? '이벤트'}에 추가` : title;

  const handlePress = (tile: Tile) => {
    close();
    if (tile.key === 'EVENT') {
      openEventCreate();
      return;
    }
    setLastQuickAdd(tile.key);
    const base = ROUTE[tile.key];
    const target = collectionId != null ? `${base}?collectionId=${collectionId}` : base;
    router.push(target as never);
  };

  // BottomSheetModal 을 항상 마운트해 두고 자기 visible prop으로 닫힘 애니메이션을 재생하게 한다
  // (여기서 조기에 return null 하면 애니메이션 없이 즉시 사라진다).
  return (
    <BottomSheetModal visible={visible} onClose={close} title={heading}>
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
                  borderColor: hot ? theme.primary : theme.border,
                  backgroundColor: hot ? theme.primarySurface : theme.background,
                },
              ]}>
              <Ionicons name={tile.icon} size={26} color={hot ? theme.primary : theme.textSecondary} />
              <Text
                style={[
                  styles.tileLabel,
                  { color: hot ? theme.primary : theme.text, fontWeight: hot ? '700' : '500' },
                ]}>
                {tile.label}
              </Text>
            </Pressable>
          );
        })}
      </View>
    </BottomSheetModal>
  );
}

const styles = StyleSheet.create({
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: Spacing.two },
  tile: {
    width: '47%',
    minHeight: 88,
    borderWidth: 1,
    borderRadius: Radius.lg,
    alignItems: 'center',
    justifyContent: 'center',
    gap: Spacing.one,
  },
  tileLabel: { fontSize: 15 },
});
