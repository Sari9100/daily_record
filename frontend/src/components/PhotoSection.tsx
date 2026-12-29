import { useEffect, useRef, useState } from 'react';
import { ActivityIndicator, Image, Platform, Pressable, StyleSheet, Text, View } from 'react-native';
import { useQueryClient } from '@tanstack/react-query';
import { Ionicons } from '@expo/vector-icons';

import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { uploadPhoto, useDeletePhoto } from '@/api/photo';
import { pickImagesWeb } from '@/lib/pickImage';
import { MAX_NEW_DIARY_PHOTOS, type UploadState } from '@/components/diary/NewDiaryPhotos';
import { confirmAsync } from '@/lib/confirm';
import { mediaUrl } from '@/domain/config';
import type { DiaryPhoto } from '@/domain/diary';
import { formatTakenAt } from '@/lib/photoDate';

/** 업로드 대기/진행 중인 신규 선택 파일 1장. `id`는 배열 변형(완료 제거) 중에도 안정적인 참조용. */
type PendingPhoto = { id: number; file: File; previewUrl: string; state: UploadState };

/** 일기 사진 첨부/표시 (편집 화면). 웹은 여러 장 선택 + 순차 업로드(진행률/재시도), 네이티브는 추후. */
export function PhotoSection({ diaryId, initialPhotos }: { diaryId: number; initialPhotos: DiaryPhoto[] }) {
  const theme = useTheme();
  const [photos, setPhotos] = useState<DiaryPhoto[]>(initialPhotos);
  const [pending, setPending] = useState<PendingPhoto[]>([]);
  const [error, setError] = useState<string | null>(null);
  const deleteMut = useDeletePhoto();
  const qc = useQueryClient();
  const nextIdRef = useRef(0);

  const pendingRef = useRef<PendingPhoto[]>([]);
  useEffect(() => {
    pendingRef.current = pending;
  }, [pending]);
  // 화면을 나갈 때 아직 남아 있는 미리보기 objectURL을 정리한다.
  useEffect(
    () => () => {
      pendingRef.current.forEach((p) => URL.revokeObjectURL(p.previewUrl));
    },
    [],
  );

  const refreshLists = () => {
    qc.invalidateQueries({ queryKey: ['diaries'] });
    qc.invalidateQueries({ queryKey: ['timeline'] });
  };

  const uploadOne = async (item: PendingPhoto) => {
    setPending((prev) => prev.map((p) => (p.id === item.id ? { ...p, state: { status: 'uploading', progress: 0 } } : p)));
    try {
      const photo = await uploadPhoto(item.file, diaryId, (ratio) =>
        setPending((prev) => prev.map((p) => (p.id === item.id ? { ...p, state: { status: 'uploading', progress: ratio } } : p))),
      );
      setPhotos((prev) => [...prev, photo]);
      URL.revokeObjectURL(item.previewUrl);
      setPending((prev) => prev.filter((p) => p.id !== item.id));
      refreshLists();
    } catch (e) {
      setPending((prev) => prev.map((p) => (p.id === item.id ? { ...p, state: { status: 'failed', progress: 0 } } : p)));
      setError(e instanceof Error ? e.message : '업로드에 실패했습니다.');
    }
  };

  const add = async () => {
    const files = await pickImagesWeb();
    if (files.length === 0) return;
    const room = MAX_NEW_DIARY_PHOTOS - photos.length - pending.length;
    if (room <= 0) return;
    setError(null);
    const toAdd: PendingPhoto[] = files.slice(0, room).map((file) => ({
      id: ++nextIdRef.current,
      file,
      previewUrl: URL.createObjectURL(file),
      state: { status: 'idle', progress: 0 },
    }));
    setPending((prev) => [...prev, ...toAdd]);
    for (const item of toAdd) {
      await uploadOne(item);
    }
  };

  const retry = (id: number) => {
    const item = pending.find((p) => p.id === id);
    if (item) uploadOne(item);
  };

  const remove = async (id: number) => {
    if (!(await confirmAsync('사진을 삭제할까요?'))) return;
    await deleteMut.mutateAsync(id);
    setPhotos((prev) => prev.filter((p) => p.id !== id));
  };

  const busy = pending.some((p) => p.state.status === 'uploading');
  const atLimit = photos.length + pending.length >= MAX_NEW_DIARY_PHOTOS;

  return (
    <View style={styles.section}>
      <Text style={[styles.label, { color: theme.textSecondary }]}>사진</Text>
      <View style={styles.grid}>
        {photos.map((p) => (
          <View key={p.id} style={styles.thumbWrap}>
            {p.url ? (
              <Image source={{ uri: mediaUrl(p.url) }} style={[styles.thumb, { backgroundColor: theme.surfaceMuted }]} resizeMode="cover" />
            ) : (
              <View style={[styles.thumb, { backgroundColor: theme.surfaceMuted }]} />
            )}
            <Text style={[styles.caption, { color: theme.textSecondary }]}>{formatTakenAt(p.takenAt)}</Text>
            <Pressable style={[styles.removeBadge, { backgroundColor: theme.danger }]} hitSlop={6} onPress={() => remove(p.id)}>
              <Ionicons name="close" size={14} color="#fff" />
            </Pressable>
          </View>
        ))}

        {pending.map((p) => (
          <View key={p.id} style={styles.thumbWrap}>
            <Image source={{ uri: p.previewUrl }} style={[styles.thumb, { backgroundColor: theme.surfaceMuted }]} resizeMode="cover" />
            {p.state.status === 'uploading' && (
              <View style={styles.overlay}>
                <Text style={styles.overlayText}>올리는 중</Text>
                <View style={styles.progressTrack}>
                  <View style={[styles.progressFill, { width: `${Math.round(p.state.progress * 100)}%` }]} />
                </View>
              </View>
            )}
            {p.state.status === 'failed' && (
              <Pressable style={[styles.overlay, styles.overlayFail]} onPress={() => retry(p.id)}>
                <Text style={styles.overlayText}>업로드 실패</Text>
                <Text style={[styles.overlayText, styles.retryText]}>다시 시도</Text>
              </Pressable>
            )}
          </View>
        ))}

        {Platform.OS === 'web' ? (
          !atLimit && (
            <Pressable style={[styles.addBtn, { borderColor: theme.border }]} onPress={add} disabled={busy}>
              {busy ? <ActivityIndicator color={theme.primaryInk} /> : <Ionicons name="add" size={28} color={theme.primaryInk} />}
            </Pressable>
          )
        ) : (
          <Text style={[styles.nativeNote, { color: theme.textMuted }]}>사진 추가는 앱에서 추후 지원</Text>
        )}
      </View>
      {error && <Text style={{ color: theme.danger, fontSize: 13 }}>{error}</Text>}
    </View>
  );
}

const styles = StyleSheet.create({
  section: { gap: Spacing.two },
  label: { fontSize: 13, fontWeight: '600' },
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: 10 },
  thumbWrap: { position: 'relative', width: 88 },
  thumb: { width: 88, height: 88, borderRadius: Radius.sm },
  caption: { width: 88, fontSize: 11, textAlign: 'center', marginTop: 4 },
  removeBadge: {
    position: 'absolute',
    top: -6,
    right: -6,
    width: 22,
    height: 22,
    borderRadius: 11,
    alignItems: 'center',
    justifyContent: 'center',
  },
  addBtn: {
    width: 88,
    height: 88,
    borderRadius: Radius.sm,
    borderWidth: 1,
    borderStyle: 'dashed',
    alignItems: 'center',
    justifyContent: 'center',
  },
  nativeNote: { fontSize: 12, alignSelf: 'center' },
  overlay: {
    position: 'absolute',
    top: 0,
    left: 0,
    right: 0,
    bottom: 0,
    borderRadius: Radius.sm,
    backgroundColor: 'rgba(0,0,0,0.5)',
    alignItems: 'center',
    justifyContent: 'center',
    padding: 4,
    gap: 4,
  },
  overlayFail: { backgroundColor: 'rgba(150,30,25,0.85)' },
  overlayText: { color: '#fff', fontSize: 11, textAlign: 'center' },
  retryText: { fontWeight: '700' },
  progressTrack: { width: '70%', height: 4, borderRadius: 2, backgroundColor: 'rgba(255,255,255,0.35)' },
  progressFill: { height: 4, borderRadius: 2, backgroundColor: '#fff' },
});
