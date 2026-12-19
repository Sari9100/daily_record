import type { Visibility } from './types';

export type TransactionType = 'INCOME' | 'EXPENSE' | 'TRANSFER';
export type SettlementStatus = 'NONE' | 'PENDING' | 'SETTLED';
export type CategoryType = 'INCOME' | 'EXPENSE';

export type AccountRef = { id: number; name: string };
export type CategoryRef = { id: number; name: string; icon: string | null };

export type Transaction = {
  id: number;
  /** 마스킹 행(S3, architecture/25)이면 날짜(occurredAt) 외 모든 필드가 null — masked 분기를 먼저 처리할 것. */
  transactionType: TransactionType | null;
  amount: number | null;
  currency: string | null;
  category: CategoryRef | null;
  /** 그 계좌를 볼 수 없는 사람에게는 null — UI 에서 "비공개" 칩. 마스킹 행도 null. */
  sourceAccount: AccountRef | null;
  targetAccount: AccountRef | null;
  subjectPersonId: number | null;
  visibility: Visibility | null;
  settlementStatus: SettlementStatus | null;
  occurredAt: string;
  memo: string | null;
  collectionId: number | null;
  tags: string[] | null;
  createdBy: number | null;
  canEdit: boolean;
  /** true면 날짜만 보이는 비공개 거래(S3 공유 계좌 R4) — 다른 필드는 전부 null. */
  masked: boolean;
  /** 작성자(부모)가 PRIVATE 거래를 can_view_all 공유받은 사람에게도 전체 공개했는지. */
  visibleToGrantees: boolean;
  /** [S7] create/update 응답에만 있다(목록·단건 조회는 []). architecture/28 §1.2. */
  warnings?: LimitWarning[];
  /** [S6] "AUTHOR"/"OWNER"/null. canEdit = editRole != null(의미 확장, 필드는 유지). */
  editRole: 'AUTHOR' | 'OWNER' | null;
  /** [S6] updated_by가 있고 created_by와 다르면 그 값(작성자가 아닌 사람이 마지막으로 고침), 아니면 null. */
  modifiedBy: number | null;
  /** [S8, UX-9] 코멘트 수. 마스킹 행은 null. */
  commentCount: number | null;
};

// ---- [S6, architecture/36] 변경 이력·복원 ----

export type HistoryAction = 'CREATE' | 'UPDATE' | 'DELETE' | 'RESTORE';

/** [S6 H14] `GET /transactions/{id}/history` 항목. */
export type TransactionHistoryItem = {
  action: HistoryAction;
  changedBy: { personId: number; name: string } | null;
  changedVia: 'APP' | 'HERMES';
  changedAt: string;
  changedFields: string[];
  before: Record<string, unknown> | null;
  after: Record<string, unknown> | null;
};

/** [S6 H15, UX-7 U7] `GET /transactions/history` 목록 행. before/after는 UPDATE 행에서만 둘 다 있다. */
export type LedgerHistoryItem = {
  historyId: number;
  transactionId: number;
  action: HistoryAction;
  changedBy: { personId: number; name: string } | null;
  changedAt: string;
  changedFields: string[];
  summary: { memo: string | null; categoryName: string | null; amount: number; occurredAt: string };
  canRestore: boolean;
  before: Record<string, unknown> | null;
  after: Record<string, unknown> | null;
};

/** [S6 H16] changed_fields 키 → 한국어(소유자 수정에서만 나오는 값만). */
export const CHANGED_FIELD_LABEL: Record<string, string> = {
  amount: '금액',
  categoryId: '카테고리',
  memo: '메모',
  occurredAt: '날짜',
  tagIds: '태그',
  collectionId: '이벤트',
  type: '유형',
  sourceAccountId: '출금 계좌',
  targetAccountId: '입금 계좌',
  visibility: '공개 범위',
  visibleToGrantees: '공유받은 사람에게 보이기',
  subjectPersonId: '대상 인물',
};

/** [S7] 공유 계좌 월 한도 경고(architecture/28 Z5) — 저장은 막지 않는다. */
export type LimitWarning = {
  code: 'LIMIT_EXCEEDED' | 'LIMIT_NEAR';
  limit: number;
  used: number;
  remaining: number;
  /** "YYYY-MM"(계좌 소유자 timezone 기준). */
  month: string;
  accountId: number;
};

/** [S7] `GET /accounts/{id}/limits` 응답 1줄. */
export type GrantUsage = {
  personId: number;
  name: string | null;
  limit: number | null;
  used: number;
  remaining: number | null;
  month: string;
};

/** [UX-4] `GET /accounts/spending` 응답 1줄(W2) — 거래가 있는 계좌만 내려온다. */
export type AccountSpending = {
  accountId: number;
  expense: number;
};

export type AccountUsable = { ok: boolean; reason: string | null };

/** 소유자에게만 채워진다 — 이 계좌를 공유받은 사람 목록(architecture/25 §3.3 G5). */
export type AccountGrant = {
  personId: number;
  canSpend: boolean;
  canViewAll: boolean;
  monthlyLimit: number | null;
};

/** grantee에게만 채워진다 — 내가 받은 공유 내용. */
export type MyGrant = { canSpend: boolean; canViewAll: boolean; monthlyLimit: number | null };

export type Account = {
  id: number;
  name: string;
  assetType: string;
  ownerType: string;
  ownerPersonId: number | null;
  /** S3 이관 후 표시용 메타데이터(architecture/25 G7) — 화면 입력에서는 뺀다. */
  visibility: Visibility;
  /** 뷰어 기준 관계 (backend LedgerAccessPolicy) */
  relation: 'OWNER' | 'FAMILY' | 'CREATOR' | 'CHILD_VIEW' | 'GRANTEE';
  canManage: boolean;
  usable: {
    expense: AccountUsable;
    income: AccountUsable;
    transferSource: AccountUsable;
    transferTarget: AccountUsable;
  };
  grants?: AccountGrant[] | null;
  myGrant?: MyGrant | null;
};

export type Category = {
  id: number;
  name: string;
  type: CategoryType;
  parentId: number | null;
  isSystem: boolean;
  icon: string | null;
};

/** 거래 생성 요청 (서버 결정값 family_id/settlement_status 제외). */
export type TransactionCreate = {
  transactionType: TransactionType;
  amount: number;
  currency?: string;
  sourceAccountId?: number | null;
  targetAccountId?: number | null;
  categoryId?: number | null;
  subjectPersonId?: number | null;
  visibility: Visibility;
  occurredAt: string;
  memo?: string | null;
  collectionId?: number | null;
  tagIds?: number[];
  /** 기본 false(architecture/25 §3.5) — 부모가 본인 소유 계좌에서 쓴 EXPENSE/TRANSFER에만 허용. */
  visibleToGrantees?: boolean;
};

export const TRANSACTION_TYPE_LABEL: Record<TransactionType, string> = {
  EXPENSE: '지출',
  INCOME: '수입',
  TRANSFER: '이체',
};

export type AssetType = 'BANK' | 'SECURITIES' | 'CASH';
export type AccountOwnerType = 'PERSON' | 'FAMILY';

export type AccountCreate = {
  name: string;
  assetType: AssetType;
  ownerType: AccountOwnerType;
  ownerPersonId?: number | null;
  visibility: Visibility;
};

export type CategoryCreate = {
  name: string;
  type: CategoryType;
  parentId?: number | null;
  icon?: string | null;
};

export const ASSET_TYPE_LABEL: Record<AssetType, string> = {
  BANK: '은행',
  SECURITIES: '증권',
  CASH: '현금',
};

export const CATEGORY_TYPE_LABEL: Record<CategoryType, string> = {
  EXPENSE: '지출',
  INCOME: '수입',
};

// ---- 통계 ----

export type StatScope = 'ALL' | 'PRIVATE' | 'PARENTS';

export type CategoryStat = {
  categoryId: number;
  name: string | null;
  type: CategoryType | null;
  amount: number;
};

export type MonthStat = {
  /** "YYYY-MM" (뷰어 timezone 기준) */
  month: string;
  income: number;
  expense: number;
};

/** 통계 집계 기준(S4) — 계좌 소유자 기준 / 작성자 기준. */
export type StatsBasis = 'ACCOUNT_OWNER' | 'ACTOR';

/** "누가 썼나"(S4) — basis 집합의 EXPENSE 를 작성자로 묶은 금액. */
export type ActorStat = {
  personId: number;
  name: string | null;
  amount: number;
};

export type Statistics = {
  totalIncome: number;
  totalExpense: number;
  byCategory: CategoryStat[];
  byMonth: MonthStat[];
  /** basis 없이 조회하면(레거시) null. */
  basis: StatsBasis | null;
  ownSpending: number | null;
  spentByOthers: number | null;
  familyAccountSpending: number;
  byActor: ActorStat[];
};
