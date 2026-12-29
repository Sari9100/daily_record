import { useCallback, useEffect, useRef, useState } from 'react';
import { FlatList, Modal, Platform, Pressable, StyleSheet, Text, View, Image } from 'react-native';
import type { LayoutChangeEvent, NativeSyntheticEvent, NativeScrollEvent } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { useQueryClient } from '@tanstack/react-query';
import { Ionicons } from '@expo/vector-icons';
import { format, parseISO } from 'date-fns';

import { Button } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { mediaUrl } from '@/domain/config';
import { confirmAsync } from '@/lib/confirm';
import { useCollection, useSetCover } from '@/api/collection';
import { useDeletePhoto } from '@/api/photo';
import { useToastStore } from '@/store/toast';
import { usePhotoViewerStore, type ViewerPhoto } from '@/store/photoViewer';

/** [V6] 촬영 시각이 있으면 "yyyy.MM.dd HH:mm 촬영", 없으면 "촬영 시각 없음"(올린 시각을 촬영으로 말하지 않는다, HF-3과 같은 원칙). */
function takenAtLabel(takenAt: string | null | undefined): string {
  if (!takenAt) return '촬영 시각 없음';
  return format(parseISO(takenAt), 'yyyy.MM.dd HH:mm') + ' 촬영';
}

/** [architecture/58 P1] 캘린더 사진의 `id`는 `useCalendarMonth.ts`가 만든 합성 키("d-{diaryId}-{photoId}"
 * 또는 "p-{photoId}")라 실제 photoId가 아니다 — 끝 세그먼트가 항상 실제 photoId이므로 그걸로 복원한다.
 * 기록/이벤트 context는 이미 숫자 photoId 그대로라 그냥 돌려준다. */
function resolvePhotoId(id: number | string): number | null {
  if (typeof id === 'number') return id;
  const parsed = Number(id.split('-').pop());
  return Number.isFinite(parsed) ? parsed : null;
}

/**
 * [UX-D V1~V8] 공용 전체화면 사진 뷰어. 셸에 1회 마운트(`AppTabBar`의 overlays)하고
 * `usePhotoViewerStore.open(photos, index, context)`로 연다. 손가락 확대(핀치 줌)는 범위 밖(V2) —
 * 화면에 맞춰 `contain`으로만 보여준다.
 */
export function PhotoViewer() {
  const { visible, photos, index, context, setIndex, close, removePhoto } = usePhotoViewerStore();
  const listRef = useRef<FlatList<ViewerPhoto>>(null);
  const router = useRouter();
  const qc = useQueryClient();
  const deleteMut = useDeletePhoto();
  const showToast = useToastStore((s) => s.showToast);
  // [F2, problems/47] 가로 FlatList의 교차축(세로) 크기는 react-native-web에서 저절로 정해지지
  // 않는다 — `height: '100%'`가 0/auto로 계산돼 검은 화면만 보이는 원인. onLayout으로 이 영역의
  // 실제 width/height를 재서 페이지·이미지에 숫자로 넘긴다. 재기 전에는 목록을 그리지 않는다.
  const [listSize, setListSize] = useState<{ width: number; height: number } | null>(null);

  const onListLayout = useCallback((e: LayoutChangeEvent) => {
    const { width, height } = e.nativeEvent.layout;
    setListSize((prev) => (prev && prev.width === width && prev.height === height ? prev : { width, height }));
  }, []);

  const goTo = useCallback(
    (next: number) => {
      const clamped = Math.max(0, Math.min(photos.length - 1, next));
      setIndex(clamped);
      listRef.current?.scrollToIndex({ index: clamped, animated: true });
    },
    [photos.length, setIndex],
  );

  // [V1] 웹 키보드 ←/→/Esc.
  useEffect(() => {
    if (!visible || Platform.OS !== 'web' || typeof window === 'undefined') return undefined;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') close();
      else if (e.key === 'ArrowLeft') goTo(index - 1);
      else if (e.key === 'ArrowRight') goTo(index + 1);
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [visible, index, goTo, close]);

  if (!visible || photos.length === 0) {
    return null;
  }

  const current = photos[index];

  const onMomentumScrollEnd = (e: NativeSyntheticEvent<NativeScrollEvent>) => {
    if (!listSize) return;
    const newIndex = Math.round(e.nativeEvent.contentOffset.x / listSize.width);
    if (newIndex !== index) setIndex(newIndex);
  };

  const navigateToDiary = (diaryId: number) => {
    close();
    router.push({ pathname: '/diary/[id]', params: { id: diaryId } });
  };

  /** [architecture/61 P7] "이전/다음 묶음" — photos에 서로 다른 groupKey가 2개 이상일 때만 보인다.
   * 현재 groupKey와 다른 가장 가까운 앞/뒤 인덱스로 건너뛴다(묶음의 "시작"을 찾진 않는다 — 가장 단순한 규칙). */
  const distinctGroupKeys = new Set(photos.map((p) => p.groupKey));
  const showGroupNav = distinctGroupKeys.size >= 2;
  const goToGroup = (direction: 1 | -1) => {
    for (let i = index + direction; i >= 0 && i < photos.length; i += direction) {
      if (photos[i].groupKey !== current.groupKey) {
        goTo(i);
        return;
      }
    }
  };

  /** [architecture/58 P1~P5] 모든 context 공통 — 소유자가 아니면 서버가 404로 막는다(클라에서
   * 숨기지 않음, `PhotoSection.tsx`/`DiaryDetail.tsx`와 같은 "보이되 서버가 막는다" 패턴). */
  const handleDelete = async () => {
    const photoId = resolvePhotoId(current.id);
    if (!(await confirmAsync('사진을 삭제할까요?'))) return;
    try {
      if (photoId == null) throw new Error('잘못된 사진 id');
      await deleteMut.mutateAsync(photoId);
      if (context?.type === 'event') {
        qc.invalidateQueries({ queryKey: ['collection', context.collectionId] });
      }
      removePhoto(current.id);
    } catch {
      showToast({ message: '삭제할 수 없는 사진이에요.' });
    }
  };

  return (
    // [F2] 배경을 눌러도 닫히지 않는다 — 닫기는 ×·Esc·onRequestClose(안드로이드 뒤로 가기)로만.
    <Modal visible transparent animationType="fade" onRequestClose={close} statusBarTranslucent>
      <View style={styles.backdrop}>
        <SafeAreaView style={styles.safe} edges={['top', 'bottom']}>
          <View style={styles.header}>
            <Pressable accessibilityRole="button" accessibilityLabel="닫기" hitSlop={10} onPress={close}>
              <Ionicons name="close" size={28} color="#fff" />
            </Pressable>
            <Text style={styles.counter}>
              {index + 1} / {photos.length}
            </Text>
            <View style={styles.headerSpacer} />
          </View>

          <View style={styles.list} onLayout={onListLayout}>
            {listSize && (
              <FlatList
                ref={listRef}
                data={photos}
                horizontal
                pagingEnabled
                showsHorizontalScrollIndicator={false}
                keyExtractor={(p) => String(p.id)}
                initialScrollIndex={index}
                getItemLayout={(_, i) => ({ length: listSize.width, offset: listSize.width * i, index: i })}
                onMomentumScrollEnd={onMomentumScrollEnd}
                renderItem={({ item }) => (
                  <View style={[styles.page, { width: listSize.width, height: listSize.height }]}>
                    <Image
                      source={{ uri: mediaUrl(item.url) }}
                      style={{ width: listSize.width, height: listSize.height }}
                      resizeMode="contain"
                    />
                  </View>
                )}
              />
            )}
          </View>

          {Platform.OS === 'web' && photos.length > 1 && (
            <>
              {index > 0 && (
                <Pressable
                  accessibilityRole="button"
                  accessibilityLabel="이전 사진"
                  style={[styles.navBtn, styles.navLeft]}
                  onPress={() => goTo(index - 1)}>
                  <Ionicons name="chevron-back" size={32} color="#fff" />
                </Pressable>
              )}
              {index < photos.length - 1 && (
                <Pressable
                  accessibilityRole="button"
                  accessibilityLabel="다음 사진"
                  style={[styles.navBtn, styles.navRight]}
                  onPress={() => goTo(index + 1)}>
                  <Ionicons name="chevron-forward" size={32} color="#fff" />
                </Pressable>
              )}
            </>
          )}

          {showGroupNav && (
            <View style={styles.groupNavRow}>
              <Button label="이전 묶음" variant="outline" size="sm" onPress={() => goToGroup(-1)} />
              <Button label="다음 묶음" variant="outline" size="sm" onPress={() => goToGroup(1)} />
            </View>
          )}

          <View style={styles.footer}>
            <Text style={styles.meta}>{takenAtLabel(current.takenAt)}</Text>
            {context?.type === 'event' && typeof current.id === 'number' && (
              <CoverButton collectionId={context.collectionId} photoId={current.id} />
            )}
            {context?.type === 'calendar' && current.diaryId != null && (
              <Button label="기록 보기" variant="outline" size="sm" onPress={() => navigateToDiary(current.diaryId as number)} />
            )}
            <Button label="삭제" variant="danger" size="sm" onPress={handleDelete} loading={deleteMut.isPending} disabled={deleteMut.isPending} />
          </View>
        </SafeAreaView>
      </View>
    </Modal>
  );
}

/** [V7] 이벤트에서 연 뷰어 전용 — 지금 사진이 대표면 "대표 사진 ✓"(해제), 아니면 "대표 사진으로 지정". */
function CoverButton({ collectionId, photoId }: { collectionId: number; photoId: number }) {
  const { data: collection } = useCollection(collectionId);
  const setCoverMut = useSetCover();
  const showToast = useToastStore((s) => s.showToast);

  if (!collection) {
    return null;
  }
  const isCover = collection.coverPhotoId === photoId;

  const handlePress = async () => {
    if (isCover) {
      const ok = await confirmAsync('대표 사진 지정을 해제할까요?', '해제');
      if (!ok) return;
    }
    try {
      await setCoverMut.mutateAsync({ id: collectionId, photoId: isCover ? null : photoId });
      showToast({ message: isCover ? '대표 사진 지정을 해제했어요.' : '대표 사진으로 지정했어요.' });
    } catch (e) {
      showToast({ message: e instanceof Error ? e.message : '대표 사진 지정에 실패했어요.' });
    }
  };

  return (
    <Button
      label={isCover ? '대표 사진 ✓' : '대표 사진으로 지정'}
      variant={isCover ? 'primary' : 'outline'}
      size="sm"
      onPress={handlePress}
      loading={setCoverMut.isPending}
      disabled={setCoverMut.isPending}
    />
  );
}

const styles = StyleSheet.create({
  backdrop: { flex: 1, backgroundColor: '#000' },
  safe: { flex: 1 },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: Spacing.three,
    paddingVertical: Spacing.two,
  },
  headerSpacer: { width: 28 },
  counter: { color: '#fff', fontSize: 14, fontWeight: '600' },
  list: { flex: 1 },
  page: { alignItems: 'center', justifyContent: 'center' },
  navBtn: {
    position: 'absolute',
    top: '50%',
    marginTop: -24,
    width: 48,
    height: 48,
    borderRadius: 24,
    alignItems: 'center',
    justifyContent: 'center',
    backgroundColor: 'rgba(0,0,0,0.35)',
  },
  navLeft: { left: Spacing.three },
  navRight: { right: Spacing.three },
  groupNavRow: {
    flexDirection: 'row',
    justifyContent: 'center',
    gap: Spacing.three,
    paddingHorizontal: Spacing.three,
    paddingTop: Spacing.two,
  },
  footer: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: Spacing.three,
    paddingHorizontal: Spacing.three,
    paddingVertical: Spacing.three,
  },
  meta: { color: 'rgba(255,255,255,0.8)', fontSize: 13, flex: 1 },
});
