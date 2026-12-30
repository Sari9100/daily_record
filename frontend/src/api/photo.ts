import { Platform } from 'react-native';
import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from './client';
import type { ApiResponse } from '@/domain/types';
import type { DiaryPhoto } from '@/domain/diary';

type PageResponse<T> = { content: T[]; page: number; size: number; totalElements: number; totalPages: number };

type PresignResponse = {
  photoId: number;
  uploadUrl: string | null;
  storageKey: string;
  duplicated: boolean;
};

type PhotoResponse = {
  id: number;
  diaryId: number | null;
  url: string;
  width: number | null;
  height: number | null;
  takenAt: string | null;
  mimeType: string | null;
};

async function sha256Hex(buf: ArrayBuffer): Promise<string> {
  const digest = await globalThis.crypto.subtle.digest('SHA-256', buf);
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}

/** [architecture/55 P2] "YYYY-MM-DD" → 그 날짜의 로컬 정오 Instant(ISO). 하루 경계를 넘지 않기 위한
 * 관례(`PhotoMetaExtractor`의 날짜 처리와 같은 방향). */
function dateToNoonInstant(date: string): string {
  return new Date(`${date}T12:00:00`).toISOString();
}

/**
 * 사진 1장 업로드 (웹). presign → 바이너리 PUT → complete. photoHash 중복 시 업로드 생략.
 * `diaryId`가 null이면 기록 없는 사진(이벤트의 "사진만" 추가, A6·X17)으로 올라간다.
 * [UX-6c P16] `onProgress`(0~1)는 선택 — 바이너리 PUT의 업로드 진행률(웹 XHR)을 알린다.
 * 중복이라 PUT을 건너뛰면 바로 1을 넘긴다. 기존 두 인자 호출부는 그대로 동작한다.
 * [architecture/55 P2] `takenAt`("YYYY-MM-DD")은 선택 — EXIF 없는 사진의 기본값(보통 일기
 * recordedOn)이나 사용자가 업로드 전 고친 값. 로컬 정오 Instant로 변환해 `PresignRequest.takenAt`
 * 으로 보낸다. 서버는 클라이언트가 이미 채운 값을 EXIF로 덮어쓰지 않는다(`fillMissingMeta`, 무변경).
 */
export async function uploadPhoto(
  file: File,
  diaryId: number | null,
  onProgress?: (ratio: number) => void,
  takenAt?: string | null,
): Promise<DiaryPhoto> {
  if (Platform.OS !== 'web') {
    throw new Error('사진 업로드는 현재 웹에서만 지원됩니다(앱은 추후).');
  }
  const buf = await file.arrayBuffer();
  const hash = await sha256Hex(buf);

  const presignRes = await api.post<ApiResponse<PresignResponse>>('/photos/presign', {
    originalFilename: file.name || 'photo.jpg',
    mimeType: file.type || 'image/jpeg',
    fileSize: file.size,
    photoHash: hash,
    diaryId,
    takenAt: takenAt ? dateToNoonInstant(takenAt) : null,
  });
  const data = presignRes.data.data;
  if (!data) throw new Error(presignRes.data.error?.message ?? '사진 등록에 실패했습니다.');

  if (!data.duplicated) {
    await api.put(`/photos/${data.photoId}/binary`, buf, {
      headers: { 'Content-Type': 'application/octet-stream' },
      transformRequest: [(d) => d],
      onUploadProgress: onProgress ? (e) => onProgress(e.total ? e.loaded / e.total : 0) : undefined,
    });
  } else {
    onProgress?.(1);
  }
  const completeRes = await api.post<ApiResponse<PhotoResponse>>(`/photos/${data.photoId}/complete`, {
    width: null,
    height: null,
  });
  const p = completeRes.data.data;
  if (!p) throw new Error('사진 확정에 실패했습니다.');
  return { id: p.id, url: p.url, width: p.width, height: p.height, takenAt: p.takenAt };
}

/** 기존 호출부(`PhotoSection.tsx`) 호환용 얇은 래퍼. */
export function uploadPhotoToDiary(file: File, diaryId: number): Promise<DiaryPhoto> {
  return uploadPhoto(file, diaryId);
}

/** [architecture/55 P4] 이미 올라간 사진의 촬영일을 수동으로 바꾼다. 본인 소유만 성공(위반 404). */
export async function updatePhotoTakenAt(photoId: number, date: string): Promise<DiaryPhoto> {
  const res = await api.patch<ApiResponse<PhotoResponse>>(`/photos/${photoId}`, {
    takenAt: dateToNoonInstant(date),
  });
  const p = res.data.data;
  if (!p) throw new Error(res.data.error?.message ?? '촬영일 수정에 실패했습니다.');
  return { id: p.id, url: p.url, width: p.width, height: p.height, takenAt: p.takenAt };
}

/** [architecture/60 P5] 같은 이벤트 등 다른 곳의 기존 사진을 이 일기에도 첨부(서버가 storageKey를
 * 공유하는 새 행으로 복제, 멱등). 원본 열람권한 + 대상 일기 편집권한이 없으면 404. */
export async function attachEventPhoto(photoId: number, diaryId: number): Promise<DiaryPhoto> {
  const res = await api.post<ApiResponse<PhotoResponse>>(`/photos/${photoId}/attach-to-diary`, { diaryId });
  const p = res.data.data;
  if (!p) throw new Error(res.data.error?.message ?? '사진 첨부에 실패했습니다.');
  return { id: p.id, url: p.url, width: p.width, height: p.height, takenAt: p.takenAt };
}

export function useDeletePhoto() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => api.delete(`/photos/${id}`).then(() => undefined),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['diaries'] });
      qc.invalidateQueries({ queryKey: ['timeline'] });
      qc.invalidateQueries({ queryKey: ['photos-unsorted'] });
    },
  });
}

export type UnsortedPhoto = { id: number; url: string; takenAt: string | null };

export type ImportInboxResult = {
  imported: number;
  duplicates: number;
  errors: { filename: string; reason: string }[];
};

/** [architecture/64] "미정리 사진" 화면 — 내가 올렸고 기록·이벤트 어디에도 안 속한 사진. */
export function useUnsortedPhotos() {
  return useInfiniteQuery({
    queryKey: ['photos-unsorted'],
    queryFn: async ({ pageParam }) => {
      const res = await api.get<ApiResponse<PageResponse<PhotoResponse>>>('/photos/unsorted', {
        params: { page: pageParam, size: 60 },
      });
      if (!res.data.data) throw new Error(res.data.error?.message ?? '사진을 불러오지 못했습니다.');
      return res.data.data;
    },
    initialPageParam: 0,
    getNextPageParam: (lastPage) => (lastPage.page + 1 < lastPage.totalPages ? lastPage.page + 1 : undefined),
  });
}

/** [architecture/64] SD카드 등으로 서버 inbox 폴더에 미리 복사해둔 사진을 일괄 가져온다. */
export function useImportInbox() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async () => {
      const res = await api.post<ApiResponse<ImportInboxResult>>('/photos/import-inbox');
      if (!res.data.data) throw new Error(res.data.error?.message ?? '가져오기에 실패했습니다.');
      return res.data.data;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['photos-unsorted'] }),
  });
}

export type InboxFile = { filename: string; sizeBytes: number; supported: boolean; url: string };

/** [architecture/64 후속] 가져오기 전 미리보기 — 아직 등록 안 된 inbox 폴더 파일 목록. */
export function useInboxFiles(enabled: boolean) {
  return useQuery({
    queryKey: ['photos-inbox'],
    queryFn: async () => {
      const res = await api.get<ApiResponse<InboxFile[]>>('/photos/inbox');
      if (!res.data.data) throw new Error(res.data.error?.message ?? 'inbox 목록을 불러오지 못했습니다.');
      return res.data.data;
    },
    enabled,
  });
}

/** [architecture/64 후속] 등록하지 않을 파일을 가져오기 전에 inbox에서 바로 삭제(DB 행 생성 없음). */
export function useDeleteInboxFile() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (filename: string) =>
      api.delete('/photos/inbox', { params: { filename } }).then(() => undefined),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['photos-inbox'] }),
  });
}
