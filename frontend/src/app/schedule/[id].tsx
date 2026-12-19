import { useState } from 'react';
import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { AxiosError } from 'axios';
import { format, parseISO } from 'date-fns';
import { ko } from 'date-fns/locale';

import { ScheduleForm } from '@/components/ScheduleForm';
import { CommentThread } from '@/components/comment/CommentThread';
import { EntryContainer } from '@/components/ledger/EntryContainer';
import { DetailTabs, EmptyState, type DetailTabOption } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useDeleteSchedule, useSchedule, useUpdateSchedule } from '@/api/schedule';
import { confirmAsync } from '@/lib/confirm';
import type { Schedule } from '@/domain/schedule';

type DetailTabKey = 'detail' | 'comments';

/** [UX-9 W16] n이 0/null이면 숫자 없이. */
function commentTabLabel(commentCount: number | null | undefined): string {
  return commentCount && commentCount > 0 ? `💬 코멘트 ${commentCount}` : '💬 코멘트';
}

/** [UX-9 §2.2] 코멘트 탭 머리 줄 — 종일이면 "종일 · 날짜", 아니면 "날짜 시:분[ ~ 시:분]". */
function scheduleTimeLine(s: Schedule): string {
  if (s.allDay) {
    if (!s.startDate) return '종일';
    const start = format(parseISO(s.startDate), 'M월 d일 (E)', { locale: ko });
    const end = s.endDate && s.endDate !== s.startDate ? ` ~ ${format(parseISO(s.endDate), 'M월 d일 (E)', { locale: ko })}` : '';
    return `종일 · ${start}${end}`;
  }
  if (!s.startedAt) return '';
  const start = format(parseISO(s.startedAt), 'M월 d일 (E) HH:mm', { locale: ko });
  const end = s.endedAt ? ` ~ ${format(parseISO(s.endedAt), 'HH:mm')}` : '';
  return `${start}${end}`;
}

/**
 * [R-b §2.8] 단건 조회를 쓴다 — 이벤트 타임라인에서 캐시 없이 처음 열어도 동작한다.
 * [UX-6c P1] `EntryContainer`(모바일 하단 시트, 그 외 오른쪽 패널) — 지금 거래 입력과 같은 틀.
 * [UX-9 W2·W5] 위에 `DetailTabs`([일정] [💬 코멘트]) — `tab=comments`면 코멘트 탭으로 연다.
 */
export default function EditScheduleScreen() {
  const theme = useTheme();
  const router = useRouter();
  const { id, tab } = useLocalSearchParams<{ id: string; tab?: string }>();
  const numId = Number(id);

  const scheduleQ = useSchedule(numId);
  const schedule = scheduleQ.data;
  const updateMut = useUpdateSchedule(numId);
  const deleteMut = useDeleteSchedule();
  const [activeTab, setActiveTab] = useState<DetailTabKey>(tab === 'comments' ? 'comments' : 'detail');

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

  const tabs: DetailTabOption<DetailTabKey>[] = [
    { value: 'detail', label: '일정' },
    { value: 'comments', label: commentTabLabel(schedule.commentCount) },
  ];

  return (
    <EntryContainer title="일정 편집" onClose={() => router.back()}>
      <View style={styles.flex}>
        <DetailTabs tabs={tabs} value={activeTab} onChange={setActiveTab} style={styles.tabsMargin} />
        <View style={[styles.flex, activeTab !== 'detail' && styles.hidden]}>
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
        </View>
        {activeTab === 'comments' && (
          <CommentThread
            targetType="SCHEDULE"
            targetId={numId}
            header={
              <View style={styles.commentHeader}>
                <Text style={[styles.commentTitle, { color: theme.text }]} numberOfLines={1}>
                  {schedule.title}
                </Text>
                <Text style={[styles.commentTime, { color: theme.textSecondary }]}>{scheduleTimeLine(schedule)}</Text>
              </View>
            }
          />
        )}
      </View>
    </EntryContainer>
  );
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  hidden: { display: 'none' },
  tabsMargin: { paddingHorizontal: Spacing.three },
  commentHeader: { gap: 2, marginBottom: Spacing.two },
  commentTitle: { fontSize: 15, fontWeight: '700' },
  commentTime: { fontSize: 12 },
});
