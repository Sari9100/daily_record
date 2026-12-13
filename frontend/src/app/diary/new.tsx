import { useLocalSearchParams, useRouter } from 'expo-router';

import { DiaryForm } from '@/components/DiaryForm';
import { useCreateDiary } from '@/api/diary';
import type { Diary } from '@/domain/diary';

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;

export default function NewDiaryScreen() {
  const router = useRouter();
  const { collectionId, date } = useLocalSearchParams<{ collectionId?: string; date?: string }>();
  const createMut = useCreateDiary();

  // [UX-6b Z12] 캘린더의 날짜 문맥 ＋ 추가 — 그 날짜를 기록일로 미리 채운다.
  const initial: Partial<Diary> = {};
  if (collectionId) initial.collectionId = Number(collectionId);
  if (date && DATE_RE.test(date)) initial.recordedOn = date;

  return (
    <DiaryForm
      initial={Object.keys(initial).length > 0 ? initial : undefined}
      submitting={createMut.isPending}
      submitLabel="저장"
      onSubmit={async (body) => {
        const created = await createMut.mutateAsync(body);
        // 저장 후 사진 추가를 위해 편집 화면으로 교체 이동
        router.replace({ pathname: '/diary/[id]', params: { id: created.id } });
      }}
    />
  );
}
