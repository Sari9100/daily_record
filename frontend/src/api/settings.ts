import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from './client';
import type { ApiResponse, MemberColor } from '@/domain/types';
import type { StatsBasis } from '@/domain/ledger';

export type DetailLevel = 'FULL' | 'SUMMARY';
export type ViewMode = 'INLINE' | 'CALENDAR';
export type PersonSetting = {
  sharedScheduleDetailLevel: DetailLevel;
  ledgerDefaultView: ViewMode;
  scheduleDefaultView: ViewMode;
  diaryDefaultView: ViewMode;
  /** 자녀 전용(S2). 부모 본인에게는 의미 없는 값이지만 응답엔 항상 내려온다. */
  shareLedgerWithParents: boolean;
  /** 실제 배정된 색의 참고용 사본. 변경은 `useUpdateMemberColor`(전용 엔드포인트)로만 한다. */
  memberColor: MemberColor | null;
  /** 통계 기본 기준(S4). 응답은 항상 해석된 값(저장값 없으면 역할 기본값 — 서버가 계산). */
  statsDefaultBasis: StatsBasis;
  /** [S5] 공유 계좌 사용 알림(SHARED_ACCOUNT_SPEND) 수신 여부. */
  notifySharedSpend: boolean;
  /** [S5] 위 알림의 금액 하한(원). null = 하한 없음(모두 알림). */
  notifyMinAmount: number | null;
  /** [S8, UX-9] 내 항목에 코멘트·멘션이 달렸을 때 알림 수신 여부. */
  notifyComments: boolean;
  /** [N-4a] 아침 8시 오늘 일정 푸시 수신 여부(계정 단위). */
  notifyDailyBrief: boolean;
};

const DEFAULT_SETTINGS: PersonSetting = {
  sharedScheduleDetailLevel: 'FULL',
  ledgerDefaultView: 'CALENDAR',
  scheduleDefaultView: 'CALENDAR',
  diaryDefaultView: 'CALENDAR',
  shareLedgerWithParents: true,
  memberColor: null,
  statsDefaultBasis: 'ACCOUNT_OWNER',
  notifySharedSpend: true,
  notifyMinAmount: null,
  notifyComments: true,
  notifyDailyBrief: true,
};

export function useSettings() {
  return useQuery({
    queryKey: ['settings'],
    queryFn: async () => {
      const res = await api.get<ApiResponse<PersonSetting>>('/me/settings');
      return res.data.data ?? DEFAULT_SETTINGS;
    },
  });
}

/**
 * PUT은 설정 전체를 보낸다(부분 업데이트 아님) — 현재 캐시값을 베이스로 변경분만 덮어써 전송.
 * `memberColor`는 이 엔드포인트가 아니라 전용 `useUpdateMemberColor`로만 바꾼다.
 */
export function useUpdateSettings() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (patch: Partial<Omit<PersonSetting, 'memberColor'>>) => {
      const current = qc.getQueryData<PersonSetting>(['settings']) ?? DEFAULT_SETTINGS;
      const body: PersonSetting = { ...current, ...patch };
      const res = await api.put<ApiResponse<PersonSetting>>('/me/settings', body);
      if (!res.data.data) throw new Error(res.data.error?.message ?? '설정 저장에 실패했습니다.');
      return res.data.data;
    },
    onSuccess: (data) => {
      qc.setQueryData(['settings'], data);
      qc.invalidateQueries({ queryKey: ['schedules'] });
    },
  });
}

/**
 * 구성원 색 변경(S2, `PUT /me/settings/member-color`). body `{ color: MemberColor | null }`,
 * null=기본값(자동 배정)으로 초기화. 다른 구성원이 쓰는 색을 고르면 422 `MEMBER_COLOR_TAKEN`
 * (axios 인터셉터가 `error.message`를 서버 한국어 메시지로 바꿔준다).
 */
/**
 * [S5 N13, N-4a] 알림 수신 설정, `PUT /me/settings/notifications`. 전체 교체 — notifyMinAmount=null
 * 은 하한 없음. `notifyDailyBrief`는 늘 같이 보낸다(안 보내면 서버가 null로 받아 "유지"하지만, 이
 * 엔드포인트를 부르는 모든 화면 코드가 항상 현재 값을 동봉하는 쪽으로 통일한다, UX-9 W19와 같은 방식).
 */
export function useUpdateNotificationSettings() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (body: {
      notifySharedSpend: boolean;
      notifyMinAmount: number | null;
      notifyComments: boolean;
      notifyDailyBrief: boolean;
    }) => {
      const res = await api.put<ApiResponse<PersonSetting>>('/me/settings/notifications', body);
      if (!res.data.data) throw new Error(res.data.error?.message ?? '알림 설정 저장에 실패했습니다.');
      return res.data.data;
    },
    onSuccess: (data) => {
      qc.setQueryData(['settings'], data);
    },
  });
}

export function useUpdateMemberColor() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (color: MemberColor | null) => {
      const res = await api.put<ApiResponse<PersonSetting>>('/me/settings/member-color', { color });
      if (!res.data.data) throw new Error(res.data.error?.message ?? '색 변경에 실패했습니다.');
      return res.data.data;
    },
    onSuccess: (data) => {
      qc.setQueryData(['settings'], data);
      // GET /family 의 각 구성원 color 가 바뀌므로 함께 갱신.
      qc.invalidateQueries({ queryKey: ['family'] });
    },
  });
}
