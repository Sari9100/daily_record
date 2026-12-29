import { useState } from 'react';
import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { AxiosError } from 'axios';

import { DiaryDetail } from '@/components/DiaryDetail';
import { DiaryForm } from '@/components/DiaryForm';
import { PhotoSection } from '@/components/PhotoSection';
import { CommentThread } from '@/components/comment/CommentThread';
import { EntryContainer } from '@/components/ledger/EntryContainer';
import { DetailTabs, EmptyState, type DetailTabOption } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useDeleteDiary, useDiary, useUpdateDiary } from '@/api/diary';
import { confirmAsync } from '@/lib/confirm';

type DetailTabKey = 'detail' | 'comments';

/** [UX-9 W16] n이 0/null이면 숫자 없이. */
function commentTabLabel(commentCount: number | null | undefined): string {
  return commentCount && commentCount > 0 ? `💬 코멘트 ${commentCount}` : '💬 코멘트';
}

/**
 * 기록 클릭 시 먼저 보기 화면(DiaryDetail)이 뜨고, "수정" 버튼으로 편집 화면(DiaryForm)으로 전환.
 * [R-b §2.8] 단건 조회를 쓴다 — 이벤트 타임라인에서 캐시 없이 처음 열어도 동작한다.
 * [UX-6c P1·P18] `EntryContainer`(모바일 하단 시트, 그 외 오른쪽 패널) 안에서 보기·편집 모두 그린다.
 * [UX-9 W2·W5] 보기 모드일 때만 위에 `DetailTabs`([기록] [💬 코멘트]) — 편집 모드는 탭 없이 그대로.
 */
export default function DiaryDetailScreen() {
  const router = useRouter();
  const theme = useTheme();
  const { id, tab } = useLocalSearchParams<{ id: string; tab?: string }>();
  const numId = Number(id);

  const diaryQ = useDiary(numId);
  const diary = diaryQ.data;
  const updateMut = useUpdateDiary(numId);
  const deleteMut = useDeleteDiary();
  const [mode, setMode] = useState<'view' | 'edit'>('view');
  const [activeTab, setActiveTab] = useState<DetailTabKey>(tab === 'comments' ? 'comments' : 'detail');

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
    const tabs: DetailTabOption<DetailTabKey>[] = [
      { value: 'detail', label: '기록' },
      { value: 'comments', label: commentTabLabel(diary.commentCount) },
    ];
    const headerTitle = diary.title ?? diary.content.split('\n')[0] ?? '기록';
    return (
      <EntryContainer title="기록" onClose={() => router.back()}>
        <View style={styles.flex}>
          <DetailTabs tabs={tabs} value={activeTab} onChange={setActiveTab} style={styles.tabsMargin} />
          <View style={[styles.flex, activeTab !== 'detail' && styles.hidden]}>
            <DiaryDetail diary={diary} onEdit={() => setMode('edit')} onDelete={remove} deleting={deleteMut.isPending} />
          </View>
          {activeTab === 'comments' && (
            <CommentThread
              targetType="DIARY"
              targetId={numId}
              header={
                <View style={styles.commentHeader}>
                  <Text style={[styles.commentTitle, { color: theme.text }]} numberOfLines={1}>
                    {headerTitle}
                  </Text>
                  <Text style={[styles.commentTime, { color: theme.textSecondary }]}>{diary.recordedOn}</Text>
                </View>
              }
            />
          )}
        </View>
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
        <PhotoSection diaryId={numId} initialPhotos={diary.photos} recordedOn={diary.recordedOn} collectionId={diary.collectionId} />
      </DiaryForm>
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
