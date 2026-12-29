import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from './client';
import type { ApiResponse, PageResponse } from '@/domain/types';

/** architecture/53 1단계 — 결제 알림 자동 연동(수신·기기 관리). */
export type CapturePlatform = 'IOS' | 'ANDROID';
export type CaptureAppCode = 'KAKAOBANK' | 'SHINHANBANK' | 'SHINHANCARD' | 'HYUNDAICARD' | 'UNKNOWN';
export type CaptureStatus = 'RECEIVED' | 'DUPLICATE' | 'NEEDS_REVIEW' | 'IGNORED' | 'PROCESSED' | 'FAILED';

export type CaptureDevice = {
  id: number;
  name: string;
  platform: CapturePlatform;
  lastSeenAt: string | null;
  isRevoked: boolean;
  createdAt: string;
};

export type CaptureDeviceCreateResult = {
  id: number;
  name: string;
  platform: CapturePlatform;
  /** 평문 토큰 — 이 응답에만 담긴다. 화면을 벗어나면 다시 볼 방법이 없다. */
  token: string;
};

export type CaptureNotificationItem = {
  id: number;
  appCode: CaptureAppCode;
  title: string | null;
  subtitle: string | null;
  body: string | null;
  receivedAt: string;
  status: CaptureStatus;
};

async function fetchCaptureDevices(): Promise<CaptureDevice[]> {
  const res = await api.get<ApiResponse<CaptureDevice[]>>('/capture-devices');
  return res.data.data ?? [];
}

export function useCaptureDevices() {
  return useQuery({ queryKey: ['captureDevices'], queryFn: fetchCaptureDevices });
}

export function useCreateCaptureDevice() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (body: { name: string; platform: CapturePlatform }): Promise<CaptureDeviceCreateResult> => {
      const res = await api.post<ApiResponse<CaptureDeviceCreateResult>>('/capture-devices', body);
      if (!res.data.data) throw new Error(res.data.error?.message ?? '기기 등록에 실패했습니다.');
      return res.data.data;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['captureDevices'] }),
  });
}

export function useRevokeCaptureDevice() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => api.delete(`/capture-devices/${id}`).then(() => undefined),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['captureDevices'] }),
  });
}

async function fetchCaptureNotifications(status: CaptureStatus | null, page: number) {
  const res = await api.get<ApiResponse<PageResponse<CaptureNotificationItem>>>('/capture-notifications', {
    params: { status: status ?? undefined, page, size: 20 },
  });
  return res.data.data ?? { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };
}

export function useCaptureNotifications(status: CaptureStatus | null, page: number) {
  return useQuery({
    queryKey: ['captureNotifications', status, page],
    queryFn: () => fetchCaptureNotifications(status, page),
  });
}
