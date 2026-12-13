import { useQueries } from '@tanstack/react-query';
import { format } from 'date-fns';

import { fetchAccountLimits, useAccounts } from '@/api/ledger';
import { useFamilyMembers } from '@/api/schedule';
import { useAuthStore } from '@/store/auth';

export type LimitAlert = {
  accountId: number;
  accountName: string;
  personId: number;
  name: string;
  used: number;
  limit: number;
  percent: number;
};

export type SharedLimitCard = {
  accountId: number;
  accountName: string;
  ownerName: string;
  used: number;
  limit: number;
  remaining: number;
};

/**
 * [Y5·Y6] 내가 소유한 계좌(grants에 monthlyLimit 있음) + 내가 공유받은 계좌(myGrant.monthlyLimit 있음)
 * 마다 `['accountLimits', id, month]`(S7 기존 키)를 `useQueries`로 한 번씩 조회한다.
 */
export function useHomeLimits() {
  const month = format(new Date(), 'yyyy-MM');
  const accountsQ = useAccounts();
  const familyQ = useFamilyMembers();
  const me = useAuthStore((s) => s.me);

  const accounts = accountsQ.data ?? [];
  const ownedWithLimit = accounts.filter((a) => a.relation === 'OWNER' && (a.grants ?? []).some((g) => g.monthlyLimit != null));
  const sharedWithLimit = accounts.filter((a) => a.relation === 'GRANTEE' && a.myGrant?.monthlyLimit != null);
  const targets = [...ownedWithLimit, ...sharedWithLimit];

  const results = useQueries({
    queries: targets.map((a) => ({
      queryKey: ['accountLimits', a.id, month],
      queryFn: () => fetchAccountLimits(a.id, month),
    })),
  });
  const ownedResults = results.slice(0, ownedWithLimit.length);
  const sharedResults = results.slice(ownedWithLimit.length);

  const alerts: LimitAlert[] = [];
  ownedWithLimit.forEach((a, i) => {
    for (const r of ownedResults[i]?.data ?? []) {
      if (r.limit == null || r.limit <= 0) continue;
      const percent = Math.round((r.used / r.limit) * 100);
      if (percent < 80) continue;
      alerts.push({ accountId: a.id, accountName: a.name, personId: r.personId, name: r.name ?? '구성원', used: r.used, limit: r.limit, percent });
    }
  });
  alerts.sort((x, y) => y.percent - x.percent);

  const sharedCards: SharedLimitCard[] = [];
  sharedWithLimit.forEach((a, i) => {
    const rows = sharedResults[i]?.data ?? [];
    const mine = me ? rows.find((r) => r.personId === me.personId) : undefined;
    if (!mine || mine.limit == null) return;
    const owner = familyQ.data?.find((m) => m.personId === a.ownerPersonId);
    sharedCards.push({
      accountId: a.id,
      accountName: a.name,
      ownerName: owner?.name ?? '가족',
      used: mine.used,
      limit: mine.limit,
      remaining: mine.remaining ?? mine.limit - mine.used,
    });
  });

  return {
    isLoading: accountsQ.isLoading || results.some((r) => r.isLoading),
    isError: accountsQ.isError || results.some((r) => r.isError),
    refetch: () => {
      accountsQ.refetch();
      results.forEach((r) => r.refetch());
    },
    alerts: alerts.slice(0, 2),
    sharedCards,
  };
}
