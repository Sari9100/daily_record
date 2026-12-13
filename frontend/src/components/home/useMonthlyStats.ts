import { useQuery } from '@tanstack/react-query';

import { api } from '@/api/client';
import type { ApiResponse } from '@/domain/types';
import type { Statistics } from '@/domain/ledger';

/**
 * [Y1] `api/ledger.ts`의 `useStatistics`는 `enabled`를 받지 않는다(§1 범위 밖) — 설정 도착 전 레거시
 * 요청(S4 N1 재발)을 막기 위해 같은 쿼리키(`['statistics', params]`, 가계부와 캐시 공유)로
 * `enabled: basis != null`을 추가해 직접 조회한다. `HeroCard`(Y1~Y4)와 홈의 H2 판정(Y13)이 같이 쓴다.
 */
export function useMonthlyStatsEnabled(from: string, to: string, basis: string | undefined) {
  const params = { from, to, basis };
  return useQuery({
    queryKey: ['statistics', params],
    queryFn: async () => {
      const res = await api.get<ApiResponse<Statistics>>('/transactions/statistics', { params });
      if (!res.data.data) throw new Error(res.data.error?.message ?? '이번 달 지출을 불러오지 못했습니다.');
      return res.data.data;
    },
    enabled: basis != null,
  });
}
