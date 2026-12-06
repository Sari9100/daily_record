import type { Visibility } from '@/domain/types';

/** 사용자 노출 용어 사전(13번 §3). 시스템 용어(코드 식별자·API 경로)는 바꾸지 않는다. */
export const TERM = {
  event: '이벤트',
  shareLedgerWithParents: '부모님께 내 가계부 공개',
  sharedAccount: '공유받은 계좌',
} as const;

/** 공개 범위 화면 표기(13번 §3). PRIVATE/PARENTS/FAMILY/SHARED_PERSONAL. */
export const VISIBILITY_LABEL: Record<Visibility, string> = {
  PRIVATE: '나만 보기',
  SHARED_PERSONAL: '지정한 사람',
  PARENTS: '부모님만',
  FAMILY: '가족 모두',
};
