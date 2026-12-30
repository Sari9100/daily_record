import { useMemo, useState } from 'react';
import { ActivityIndicator, Image, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Ionicons } from '@expo/vector-icons';
import { useQueryClient } from '@tanstack/react-query';

import { Button, EmptyState } from '@/components/ui';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { attachEventPhoto, useDeletePhoto, useUnsortedPhotos } from '@/api/photo';
import { useLinkCollectionItems } from '@/api/collection';
import { mediaUrl } from '@/domain/config';
import { useToastStore } from '@/store/toast';
import { confirmAsync } from '@/lib/confirm';
import { DiaryPicker } from '@/components/photo/DiaryPicker';
import { CollectionAttachSheet } from '@/components/photo/CollectionAttachSheet';
import { InboxPreviewSheet } from '@/components/photo/InboxPreviewSheet';

/**
 * [architecture/64] "미정리 사진" — SD카드 백필 등으로 생긴 독립 사진(diaryId/collectionId 모두
 * null)을 모아 보여주고, 일기/이벤트에 골라서 붙인다. 독립 사진은 현재 홈/캘린더 썸네일 그리드에서
 * 클릭 반응이 없어(RecentPhotosCard·useCalendarMonth 둘 다 diaryId==null이면 비활성) 이 화면이
 * 유일한 관리 지점이다.
 */
export default function UnsortedPhotosScreen() {
  const theme = useTheme();
  const qc = useQueryClient();
  const showToast = useToastStore((s) => s.showToast);

  const photosQ = useUnsortedPhotos();
  const linkMut = useLinkCollectionItems();
  const deleteMut = useDeletePhoto();

  const [selected, setSelected] = useState<Set<number>>(new Set());
  const [diaryPickerOpen, setDiaryPickerOpen] = useState(false);
  const [collectionSheetOpen, setCollectionSheetOpen] = useState(false);
  const [inboxPreviewOpen, setInboxPreviewOpen] = useState(false);
  const [attachProgress, setAttachProgress] = useState<{ done: number; total: number } | null>(null);
  const [deleteProgress, setDeleteProgress] = useState<{ done: number; total: number } | null>(null);
  const attaching = attachProgress != null;
  const deleting = deleteProgress != null;
  const busy = attaching || deleting;

  const photos = useMemo(() => photosQ.data?.pages.flatMap((p) => p.content) ?? [], [photosQ.data]);

  const resetList = () => {
    setSelected(new Set());
  };

  const toggle = (id: number) => {
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const selectAll = () => setSelected(new Set(photos.map((p) => p.id)));

  const afterAttach = (count: number, failed: number) => {
    qc.invalidateQueries({ queryKey: ['timeline'] });
    resetList();
    showToast({ message: failed > 0 ? `${count - failed}장 첨부, ${failed}장 실패` : `${count}장 첨부했어요` });
  };

  /** [architecture/64 후속] 사진마다 순차로 진행 상태(N/M)를 보여주며 첨부한다. */
  const attachToDiary = async (diaryId: number) => {
    setDiaryPickerOpen(false);
    const ids = [...selected];
    setAttachProgress({ done: 0, total: ids.length });
    let failed = 0;
    for (const id of ids) {
      try {
        await attachEventPhoto(id, diaryId);
      } catch {
        failed++;
      }
      setAttachProgress((p) => (p ? { done: p.done + 1, total: p.total } : p));
    }
    setAttachProgress(null);
    qc.invalidateQueries({ queryKey: ['diaries'] });
    afterAttach(ids.length, failed);
  };

  const attachToCollection = async (collectionId: number) => {
    setCollectionSheetOpen(false);
    const ids = [...selected];
    setAttachProgress({ done: 0, total: ids.length });
    let failed = 0;
    for (const id of ids) {
      try {
        await linkMut.mutateAsync({ id: collectionId, body: { photoIds: [id] } });
      } catch {
        failed++;
      }
      setAttachProgress((p) => (p ? { done: p.done + 1, total: p.total } : p));
    }
    setAttachProgress(null);
    afterAttach(ids.length, failed);
  };

  /** 미정리 사진을 일기/이벤트에 붙이지 않고 그냥 지운다(soft delete, 서버가 처리). */
  const deleteSelected = async () => {
    const ids = [...selected];
    const ok = await confirmAsync(`선택한 사진 ${ids.length}장을 삭제할까요?`, '삭제');
    if (!ok) return;
    setDeleteProgress({ done: 0, total: ids.length });
    let failed = 0;
    for (const id of ids) {
      try {
        await deleteMut.mutateAsync(id);
      } catch {
        failed++;
      }
      setDeleteProgress((p) => (p ? { done: p.done + 1, total: p.total } : p));
    }
    setDeleteProgress(null);
    resetList();
    showToast({ message: failed > 0 ? `${ids.length - failed}장 삭제, ${failed}장 실패` : `${ids.length}장 삭제했어요` });
  };

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['bottom']}>
      <ScrollView contentContainerStyle={styles.scroll}>
        <View style={styles.headRow}>
          <Text style={[styles.hint, { color: theme.textSecondary }]}>
            SD카드 등으로 서버에 미리 복사해둔 사진을 가져와요.
          </Text>
          <View style={styles.headButtons}>
            <Button label="SD카드 사진 가져오기" onPress={() => setInboxPreviewOpen(true)} style={styles.flexBtn} />
            {photos.length > 0 && (
              <Button label="전체 선택" variant="outline" onPress={selectAll} disabled={busy} style={styles.flexBtn} />
            )}
          </View>
        </View>

        {photosQ.isLoading ? (
          <ActivityIndicator />
        ) : photos.length === 0 ? (
          <EmptyState text="미정리 사진이 없어요." />
        ) : (
          <>
            <View style={styles.grid}>
              {photos.map((p) => {
                const checked = selected.has(p.id);
                return (
                  <Pressable key={p.id} style={styles.cell} onPress={() => toggle(p.id)}>
                    <Image
                      source={{ uri: mediaUrl(p.url) }}
                      style={[styles.thumb, { backgroundColor: theme.grid }]}
                      resizeMode="cover"
                    />
                    <View style={styles.checkBadge}>
                      <Ionicons
                        name={checked ? 'checkmark-circle' : 'ellipse-outline'}
                        size={22}
                        color={checked ? theme.primary : '#fff'}
                      />
                    </View>
                  </Pressable>
                );
              })}
            </View>
            {photosQ.hasNextPage && (
              <Button
                label="더 보기"
                variant="outline"
                onPress={() => photosQ.fetchNextPage()}
                loading={photosQ.isFetchingNextPage}
              />
            )}
          </>
        )}
      </ScrollView>

      {(attachProgress || deleteProgress) && (
        <View
          style={[
            styles.actionBar,
            { backgroundColor: theme.surface, borderColor: theme.grid, justifyContent: 'flex-start' },
          ]}>
          <ActivityIndicator size="small" />
          <Text style={[styles.count, { color: theme.textSecondary }]}>
            {attachProgress
              ? `${attachProgress.done}/${attachProgress.total}장 첨부 중...`
              : `${deleteProgress!.done}/${deleteProgress!.total}장 삭제 중...`}
          </Text>
        </View>
      )}
      {!busy && selected.size > 0 && (
        <View style={[styles.actionBar, { backgroundColor: theme.surface, borderColor: theme.grid }]}>
          <Text style={[styles.count, { color: theme.textSecondary }]}>{selected.size}장 선택</Text>
          <View style={styles.actionButtons}>
            <Button label="일기에 첨부" variant="outline" size="sm" onPress={() => setDiaryPickerOpen(true)} />
            <Button label="이벤트에 첨부" variant="outline" size="sm" onPress={() => setCollectionSheetOpen(true)} />
            <Button label="삭제" variant="danger" size="sm" onPress={deleteSelected} />
          </View>
        </View>
      )}

      <DiaryPicker visible={diaryPickerOpen} onClose={() => setDiaryPickerOpen(false)} onSelect={attachToDiary} />
      <CollectionAttachSheet
        visible={collectionSheetOpen}
        onClose={() => setCollectionSheetOpen(false)}
        onConfirm={attachToCollection}
      />
      <InboxPreviewSheet
        visible={inboxPreviewOpen}
        onClose={() => setInboxPreviewOpen(false)}
        onImported={(result) => {
          const parts = [`${result.imported}장 가져옴`];
          if (result.duplicates > 0) parts.push(`${result.duplicates}장 중복 제외`);
          if (result.errors.length > 0) parts.push(`${result.errors.length}장 실패`);
          showToast({ message: parts.join(' · ') });
          resetList();
          qc.invalidateQueries({ queryKey: ['photos-unsorted'] });
        }}
      />
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  scroll: { padding: Spacing.three, paddingBottom: Spacing.six, gap: Spacing.three },
  headRow: { gap: Spacing.two },
  headButtons: { flexDirection: 'row', gap: Spacing.two },
  flexBtn: { flex: 1 },
  hint: { fontSize: 13 },
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  cell: { width: 100, height: 100, borderRadius: Radius.sm, overflow: 'hidden', position: 'relative' },
  thumb: { width: '100%', height: '100%' },
  checkBadge: { position: 'absolute', top: 4, right: 4 },
  actionBar: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: Spacing.two,
    paddingHorizontal: Spacing.three,
    paddingVertical: Spacing.two,
    borderTopWidth: 1,
  },
  actionButtons: { flexDirection: 'row', gap: Spacing.two },
  count: { fontSize: 13 },
});
