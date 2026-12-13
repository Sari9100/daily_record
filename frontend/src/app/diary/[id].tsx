import { useState } from 'react';
import { ActivityIndicator, View } from 'react-native';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { AxiosError } from 'axios';

import { DiaryDetail } from '@/components/DiaryDetail';
import { DiaryForm } from '@/components/DiaryForm';
import { PhotoSection } from '@/components/PhotoSection';
import { EntryContainer } from '@/components/ledger/EntryContainer';
import { EmptyState } from '@/components/ui';
import { useDeleteDiary, useDiary, useUpdateDiary } from '@/api/diary';
import { confirmAsync } from '@/lib/confirm';

/**
 * 기록 클릭 시 먼저 보기 화면(DiaryDetail)이 뜨고, "수정" 버튼으로 편집 화면(DiaryForm)으로 전환.
 * [R-b §2.8] 단건 조회를 쓴다 — 이벤트 타임라인에서 캐시 없이 처음 열어도 동작한다.
 * [UX-6c P1·P18] `EntryContainer`(모바일 하단 시트, 그 외 오른쪽 패널) 안에서 보기·편집 모두 그린다.
 */
export default function DiaryDetailScreen() {
  const router = useRouter();
  const { id } = useLocalSearchParams<{ id: string }>();
  const numId = Number(id);

  const diaryQ = useDiary(numId);
  const diary = diaryQ.data;
  const updateMut = useUpdateDiary(numId);
  const deleteMut = useDeleteDiary();
  const [mode, setMode] = useState<'view' | 'edit'>('view');

  if (diaryQ.isLoading && !diary) {
    return (
      <EntryContainer title="기록" onClose={() => router.back()}>
        <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center' }}>
          <ActivityIndicator />
        </View>
      </EntryContainer>
    );
  }

  if (!diary) {
    const status = diaryQ.error instanceof AxiosError ? diaryQ.error.response?.status : undefined;
    return (
      <EntryContainer title="기록" onClose={() => router.back()}>
        <EmptyState text={status === 404 ? '기록을 찾을 수 없습니다.' : '기록을 찾을 수 없습니다. 목록에서 다시 열어주세요.'} />
      </EntryContainer>
    );
  }

  const remove = async () => {
    if (await confirmAsync('이 기록을 삭제할까요? (사진도 함께 삭제됩니다)')) {
      await deleteMut.mutateAsync(numId);
      router.back();
    }
  };

  if (mode === 'view') {
    return (
      <EntryContainer title="기록" onClose={() => router.back()}>
        <DiaryDetail diary={diary} onEdit={() => setMode('edit')} onDelete={remove} deleting={deleteMut.isPending} />
      </EntryContainer>
    );
  }

  return (
    <EntryContainer title="기록 편집" onClose={() => router.back()}>
      <DiaryForm
        initial={diary}
        submitting={updateMut.isPending}
        deleting={deleteMut.isPending}
        submitLabel="수정"
        onSubmit={async (body) => {
          await updateMut.mutateAsync(body);
          setMode('view');
        }}
        onDelete={remove}>
        <PhotoSection diaryId={numId} initialPhotos={diary.photos} />
      </DiaryForm>
    </EntryContainer>
  );
}
