import { useLocalSearchParams, useRouter } from 'expo-router';

import { ScheduleForm } from '@/components/ScheduleForm';
import { EntryContainer } from '@/components/ledger/EntryContainer';
import { useCreateSchedule } from '@/api/schedule';
import type { Schedule } from '@/domain/schedule';

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;

export default function NewScheduleScreen() {
  const router = useRouter();
  const { collectionId, date } = useLocalSearchParams<{ collectionId?: string; date?: string }>();
  const createMut = useCreateSchedule();

  // [UX-6b Z12] 캘린더의 날짜 문맥 ＋ 추가 — 그 날짜 09:00(로컬)을 미리 채운다.
  const initial: Partial<Schedule> = {};
  if (collectionId) initial.collectionId = Number(collectionId);
  if (date && DATE_RE.test(date)) {
    initial.allDay = false;
    initial.startedAt = new Date(`${date}T09:00:00`).toISOString();
  }

  return (
    <EntryContainer title="새 일정" onClose={() => router.back()}>
      <ScheduleForm
        initial={Object.keys(initial).length > 0 ? initial : undefined}
        submitting={createMut.isPending}
        submitLabel="저장"
        onSubmit={async (body) => {
          await createMut.mutateAsync(body);
          router.back();
        }}
      />
    </EntryContainer>
  );
}
