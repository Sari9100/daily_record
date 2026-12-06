import type { CategoryType, Transaction } from '@/domain/ledger';

/** 이번 거래에서 계좌가 맡는 역할(지출=출금/수입=입금/이체 출금·입금 각각). */
export type AccountRole = 'expense-source' | 'income-target' | 'transfer-source' | 'transfer-target';

/**
 * 최근 거래 목록(최신순으로 가정 — `GET /transactions`의 기본 정렬)에서, 역할에 맞는 계좌 id를
 * 처음 등장한 순서(=가장 최근 사용 순)로 중복 없이 뽑는다.
 */
export function recentAccountIds(transactions: Transaction[], role: AccountRole): number[] {
  const ids: number[] = [];
  for (const t of transactions) {
    let id: number | null = null;
    if (role === 'expense-source' && t.transactionType === 'EXPENSE') id = t.sourceAccount?.id ?? null;
    else if (role === 'income-target' && t.transactionType === 'INCOME') id = t.targetAccount?.id ?? null;
    else if (role === 'transfer-source' && t.transactionType === 'TRANSFER') id = t.sourceAccount?.id ?? null;
    else if (role === 'transfer-target' && t.transactionType === 'TRANSFER') id = t.targetAccount?.id ?? null;
    if (id != null && !ids.includes(id)) ids.push(id);
  }
  return ids;
}

/** 같은 방식으로 카테고리 최근 사용 순서(해당 유형만)를 뽑는다. */
export function recentCategoryIds(transactions: Transaction[], type: CategoryType): number[] {
  const ids: number[] = [];
  for (const t of transactions) {
    if (t.transactionType !== type) continue;
    const id = t.category?.id;
    if (id != null && !ids.includes(id)) ids.push(id);
  }
  return ids;
}

/**
 * `items`를 `recentIds`(최근 사용 순, 앞쪽일수록 최근)에 따라 재배열한다.
 * 이력이 없는 항목은 뒤로 밀리며, 그 안에서는 이름순(ko)으로 정렬한다.
 */
export function recentOrder<T extends { id: number; name: string }>(items: T[], recentIds: number[]): T[] {
  const rank = new Map<number, number>();
  recentIds.forEach((id, i) => {
    if (!rank.has(id)) rank.set(id, i);
  });
  return [...items].sort((a, b) => {
    const ra = rank.has(a.id) ? rank.get(a.id)! : Number.POSITIVE_INFINITY;
    const rb = rank.has(b.id) ? rank.get(b.id)! : Number.POSITIVE_INFINITY;
    if (ra !== rb) return ra - rb;
    return a.name.localeCompare(b.name, 'ko');
  });
}
