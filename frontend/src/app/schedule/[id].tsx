import { ActivityIndicator, View } from 'react-native';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { AxiosError } from 'axios';

import { ScheduleForm } from '@/components/ScheduleForm';
import { EntryContainer } from '@/components/ledger/EntryContainer';
import { EmptyState } from '@/components/ui';
import { useTheme } from '@/hooks/use-theme';
import { useDeleteSchedule, useSchedule, useUpdateSchedule } from '@/api/schedule';
import { confirmAsync } from '@/lib/confirm';

/**
 * [R-b §2.8] 단건 조회를 쓴다 — 이벤트 타임라인에서 캐시 없이 처음 열어도 동작한다.
 * [UX-6c P1] `EntryContainer`(모바일 하단 시트, 그 외 오른쪽 패널) — 지금 거래 입력과 같은 틀.
 */
export default function EditScheduleScreen() {
  const theme = useTheme();
  const router = useRouter();
  const { id } = useLocalSearchParams<{ id: string }>();
  const numId = Number(id);

  const scheduleQ = useSchedule(numId);
  const schedule = scheduleQ.data;
  const updateMut = useUpdateSchedule(numId);
  const deleteMut = useDeleteSchedule();

  if (scheduleQ.isLoading && !schedule) {
    return (
      <EntryContainer title="일정 편집" onClose={() => router.back()}>
        <View style={{ flex: 1, backgroundColor: theme.background, alignItems: 'center', justifyContent: 'center' }}>
          <ActivityIndicator />
        </View>
      </EntryContainer>
    );
  }

  if (!schedule) {
    const status = scheduleQ.error instanceof AxiosError ? scheduleQ.error.response?.status : undefined;
    return (
      <EntryContainer title="일정 편집" onClose={() => router.back()}>
        <EmptyState text={status === 404 ? '일정을 찾을 수 없습니다.' : '일정을 찾을 수 없습니다. 목록에서 다시 열어주세요.'} />
      </EntryContainer>
    );
  }

  return (
    <EntryContainer title="일정 편집" onClose={() => router.back()}>
      <ScheduleForm
        initial={schedule}
        submitting={updateMut.isPending}
        deleting={deleteMut.isPending}
        submitLabel="수정"
        onSubmit={async (body) => {
          await updateMut.mutateAsync(body);
          router.back();
        }}
        onDelete={async () => {
          if (await confirmAsync('이 일정을 삭제할까요?')) {
            await deleteMut.mutateAsync(numId);
            router.back();
          }
        }}
      />
    </EntryContainer>
  );
}
