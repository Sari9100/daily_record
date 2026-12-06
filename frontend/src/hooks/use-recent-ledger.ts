import { useTransactions } from '@/api/ledger';
import { recentAccountIds, recentCategoryIds, recentOrder, type AccountRole } from '@/lib/recentRank';
import type { Account, Category, CategoryType } from '@/domain/ledger';

/**
 * 가계부 입력 폼의 "최근 사용 순" 랭킹 소스(UX-2 §3.4·§3.5).
 * `GET /transactions?view=WRITTEN_BY_ME&page=0&size=50`을 한 번 불러와 계좌·카테고리 순위 계산에 공유한다.
 */
export function useRecentLedger() {
  const q = useTransactions({ view: 'WRITTEN_BY_ME', page: 0, size: 50 });
  const transactions = q.data?.content ?? [];

  const rankAccounts = (accounts: Account[], role: AccountRole): Account[] =>
    recentOrder(accounts, recentAccountIds(transactions, role));

  const rankCategories = (categories: Category[], type: CategoryType): Category[] =>
    recentOrder(categories, recentCategoryIds(transactions, type));

  const topCategories = (categories: Category[], type: CategoryType, n = 6): Category[] =>
    rankCategories(categories, type).slice(0, n);

  return {
    isLoading: q.isLoading,
    rankAccounts,
    rankCategories,
    topCategories,
  };
}
