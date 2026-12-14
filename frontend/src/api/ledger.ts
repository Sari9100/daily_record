import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from './client';
import { invalidateCollections } from './collection';
import type { ApiResponse, PageResponse } from '@/domain/types';
import type {
  Account,
  AccountCreate,
  AccountSpending,
  Category,
  CategoryCreate,
  CategoryType,
  GrantUsage,
  LedgerHistoryItem,
  Statistics,
  StatsBasis,
  Transaction,
  TransactionCreate,
  TransactionHistoryItem,
  TransactionType,
} from '@/domain/ledger';

export type TransactionListParams = {
  from?: string;
  to?: string;
  type?: TransactionType;
  categoryId?: number;
  collectionId?: number;
  scope?: string;
  q?: string;
  view?: 'ALL' | 'WRITTEN_BY_ME' | 'MY_ACCOUNTS' | 'MEMBER' | 'FAMILY_ACCOUNTS' | 'MEMBER_ACCOUNTS';
  memberId?: number;
  page?: number;
  size?: number;
};

async function fetchTransactions(params: TransactionListParams): Promise<PageResponse<Transaction>> {
  const res = await api.get<ApiResponse<PageResponse<Transaction>>>('/transactions', { params });
  if (!res.data.data) {
    throw new Error(res.data.error?.message ?? '거래를 불러오지 못했습니다.');
  }
  return res.data.data;
}

export function useTransactions(params: TransactionListParams) {
  return useQuery({
    queryKey: ['transactions', params],
    queryFn: () => fetchTransactions(params),
  });
}

async function fetchTransaction(id: number): Promise<Transaction> {
  const res = await api.get<ApiResponse<Transaction>>(`/transactions/${id}`);
  if (!res.data.data) {
    throw new Error(res.data.error?.message ?? '거래를 불러오지 못했습니다.');
  }
  return res.data.data;
}

/** 단건 조회(S2, `GET /transactions/{id}`). 권한 밖이면 404. */
export function useTransaction(id: number) {
  return useQuery({
    queryKey: ['transaction', id],
    queryFn: () => fetchTransaction(id),
    enabled: Number.isFinite(id),
    retry: false,
  });
}

export type StatisticsParams = { from?: string; to?: string; scope?: string; basis?: StatsBasis; memberId?: number };

async function fetchStatistics(params: StatisticsParams): Promise<Statistics> {
  const res = await api.get<ApiResponse<Statistics>>('/transactions/statistics', { params });
  if (!res.data.data) {
    throw new Error(res.data.error?.message ?? '통계를 불러오지 못했습니다.');
  }
  return res.data.data;
}

export function useStatistics(params: StatisticsParams) {
  return useQuery({
    queryKey: ['statistics', params],
    queryFn: () => fetchStatistics(params),
  });
}

export type DayExpense = { date: string; expense: number };

/** [R-b V8, UX-6a §1] `GET /transactions/statistics/daily`(최대 62일) — 지출이 있는 날만. */
async function fetchDailyExpense(from: string, to: string, basis?: StatsBasis): Promise<DayExpense[]> {
  const res = await api.get<ApiResponse<DayExpense[]>>('/transactions/statistics/daily', { params: { from, to, basis } });
  return res.data.data ?? [];
}

/** `from`/`to` 는 로컬 날짜(YYYY-MM-DD). `enabled`가 false면 조회하지 않는다(설정 도착 전 등, Y1). */
export function useDailyExpense(from: string, to: string, basis: StatsBasis | undefined, enabled: boolean) {
  return useQuery({
    queryKey: ['dailyExpense', from, to, basis],
    queryFn: () => fetchDailyExpense(from, to, basis),
    enabled,
  });
}

async function fetchAccounts(): Promise<Account[]> {
  const res = await api.get<ApiResponse<Account[]>>('/accounts');
  return res.data.data ?? [];
}

export function useAccounts() {
  return useQuery({ queryKey: ['accounts'], queryFn: fetchAccounts });
}

async function fetchCategories(type?: CategoryType): Promise<Category[]> {
  const res = await api.get<ApiResponse<Category[]>>('/categories', {
    params: type ? { type } : undefined,
  });
  return res.data.data ?? [];
}

export function useCategories(type?: CategoryType) {
  return useQuery({ queryKey: ['categories', type ?? 'ALL'], queryFn: () => fetchCategories(type) });
}

async function createTransaction(body: TransactionCreate): Promise<Transaction> {
  const res = await api.post<ApiResponse<Transaction>>('/transactions', body);
  if (!res.data.data) {
    throw new Error(res.data.error?.message ?? '거래 저장에 실패했습니다.');
  }
  return res.data.data;
}

export function useCreateTransaction() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: createTransaction,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['transactions'] });
      qc.invalidateQueries({ queryKey: ['transaction'] });
      qc.invalidateQueries({ queryKey: ['timeline'] });
      qc.invalidateQueries({ queryKey: ['accountLimits'] }); // [S7]
      qc.invalidateQueries({ queryKey: ['accountSpending'] }); // [UX-4]
      qc.invalidateQueries({ queryKey: ['dailyExpense'] }); // [UX-6a]
      invalidateCollections(qc); // [UX-5 §1.3]
    },
  });
}

async function updateTransaction(id: number, body: TransactionCreate): Promise<Transaction> {
  const res = await api.put<ApiResponse<Transaction>>(`/transactions/${id}`, body);
  if (!res.data.data) {
    throw new Error(res.data.error?.message ?? '거래 수정에 실패했습니다.');
  }
  return res.data.data;
}

export function useUpdateTransaction(id: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: TransactionCreate) => updateTransaction(id, body),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['transactions'] });
      qc.invalidateQueries({ queryKey: ['transaction', id] });
      qc.invalidateQueries({ queryKey: ['timeline'] });
      qc.invalidateQueries({ queryKey: ['accountLimits'] }); // [S7]
      qc.invalidateQueries({ queryKey: ['accountSpending'] }); // [UX-4]
      qc.invalidateQueries({ queryKey: ['dailyExpense'] }); // [UX-6a]
      invalidateCollections(qc); // [UX-5 §1.3]
    },
  });
}

export function useDeleteTransaction() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => api.delete(`/transactions/${id}`).then(() => undefined),
    onSuccess: (_data, id) => {
      qc.invalidateQueries({ queryKey: ['transactions'] });
      qc.invalidateQueries({ queryKey: ['transaction', id] });
      qc.invalidateQueries({ queryKey: ['timeline'] });
      qc.invalidateQueries({ queryKey: ['accountLimits'] }); // [S7]
      qc.invalidateQueries({ queryKey: ['accountSpending'] }); // [UX-4]
      qc.invalidateQueries({ queryKey: ['dailyExpense'] }); // [UX-6a]
      invalidateCollections(qc); // [UX-5 §1.3]
    },
  });
}

/** 가계부 다중선택 → 묶음 일괄연결. */
export function useLinkTransactionsToCollection() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ transactionIds, collectionId }: { transactionIds: number[]; collectionId: number | null }) => {
      const res = await api.post<ApiResponse<number>>('/transactions/link-collection', { transactionIds, collectionId });
      if (res.data.data == null) throw new Error(res.data.error?.message ?? '이벤트 연결에 실패했습니다.');
      return res.data.data;
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['transactions'] });
      qc.invalidateQueries({ queryKey: ['timeline'] });
      invalidateCollections(qc); // [UX-5 §1.3] — collection-summary 포함
    },
  });
}

// ---- 계좌 CRUD ----

export function useCreateAccount() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (body: AccountCreate) => {
      const res = await api.post<ApiResponse<Account>>('/accounts', body);
      if (!res.data.data) throw new Error(res.data.error?.message ?? '계좌 저장에 실패했습니다.');
      return res.data.data;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['accounts'] }),
  });
}

export function useUpdateAccount() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, body }: { id: number; body: AccountCreate }) => {
      const res = await api.put<ApiResponse<Account>>(`/accounts/${id}`, body);
      if (!res.data.data) throw new Error(res.data.error?.message ?? '계좌 수정에 실패했습니다.');
      return res.data.data;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['accounts'] }),
  });
}

export function useDeleteAccount() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => api.delete(`/accounts/${id}`).then(() => undefined),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['accounts'] }),
  });
}

// ---- 계좌 공유(grant, architecture/25 §3.3) ----

export type AccountGrantInput = { canSpend: boolean; canViewAll: boolean; monthlyLimit?: number | null };

/** 공유 생성·수정(둘 다 false면 서버가 해제로 처리). 응답은 갱신된 Account. */
export function useSetAccountGrant() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ accountId, personId, body }: { accountId: number; personId: number; body: AccountGrantInput }) => {
      const res = await api.put<ApiResponse<Account>>(`/accounts/${accountId}/grants/${personId}`, body);
      if (!res.data.data) throw new Error(res.data.error?.message ?? '공유 설정에 실패했습니다.');
      return res.data.data;
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['accounts'] });
      qc.invalidateQueries({ queryKey: ['accountLimits'] }); // [S7]
    },
  });
}

// ---- [S7] 월 한도(architecture/28) ----

/** export: UX-6a 홈의 `useQueries` 묶음 조회가 같은 쿼리키·함수를 재사용한다(캐시·무효화 공유). */
export async function fetchAccountLimits(accountId: number, month: string): Promise<GrantUsage[]> {
  const res = await api.get<ApiResponse<GrantUsage[]>>(`/accounts/${accountId}/limits`, { params: { month } });
  return res.data.data ?? [];
}

/** `GET /accounts/{id}/limits?month=YYYY-MM`. accountId 가 없으면 쿼리를 보내지 않는다. */
export function useAccountLimits(accountId: number | null, month: string) {
  return useQuery({
    queryKey: ['accountLimits', accountId, month],
    queryFn: () => fetchAccountLimits(accountId as number, month),
    enabled: accountId != null,
  });
}

// ---- [UX-4] 계좌별 이번 달 지출(architecture/29 §2.1, W2) ----

async function fetchAccountSpending(month: string): Promise<AccountSpending[]> {
  const res = await api.get<ApiResponse<AccountSpending[]>>('/accounts/spending', { params: { month } });
  return res.data.data ?? [];
}

export function useAccountSpending(month: string) {
  return useQuery({
    queryKey: ['accountSpending', month],
    queryFn: () => fetchAccountSpending(month),
  });
}

// ---- 카테고리 CRUD ----

export function useCreateCategory() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (body: CategoryCreate) => {
      const res = await api.post<ApiResponse<Category>>('/categories', body);
      if (!res.data.data) throw new Error(res.data.error?.message ?? '카테고리 저장에 실패했습니다.');
      return res.data.data;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['categories'] }),
  });
}

export function useUpdateCategory() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, body }: { id: number; body: CategoryCreate }) => {
      const res = await api.put<ApiResponse<Category>>(`/categories/${id}`, body);
      if (!res.data.data) throw new Error(res.data.error?.message ?? '카테고리 수정에 실패했습니다.');
      return res.data.data;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['categories'] }),
  });
}

export function useDeleteCategory() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => api.delete(`/categories/${id}`).then(() => undefined),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['categories'] }),
  });
}

// ---- [S6, architecture/36] 변경 이력·복원 ----

/** [H14] 단건 변경 이력(시각 오름차순) — 작성자 또는 소유자만, 그 외 404. */
export function useTransactionHistory(id: number) {
  return useQuery({
    queryKey: ['transactionHistory', id],
    queryFn: async () => {
      const res = await api.get<ApiResponse<TransactionHistoryItem[]>>(`/transactions/${id}/history`);
      return res.data.data ?? [];
    },
    enabled: Number.isFinite(id),
  });
}

const LEDGER_HISTORY_PAGE_SIZE = 30;

/** [H15, UX-7 U14] 변경 내역 목록 — `useInfiniteQuery`로 cursor(마지막 historyId)를 이어 받는다. */
export function useLedgerHistory() {
  return useInfiniteQuery({
    queryKey: ['ledgerHistory'],
    queryFn: async ({ pageParam }: { pageParam: number | undefined }) => {
      const res = await api.get<ApiResponse<LedgerHistoryItem[]>>('/transactions/history', { params: { cursor: pageParam } });
      return res.data.data ?? [];
    },
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (lastPage) =>
      lastPage.length >= LEDGER_HISTORY_PAGE_SIZE ? lastPage[lastPage.length - 1]?.historyId : undefined,
  });
}

/** [H11] 삭제 복원. 성공 시 거래·목록·통계·계좌 사용액을 모두 무효화한다. */
export function useRestoreTransaction() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (id: number) => {
      const res = await api.post<ApiResponse<Transaction>>(`/transactions/${id}/restore`);
      if (!res.data.data) throw new Error(res.data.error?.message ?? '복원에 실패했습니다.');
      return res.data.data;
    },
    onSuccess: (tx) => {
      qc.invalidateQueries({ queryKey: ['transactions'] });
      qc.invalidateQueries({ queryKey: ['transaction', tx.id] });
      qc.invalidateQueries({ queryKey: ['transactionHistory', tx.id] });
      qc.invalidateQueries({ queryKey: ['ledgerHistory'] });
      qc.invalidateQueries({ queryKey: ['timeline'] });
      qc.invalidateQueries({ queryKey: ['accountLimits'] });
      qc.invalidateQueries({ queryKey: ['accountSpending'] });
      qc.invalidateQueries({ queryKey: ['dailyExpense'] });
      invalidateCollections(qc);
    },
  });
}
