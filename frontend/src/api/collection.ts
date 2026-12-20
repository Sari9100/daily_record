import { useMutation, useQuery, useQueryClient, type QueryClient } from '@tanstack/react-query';
import { api } from './client';
import type { ApiResponse } from '@/domain/types';
import type {
  Collection,
  CollectionCandidates,
  CollectionCreate,
  CollectionItemsBody,
  CollectionItemsResult,
  CollectionSummary,
} from '@/domain/collection';

export type CollectionListFilters = { year?: number; tagId?: number; memberId?: number };

export function useCollections(filters?: CollectionListFilters) {
  const params = filters ?? {};
  return useQuery({
    queryKey: ['collections', params],
    queryFn: async () => {
      const res = await api.get<ApiResponse<Collection[]>>('/collections', { params });
      return res.data.data ?? [];
    },
  });
}

export function useCachedCollection(id: number): Collection | undefined {
  const qc = useQueryClient();
  for (const [, list] of qc.getQueriesData<Collection[]>({ queryKey: ['collections'] })) {
    const found = list?.find((c) => c.id === id);
    if (found) return found;
  }
  return undefined;
}

/** 단건(§2.3) — `GET /collections/{id}`. initialData 는 목록 캐시에 있으면 그 값(없으면 fetch만). */
export function useCollection(id: number) {
  const cached = useCachedCollection(id);
  return useQuery({
    queryKey: ['collection', id],
    queryFn: async () => {
      const res = await api.get<ApiResponse<Collection>>(`/collections/${id}`);
      if (!res.data.data) throw new Error(res.data.error?.message ?? '이벤트를 불러오지 못했습니다.');
      return res.data.data;
    },
    initialData: cached,
    enabled: Number.isFinite(id) && id > 0,
    retry: false,
  });
}

export function useCollectionSummary(id: number) {
  return useQuery({
    queryKey: ['collection-summary', id],
    queryFn: async () => {
      const res = await api.get<ApiResponse<CollectionSummary>>(`/collections/${id}/summary`);
      if (!res.data.data) throw new Error(res.data.error?.message ?? '요약을 불러오지 못했습니다.');
      return res.data.data;
    },
    enabled: Number.isFinite(id),
  });
}

/** [R-b §2.4] 가져오기 후보. from/to 는 로컬 날짜 YYYY-MM-DD. */
export function useCollectionCandidates(from: string | null, to: string | null, enabled: boolean) {
  return useQuery({
    queryKey: ['collection-candidates', from, to],
    queryFn: async () => {
      const res = await api.get<ApiResponse<CollectionCandidates>>('/collections/candidates', {
        params: { from, to },
      });
      if (!res.data.data) throw new Error(res.data.error?.message ?? '후보를 불러오지 못했습니다.');
      return res.data.data;
    },
    enabled: enabled && !!from && !!to,
  });
}

/** 무효화 헬퍼(§1.2) — 생성·수정·삭제·연결 성공 시, 그리고 다른 도메인(§1.3)에서 호출한다. */
export function invalidateCollections(qc: QueryClient) {
  qc.invalidateQueries({ queryKey: ['collections'] });
  qc.invalidateQueries({ queryKey: ['collection'] });
  qc.invalidateQueries({ queryKey: ['collection-summary'] });
  qc.invalidateQueries({ queryKey: ['collection-candidates'] });
  qc.invalidateQueries({ queryKey: ['timeline'] });
}

export function useCreateCollection() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (body: CollectionCreate) => {
      const res = await api.post<ApiResponse<Collection>>('/collections', body);
      if (!res.data.data) throw new Error(res.data.error?.message ?? '이벤트 저장에 실패했습니다.');
      return res.data.data;
    },
    onSuccess: () => invalidateCollections(qc),
  });
}

export function useUpdateCollection() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, body }: { id: number; body: CollectionCreate }) => {
      const res = await api.put<ApiResponse<Collection>>(`/collections/${id}`, body);
      if (!res.data.data) throw new Error(res.data.error?.message ?? '이벤트 수정에 실패했습니다.');
      return res.data.data;
    },
    onSuccess: () => invalidateCollections(qc),
  });
}

export function useDeleteCollection() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => api.delete(`/collections/${id}`).then(() => undefined),
    onSuccess: () => invalidateCollections(qc),
  });
}

/** [UX-D V7] 대표 사진 지정/해제 — `photoId=null`이면 해제. 성공 시 목록·상세·캘린더 쿼리 무효화. */
export function useSetCover() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, photoId }: { id: number; photoId: number | null }) => {
      const res = await api.put<ApiResponse<Collection>>(`/collections/${id}/cover`, { photoId });
      if (!res.data.data) throw new Error(res.data.error?.message ?? '대표 사진 지정에 실패했습니다.');
      return res.data.data;
    },
    onSuccess: () => invalidateCollections(qc),
  });
}

/** [R-b §2.5] 가져오기 후보 일괄 연결. */
export function useLinkCollectionItems() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, body }: { id: number; body: CollectionItemsBody }) => {
      const res = await api.post<ApiResponse<CollectionItemsResult>>(`/collections/${id}/items`, body);
      if (!res.data.data) throw new Error(res.data.error?.message ?? '가져오기에 실패했습니다.');
      return res.data.data;
    },
    onSuccess: () => invalidateCollections(qc),
  });
}
