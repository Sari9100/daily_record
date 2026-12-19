import { useInfiniteQuery, useMutation, useQuery, useQueryClient, type QueryClient } from '@tanstack/react-query';
import { api } from './client';
import type { ApiResponse } from '@/domain/types';
import type { Comment, CommentCreate, CommentTargetType, CommentUpdate, Mentionable } from '@/domain/comment';

/** [W6] 오래된 순, 서버 기본 정렬 그대로. 마지막 페이지가 이 값이면 "더 보기"를 보인다. */
export const COMMENTS_PAGE_SIZE = 50;

async function fetchComments(targetType: CommentTargetType, targetId: number, cursor: number | undefined): Promise<Comment[]> {
  const res = await api.get<ApiResponse<Comment[]>>('/comments', {
    params: { targetType, targetId, cursor, limit: COMMENTS_PAGE_SIZE },
  });
  if (!res.data.data) {
    throw new Error(res.data.error?.message ?? '코멘트를 불러오지 못했습니다.');
  }
  return res.data.data;
}

/** [W6, W14] 대상을 볼 수 없거나 삭제됐으면(404) 그대로 던진다 — 호출부가 `EmptyState`로 보인다. */
export function useComments(targetType: CommentTargetType, targetId: number) {
  return useInfiniteQuery({
    queryKey: ['comments', targetType, targetId],
    queryFn: ({ pageParam }: { pageParam: number | undefined }) => fetchComments(targetType, targetId, pageParam),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (lastPage) => (lastPage.length >= COMMENTS_PAGE_SIZE ? lastPage[lastPage.length - 1]?.id : undefined),
    enabled: Number.isFinite(targetId),
    retry: false,
  });
}

async function fetchMentionable(targetType: CommentTargetType, targetId: number): Promise<Mentionable[]> {
  const res = await api.get<ApiResponse<Mentionable[]>>('/comments/mentionable', { params: { targetType, targetId } });
  return res.data.data ?? [];
}

/** [W10] "볼 수 있는 사람" 안내 줄과 멘션 팝업이 함께 쓴다 — 대상마다 한 번만 조회. */
export function useCommentMentionable(targetType: CommentTargetType, targetId: number) {
  return useQuery({
    queryKey: ['commentMentionable', targetType, targetId],
    queryFn: () => fetchMentionable(targetType, targetId),
    enabled: Number.isFinite(targetId),
  });
}

/** [W15] 대상별 무효화 — 코멘트 자체의 키 + 그 대상의 개수(commentCount)에 영향 있는 기존 키만. */
function invalidateForTarget(qc: QueryClient, targetType: CommentTargetType, targetId: number) {
  qc.invalidateQueries({ queryKey: ['comments', targetType, targetId] });
  qc.invalidateQueries({ queryKey: ['commentMentionable', targetType, targetId] });
  if (targetType === 'TRANSACTION') {
    qc.invalidateQueries({ queryKey: ['transaction', targetId] });
    qc.invalidateQueries({ queryKey: ['transactions'] });
    qc.invalidateQueries({ queryKey: ['timeline'] });
  } else if (targetType === 'SCHEDULE') {
    qc.invalidateQueries({ queryKey: ['schedule', targetId] });
    qc.invalidateQueries({ queryKey: ['timeline'] });
  } else if (targetType === 'DIARY') {
    qc.invalidateQueries({ queryKey: ['diary', targetId] });
    qc.invalidateQueries({ queryKey: ['timeline'] });
  } else {
    qc.invalidateQueries({ queryKey: ['collection', targetId] });
    qc.invalidateQueries({ queryKey: ['collections'] });
  }
}

export function useCreateComment() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (body: CommentCreate) => {
      const res = await api.post<ApiResponse<Comment>>('/comments', body);
      if (!res.data.data) throw new Error(res.data.error?.message ?? '코멘트를 보내지 못했습니다.');
      return res.data.data;
    },
    onSuccess: (_data, variables) => invalidateForTarget(qc, variables.targetType, variables.targetId),
  });
}

export function useUpdateComment(id: number, targetType: CommentTargetType, targetId: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (body: CommentUpdate) => {
      const res = await api.patch<ApiResponse<Comment>>(`/comments/${id}`, body);
      if (!res.data.data) throw new Error(res.data.error?.message ?? '코멘트를 수정하지 못했습니다.');
      return res.data.data;
    },
    onSuccess: () => invalidateForTarget(qc, targetType, targetId),
  });
}

export function useDeleteComment(targetType: CommentTargetType, targetId: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => api.delete(`/comments/${id}`).then(() => undefined),
    onSuccess: () => invalidateForTarget(qc, targetType, targetId),
  });
}
