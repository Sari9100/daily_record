export type CollectionStatus = 'ONGOING' | 'UPCOMING' | 'PAST' | 'UNDATED';

export type Collection = {
  id: number;
  name: string;
  description: string | null;
  coverPhotoId: number | null;
  startedAt: string | null;
  endedAt: string | null;
  tags: string[];
  /** [R-b V4] 뷰어 timezone 기준 서버 계산. */
  status: CollectionStatus;
  /** [R-b V2] 참여자(가족 구성원) personId 목록. */
  memberIds: number[];
  /** [R-b V3] 게스트 이름 목록. */
  guestNames: string[];
  /** [R-b V5] 내가 볼 수 있는 지출 합계. */
  visibleExpense: number;
  /** [R-b V5] 단건/목록 집계 사진 수(카드·숫자카드와 같은 출처). */
  photoCount: number;
  /** [S8, UX-9] 이 이벤트 자체에 달린 코멘트 수. */
  commentCount: number;
  /**
   * [UX-D C3] 보는 사람 기준 커버 서명 URL. 지정 사진(coverPhotoId)을 이 사람이 볼 수 있으면 그것,
   * 아니면 볼 수 있는 가장 이른 사진, 없으면 null(그라데이션으로 표시).
   */
  coverUrl: string | null;
};

export type CollectionCreate = {
  name: string;
  description?: string | null;
  startedAt?: string | null;
  endedAt?: string | null;
  tagIds?: number[];
  /** null이면 유지, []이면 비움(서버 R-b V2) — 명시적으로 보낼 때만 포함. */
  memberIds?: number[];
  /** null이면 유지, []이면 비움(서버 R-b V3) — 명시적으로 보낼 때만 포함. */
  guestNames?: string[];
};

export type CollectionSummary = {
  totalIncome: number;
  totalExpense: number;
  transactionCount: number;
  scheduleCount: number;
  diaryCount: number;
  photoCount: number;
};

// ---- [R-b §2.4] 가져오기 후보 ----

export type CandidateTransaction = {
  id: number;
  occurredAt: string;
  type: 'EXPENSE' | 'INCOME' | 'TRANSFER';
  amount: number;
  title: string | null;
};

export type CandidateDiary = {
  id: number;
  recordedOn: string;
  title: string | null;
};

export type CandidatePhoto = {
  id: number;
  takenAt: string | null;
  thumbnailUrl: string;
};

export type CollectionCandidates = {
  transactions: CandidateTransaction[];
  diaries: CandidateDiary[];
  photos: CandidatePhoto[];
  totals: {
    transactionCount: number;
    transactionExpense: number;
    diaryCount: number;
    photoCount: number;
  };
};

// ---- [R-b §2.5] 일괄 연결 ----

export type CollectionItemsBody = {
  transactionIds?: number[];
  diaryIds?: number[];
  photoIds?: number[];
};

export type CollectionItemsResult = {
  transactions: number;
  diaries: number;
  photos: number;
};
