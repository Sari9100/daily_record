import { useEffect, useRef, useState } from 'react';
import { ActivityIndicator, Image, Platform, Pressable, StyleSheet, Text, View } from 'react-native';
import { useQueryClient } from '@tanstack/react-query';
import { Ionicons } from '@expo/vector-icons';

import { Button } from '@/components/ui';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { attachEventPhoto, uploadPhoto, updatePhotoTakenAt, useDeletePhoto } from '@/api/photo';
import { pickImagesWeb } from '@/lib/pickImage';
import { MAX_NEW_DIARY_PHOTOS, type UploadState } from '@/components/diary/NewDiaryPhotos';
import { DateInput } from '@/components/form/DateInput';
import { EventPhotoPicker } from '@/components/photo/EventPhotoPicker';
import { confirmAsync } from '@/lib/confirm';
import { readExifDate } from '@/lib/exifDate';
import { mediaUrl } from '@/domain/config';
import type { DiaryPhoto } from '@/domain/diary';
import { formatTakenAt, takenAtToDateInputValue } from '@/lib/photoDate';

/** 업로드 대기/진행 중인 신규 선택 파일 1장. `id`는 배열 변형(완료 제거) 중에도 안정적인 참조용.
 * [architecture/55 P1] `takenAt`은 EXIF 우선, 없으면 일기 `recordedOn` 기본값 — 업로드 전 탭해서 수정 가능. */
type PendingPhoto = { id: number; file: File; previewUrl: string; state: UploadState; takenAt: string };

/** 일기 사진 첨부/표시 (편집 화면). 웹은 여러 장 선택 + 순차 업로드(진행률/재시도), 네이티브는 추후.
 * `recordedOn`은 EXIF 없는 신규 사진의 기본 촬영일(architecture/55 P1, 일기 날짜).
 * `collectionId`가 있으면 같은 이벤트의 기존 사진을 골라 첨부하는 진입점을 보인다(architecture/60 P8). */
export function PhotoSection({
  diaryId,
  initialPhotos,
  recordedOn,
  collectionId,
}: {
  diaryId: number;
  initialPhotos: DiaryPhoto[];
  recordedOn: string;
  collectionId?: number | null;
}) {
  const theme = useTheme();
  const [photos, setPhotos] = useState<DiaryPhoto[]>(initialPhotos);
  const [pending, setPending] = useState<PendingPhoto[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [editingPhotoId, setEditingPhotoId] = useState<number | null>(null);
  const [editingPendingId, setEditingPendingId] = useState<number | null>(null);
  const [pickerOpen, setPickerOpen] = useState(false);
  const deleteMut = useDeletePhoto();
  const qc = useQueryClient();
  const nextIdRef = useRef(0);
  /** [architecture/57 P2] 가장 최근 `add()` 배치의 총 장수 — "완료/총" 요약 텍스트의 분모. */
  const batchTotalRef = useRef(0);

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
    // 업로드 시작 직전 최신 값을 쓴다 — 대기 중(아직 idle)에 사용자가 캡션을 탭해 날짜를 고쳤을 수 있다.
    const current = pendingRef.current.find((p) => p.id === item.id) ?? item;
    setPending((prev) => prev.map((p) => (p.id === item.id ? { ...p, state: { status: 'uploading', progress: 0 } } : p)));
    try {
      const photo = await uploadPhoto(
        current.file,
        diaryId,
        (ratio) => setPending((prev) => prev.map((p) => (p.id === item.id ? { ...p, state: { status: 'uploading', progress: ratio } } : p))),
        current.takenAt,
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
    const toAdd: PendingPhoto[] = await Promise.all(
      files.slice(0, room).map(async (file) => ({
        id: ++nextIdRef.current,
        file,
        previewUrl: URL.createObjectURL(file),
        state: { status: 'idle', progress: 0 } as UploadState,
        takenAt: (await readExifDate(file)) ?? recordedOn,
      })),
    );
    batchTotalRef.current = toAdd.length;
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

  /** [architecture/55 P1·P2] 아직 업로드 전인 선택 사진의 날짜를 캡션 탭으로 고친다 — 로컬 상태만. */
  const changePendingTakenAt = (id: number, date: string) => {
    setEditingPendingId(null);
    setPending((prev) => prev.map((p) => (p.id === id ? { ...p, takenAt: date } : p)));
  };

  /** [architecture/55 P5] 이미 올라간 사진의 날짜를 캡션 탭으로 고친다 — PATCH 호출. */
  const changeTakenAt = async (photoId: number, date: string) => {
    setEditingPhotoId(null);
    try {
      const updated = await updatePhotoTakenAt(photoId, date);
      setPhotos((prev) => prev.map((p) => (p.id === photoId ? { ...p, takenAt: updated.takenAt } : p)));
      refreshLists();
    } catch (e) {
      setError(e instanceof Error ? e.message : '촬영일 수정에 실패했습니다.');
    }
  };

  /** [architecture/60 P8] 이벤트 사진 선택 즉시 첨부 — 이미 diaryId가 있으므로 바로 서버에 붙인다. */
  const attachSelected = async (photoIds: number[]) => {
    if (photoIds.length === 0) return;
    setError(null);
    for (const id of photoIds) {
      try {
        const photo = await attachEventPhoto(id, diaryId);
        setPhotos((prev) => [...prev, photo]);
      } catch (e) {
        setError(e instanceof Error ? e.message : '사진 첨부에 실패했습니다.');
      }
    }
    refreshLists();
  };

  const busy = pending.some((p) => p.state.status === 'uploading');
  const atLimit = photos.length + pending.length >= MAX_NEW_DIARY_PHOTOS;
  const remainingSlots = MAX_NEW_DIARY_PHOTOS - photos.length - pending.length;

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
            {editingPhotoId === p.id ? (
              <DateInput
                label=""
                value={takenAtToDateInputValue(p.takenAt, recordedOn)}
                onChange={(v) => changeTakenAt(p.id, v)}
              />
            ) : (
              <Pressable onPress={() => setEditingPhotoId(p.id)}>
                <Text style={[styles.caption, { color: theme.textSecondary }, !p.takenAt && styles.captionTappable]}>
                  {formatTakenAt(p.takenAt)}
                </Text>
              </Pressable>
            )}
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
            {p.state.status === 'idle' &&
              (editingPendingId === p.id ? (
                <DateInput label="" value={p.takenAt} onChange={(v) => changePendingTakenAt(p.id, v)} />
              ) : (
                <Pressable onPress={() => setEditingPendingId(p.id)}>
                  <Text style={[styles.caption, { color: theme.textSecondary }]}>{formatTakenAt(p.takenAt)}</Text>
                </Pressable>
              ))}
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
      {pending.length > 0 && (
        <Text style={[styles.summary, { color: theme.textSecondary }]}>
          사진 업로드 중 ({Math.max(0, batchTotalRef.current - pending.length)}/{batchTotalRef.current})
        </Text>
      )}
      {error && <Text style={{ color: theme.danger, fontSize: 13 }}>{error}</Text>}
      {collectionId != null && !atLimit && (
        <Button label="이벤트 사진에서 선택" variant="outline" size="sm" onPress={() => setPickerOpen(true)} style={styles.pickerEntry} />
      )}
      {collectionId != null && (
        <EventPhotoPicker
          visible={pickerOpen}
          onClose={() => setPickerOpen(false)}
          collectionId={collectionId}
          excludeIds={new Set(photos.map((p) => p.id))}
          remainingSlots={remainingSlots}
          onConfirm={attachSelected}
        />
      )}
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
  /** [architecture/57 P2] "완료/총" 업로드 요약. */
  summary: { fontSize: 12 },
  /** [architecture/60 P8] "이벤트 사진에서 선택" 진입점 — 자기 너비만. */
  pickerEntry: { alignSelf: 'flex-start' },
  /** [architecture/55 P6] "촬영일 없음"도 탭 가능함을 알리는 밑줄. */
  captionTappable: { textDecorationLine: 'underline' },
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
