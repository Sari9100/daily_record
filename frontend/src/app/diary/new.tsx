import { useEffect, useMemo, useRef, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { format, parseISO } from 'date-fns';

import { DiaryForm } from '@/components/DiaryForm';
import { NewDiaryPhotos, MAX_NEW_DIARY_PHOTOS, type PickedPhoto, type UploadState } from '@/components/diary/NewDiaryPhotos';
import { EntryContainer } from '@/components/ledger/EntryContainer';
import { Banner, Button } from '@/components/ui';
import { EventPhotoPicker } from '@/components/photo/EventPhotoPicker';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useCollections } from '@/api/collection';
import { useCreateDiary } from '@/api/diary';
import { attachEventPhoto, uploadPhoto } from '@/api/photo';
import { readExifDate } from '@/lib/exifDate';
import { pickImagesWeb } from '@/lib/pickImage';
import { useToastStore } from '@/store/toast';
import type { DiaryCreate } from '@/domain/diary';

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;

/**
 * 새 기록(H7, "사진 먼저" P12~P15). 저장 순서는 글 생성 → 업로드(P15) — 생성 전엔
 * `uploadPhoto(_, null)`을 절대 부르지 않는다(기록 없는 사진이 단독으로 남는 것을 막는다).
 */
export default function NewDiaryScreen() {
  const theme = useTheme();
  const router = useRouter();
  const { collectionId: collectionIdParam, date: dateParam } = useLocalSearchParams<{ collectionId?: string; date?: string }>();
  const createMut = useCreateDiary();
  const collectionsQ = useCollections();
  const showToast = useToastStore((s) => s.showToast);

  const todayStr = useMemo(() => format(new Date(), 'yyyy-MM-dd'), []);
  const hasDateParam = !!dateParam && DATE_RE.test(dateParam);

  const [recordedOn, setRecordedOn] = useState(hasDateParam ? (dateParam as string) : todayStr);
  const [collectionId, setCollectionId] = useState<number | null>(collectionIdParam ? Number(collectionIdParam) : null);
  const [photos, setPhotos] = useState<PickedPhoto[]>([]);
  const photosRef = useRef<PickedPhoto[]>([]);
  useEffect(() => {
    photosRef.current = photos;
  }, [photos]);
  // 화면을 나갈 때 아직 남아 있는 미리보기 objectURL을 정리한다.
  useEffect(
    () => () => {
      photosRef.current.forEach((p) => URL.revokeObjectURL(p.previewUrl));
    },
    [],
  );

  // [problems/30 B2] 언마운트 후(＋ 시트 닫힘 등) 업로드 루프의 토스트·네비게이션을 막는다.
  const mountedRef = useRef(true);
  useEffect(
    () => () => {
      mountedRef.current = false;
    },
    [],
  );

  const autoFilledRef = useRef(false);
  const [dateNotice, setDateNotice] = useState(false);
  const [dateSuggestion, setDateSuggestion] = useState<string | null>(null);
  const [dateSuggestionDismissed, setDateSuggestionDismissed] = useState(false);
  const [eventSuggestion, setEventSuggestion] = useState<{ id: number; name: string } | null>(null);
  const [eventSuggestionDismissed, setEventSuggestionDismissed] = useState(false);

  // [P14 a·b] 가장 이른 촬영일 제안 — ?date가 없고 아직 한 번도 채운 적 없으면 조용히, 그 외엔 배너.
  useEffect(() => {
    const earliest = photos.map((p) => p.takenAt).filter((d): d is string => !!d).sort()[0] ?? null;
    if (!earliest || earliest === recordedOn) return;
    if (!hasDateParam && !autoFilledRef.current) {
      autoFilledRef.current = true;
      setRecordedOn(earliest);
      setDateNotice(true);
      return;
    }
    if (!dateSuggestionDismissed) setDateSuggestion(earliest);
  }, [photos, recordedOn, hasDateParam, dateSuggestionDismissed]);

  // [problems/30 B1] 날짜 필드를 사용자가 직접 바꾸면 자동 채움을 끈다(이후 촬영일이 다르면 배너로만).
  const handleUserRecordedOnChange = (v: string) => {
    autoFilledRef.current = true;
    setDateNotice(false);
    setRecordedOn(v);
  };

  // [P14 c] 이벤트가 비어 있고 ?collectionId도 없고 거절하지 않았으면, 현재 날짜가 기간 안인 첫 이벤트 제안.
  useEffect(() => {
    if (collectionIdParam || collectionId != null || eventSuggestionDismissed) {
      setEventSuggestion(null);
      return;
    }
    const match = (collectionsQ.data ?? []).find((c) => {
      if (!c.startedAt) return false;
      const start = format(parseISO(c.startedAt), 'yyyy-MM-dd');
      const end = c.endedAt ? format(parseISO(c.endedAt), 'yyyy-MM-dd') : start;
      return recordedOn >= start && recordedOn <= end;
    });
    setEventSuggestion(match ? { id: match.id, name: match.name } : null);
  }, [recordedOn, collectionId, collectionsQ.data, collectionIdParam, eventSuggestionDismissed]);

  const [phase, setPhase] = useState<'form' | 'uploading'>('form');
  const [uploadStates, setUploadStates] = useState<UploadState[]>([]);
  const createdIdRef = useRef<number | null>(null);

  // [architecture/60 P7] 같은 이벤트의 기존 사진 — 일기가 아직 없어 attach는 생성 후에나 가능하므로
  // photoId만 로컬에 쌓아둔다(간단한 쪽 선택 — 미리보기/개별 해제는 두지 않음, 전체 해제만).
  const [eventPhotoIds, setEventPhotoIds] = useState<number[]>([]);
  const [eventPickerOpen, setEventPickerOpen] = useState(false);

  const pickMore = async () => {
    const files = await pickImagesWeb();
    if (files.length === 0) return;
    const room = MAX_NEW_DIARY_PHOTOS - photos.length;
    const toAdd = files.slice(0, room);
    const next: PickedPhoto[] = await Promise.all(
      toAdd.map(async (file) => ({ file, previewUrl: URL.createObjectURL(file), takenAt: await readExifDate(file) })),
    );
    setPhotos((prev) => [...prev, ...next]);
  };

  const removePhoto = (index: number) => {
    setPhotos((prev) => {
      const target = prev[index];
      if (target) URL.revokeObjectURL(target.previewUrl);
      return prev.filter((_, i) => i !== index);
    });
  };

  const acceptSuggestion = () => {
    if (dateSuggestion) {
      setRecordedOn(dateSuggestion);
      setDateSuggestion(null);
    }
    if (eventSuggestion) setCollectionId(eventSuggestion.id);
  };
  const rejectSuggestion = () => {
    if (dateSuggestion) {
      setDateSuggestion(null);
      setDateSuggestionDismissed(true);
    }
    if (eventSuggestion) setEventSuggestionDismissed(true);
  };

  const uploadAll = async (diaryId: number, items: PickedPhoto[]) => {
    let anyFailed = false;
    for (let i = 0; i < items.length; i++) {
      setUploadStates((prev) => prev.map((s, idx) => (idx === i ? { status: 'uploading', progress: 0 } : s)));
      try {
        await uploadPhoto(
          items[i].file,
          diaryId,
          (ratio) => setUploadStates((prev) => prev.map((s, idx) => (idx === i ? { status: 'uploading', progress: ratio } : s))),
          items[i].takenAt ?? recordedOn,
        );
        setUploadStates((prev) => prev.map((s, idx) => (idx === i ? { status: 'done', progress: 1 } : s)));
      } catch {
        anyFailed = true;
        setUploadStates((prev) => prev.map((s, idx) => (idx === i ? { status: 'failed', progress: 0 } : s)));
      }
    }
    if (!anyFailed && mountedRef.current) {
      showToast({ message: '기록을 저장했어요' });
      router.back();
    }
  };

  // [P15] ① 글 생성 → ② 업로드(생성 전엔 diaryId:null로 올리지 않는다).
  // [architecture/60 P7] 이벤트 사진 첨부도 같은 순서 원칙 — 생성 전엔 attachEventPhoto를 부르지 않는다.
  const handleSubmit = async (body: DiaryCreate) => {
    const created = await createMut.mutateAsync(body);
    createdIdRef.current = created.id;

    if (eventPhotoIds.length > 0) {
      let attachFailed = 0;
      for (const id of eventPhotoIds) {
        try {
          await attachEventPhoto(id, created.id);
        } catch {
          attachFailed++;
        }
      }
      if (attachFailed > 0 && mountedRef.current) {
        showToast({ message: `이벤트 사진 ${attachFailed}장을 가져오지 못했어요.` });
      }
    }

    if (photos.length === 0) {
      router.back();
      return;
    }
    setUploadStates(photos.map(() => ({ status: 'idle', progress: 0 })));
    setPhase('uploading');
    await uploadAll(created.id, photos);
  };

  const retry = async (index: number) => {
    const diaryId = createdIdRef.current;
    if (diaryId == null) return;
    setUploadStates((prev) => prev.map((s, i) => (i === index ? { status: 'uploading', progress: 0 } : s)));
    try {
      await uploadPhoto(
        photos[index].file,
        diaryId,
        (ratio) => setUploadStates((prev) => prev.map((s, i) => (i === index ? { status: 'uploading', progress: ratio } : s))),
        photos[index].takenAt ?? recordedOn,
      );
      // setUploadStates 업데이터 안에서는 값만 계산한다 — 토스트·이동 같은 부수효과는 밖에서(problems/30 B2).
      let allDone = false;
      setUploadStates((prev) => {
        const next = prev.map((s, i): UploadState => (i === index ? { status: 'done', progress: 1 } : s));
        allDone = next.every((s) => s.status === 'done');
        return next;
      });
      if (allDone && mountedRef.current) {
        showToast({ message: '기록을 저장했어요' });
        router.back();
      }
    } catch {
      setUploadStates((prev) => prev.map((s, i): UploadState => (i === index ? { status: 'failed', progress: 0 } : s)));
    }
  };

  const anyFailed = uploadStates.some((s) => s.status === 'failed');
  // [architecture/57 P3, HF-5(architecture/59) P1~P2] "끝났는지"는 'uploading'이 하나도 안 남았는지로
  // 판단한다 — 'done' 개수만 보면 실패한 장이 있을 때 전부 끝나도 영원히 "올리는 중"에 멈춘다(HF-5).
  // 진행 중 표시의 분자(doneCount)는 그대로 성공 수만 쓴다(의미 변경 없음).
  const doneCount = uploadStates.filter((s) => s.status === 'done').length;
  const settledCount = uploadStates.filter((s) => s.status === 'done' || s.status === 'failed').length;
  const allSettled = settledCount === uploadStates.length;
  const uploadingTitle = !allSettled
    ? `사진 올리는 중 (${doneCount}/${uploadStates.length})`
    : anyFailed
      ? '일부 사진을 올리지 못했어요'
      : '기록을 저장했어요';

  return (
    <EntryContainer title={phase === 'form' ? '새 기록' : uploadingTitle} onClose={() => router.back()}>
      {phase === 'form' ? (
        <DiaryForm
          submitting={createMut.isPending}
          submitLabel="저장"
          onSubmit={handleSubmit}
          controlledRecordedOn={{ value: recordedOn, onChange: handleUserRecordedOnChange }}
          controlledCollectionId={{ value: collectionId, onChange: setCollectionId }}
          recordedOnHint={dateNotice && !dateSuggestion ? '촬영일로 채웠어요' : undefined}
          header={
            <View style={styles.header}>
              <NewDiaryPhotos photos={photos} onAdd={pickMore} onRemove={removePhoto} />

              {collectionId != null && (
                <View style={styles.eventPhotoRow}>
                  <Button
                    label="이벤트 사진에서 선택"
                    variant="outline"
                    size="sm"
                    onPress={() => setEventPickerOpen(true)}
                    disabled={photos.length + eventPhotoIds.length >= MAX_NEW_DIARY_PHOTOS}
                  />
                  {eventPhotoIds.length > 0 && (
                    <View style={styles.eventPhotoCount}>
                      <Text style={{ color: theme.textSecondary, fontSize: 12 }}>{eventPhotoIds.length}장 선택됨</Text>
                      <Button label="해제" variant="outline" size="sm" onPress={() => setEventPhotoIds([])} />
                    </View>
                  )}
                </View>
              )}

              {(dateSuggestion || eventSuggestion) && (
                <Banner>
                  <View style={styles.bannerBody}>
                    {dateSuggestion && (
                      <Text style={[styles.bannerTitle, { color: theme.text }]}>
                        촬영일이 {format(parseISO(dateSuggestion), 'M월 d일')}이에요.
                      </Text>
                    )}
                    {eventSuggestion && <Text style={{ color: theme.text }}>{eventSuggestion.name}에 넣을까요?</Text>}
                    <View style={styles.bannerActions}>
                      <Button label={eventSuggestion ? '넣기' : '이 날짜로'} size="sm" onPress={acceptSuggestion} />
                      <Button label="아니요" size="sm" variant="outline" onPress={rejectSuggestion} />
                    </View>
                  </View>
                </Banner>
              )}
            </View>
          }
        />
      ) : (
        <View style={styles.uploadBody}>
          <NewDiaryPhotos photos={photos} uploadStates={uploadStates} onRetry={retry} />
          {anyFailed && (
            <>
              <Text style={[styles.hint, { color: theme.textSecondary }]}>올리지 못한 사진은 기록 편집에서 다시 추가할 수 있어요</Text>
              <Button label="닫기" onPress={() => router.back()} style={styles.closeBtn} />
            </>
          )}
        </View>
      )}
      {collectionId != null && (
        <EventPhotoPicker
          visible={eventPickerOpen}
          onClose={() => setEventPickerOpen(false)}
          collectionId={collectionId}
          excludeIds={new Set(eventPhotoIds)}
          remainingSlots={MAX_NEW_DIARY_PHOTOS - photos.length - eventPhotoIds.length}
          onConfirm={(ids) => setEventPhotoIds((prev) => [...prev, ...ids])}
        />
      )}
    </EntryContainer>
  );
}

const styles = StyleSheet.create({
  header: { gap: Spacing.two, marginBottom: Spacing.two },
  eventPhotoRow: { flexDirection: 'row', alignItems: 'center', gap: Spacing.two, flexWrap: 'wrap' },
  eventPhotoCount: { flexDirection: 'row', alignItems: 'center', gap: Spacing.two },
  hint: { fontSize: 12 },
  bannerBody: { flex: 1, gap: 6 },
  bannerTitle: { fontWeight: '700' },
  bannerActions: { flexDirection: 'row', gap: 8, marginTop: 4 },
  uploadBody: { padding: Spacing.three, gap: Spacing.three },
  closeBtn: { marginTop: Spacing.two },
});
