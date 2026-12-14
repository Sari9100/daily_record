import { format, isToday, isYesterday, parseISO } from 'date-fns';

import { subjectJosa } from '@/lib/josa';
import { VISIBILITY_LABEL } from '@/constants/terms';
import type { HistoryAction } from '@/domain/ledger';
import type { Visibility } from '@/domain/types';

/** [UX-7 U12·U13] "내가" 또는 "{이름}가/이" — D2 변경 내역 카드·F3 변경 내역 화면이 함께 쓰는 규칙. */
export function actorPrefix(name: string, isMe: boolean): string {
  return isMe ? '내가' : `${name}${subjectJosa(name)}`;
}

/** [S6 H12·H14, UX-7 U8] 거래 변경 이력(D2 카드·F3 화면)이 함께 쓰는 표시 헬퍼. */

/** [UX-7 U6] 오늘이면 HH:mm, 어제면 "어제 HH:mm", 그 전이면 "M월 d일" — D2·F3가 U6과 같은 규칙을 쓴다. */
export function timeText(iso: string): string {
  const d = parseISO(iso);
  if (isToday(d)) return format(d, 'HH:mm');
  if (isYesterday(d)) return `어제 ${format(d, 'HH:mm')}`;
  return format(d, 'M월 d일');
}

export function actionLabel(action: HistoryAction): string {
  switch (action) {
    case 'CREATE':
      return '생성';
    case 'UPDATE':
      return '수정';
    case 'DELETE':
      return '삭제';
    case 'RESTORE':
      return '복원';
  }
}

/** [problems/32 B1] 계좌 id는 있는데 이름이 없으면(서버가 열람 권한으로 가림) "볼 수 없는 계좌". */
export function accountNameOrMasked(id: unknown, name: unknown): string {
  if (typeof name === 'string') return name;
  return id != null ? '볼 수 없는 계좌' : '-';
}

/** 최소 구성원 모양 — `subjectPersonId`가 바뀐 줄의 이름 표시용. */
export type HistoryMember = { personId: number; name: string };

/**
 * 스냅샷(before/after)에서 필드 하나의 표시용 값을 뽑는다 — 계좌·카테고리는 이름 스냅샷, 공개 범위는
 * 한글, 대상 인물은 구성원 이름, 이벤트는 스냅샷에 이름이 없어 "연결"/"없음"만, 금액은 원 없이(목업).
 */
export function formatFieldValue(
  field: string,
  snapshot: Record<string, unknown> | null,
  members: HistoryMember[] = [],
): string {
  if (!snapshot) return '-';
  switch (field) {
    case 'type': {
      const v = snapshot.type;
      return v === 'EXPENSE' ? '지출' : v === 'INCOME' ? '수입' : v === 'TRANSFER' ? '이체' : '-';
    }
    case 'subjectPersonId': {
      const id = snapshot.subjectPersonId;
      if (id == null) return '없음';
      return members.find((m) => m.personId === id)?.name ?? String(id);
    }
    case 'amount': {
      const v = snapshot.amount;
      return typeof v === 'number' ? Math.round(v).toLocaleString('ko-KR') : '-';
    }
    case 'categoryId':
      return typeof snapshot.categoryName === 'string' ? snapshot.categoryName : '(미분류)';
    case 'sourceAccountId':
      return accountNameOrMasked(snapshot.sourceAccountId, snapshot.sourceAccountName);
    case 'targetAccountId':
      return accountNameOrMasked(snapshot.targetAccountId, snapshot.targetAccountName);
    case 'tagIds': {
      const v = snapshot.tagNames;
      return Array.isArray(v) && v.length > 0 ? v.join(', ') : '없음';
    }
    case 'occurredAt': {
      const v = snapshot.occurredAt;
      return typeof v === 'string' ? format(parseISO(v), 'M월 d일 HH:mm') : '-';
    }
    case 'memo':
      return typeof snapshot.memo === 'string' && snapshot.memo ? snapshot.memo : '(없음)';
    case 'visibility': {
      const v = snapshot.visibility;
      return typeof v === 'string' && v in VISIBILITY_LABEL ? VISIBILITY_LABEL[v as Visibility] : '-';
    }
    case 'visibleToGrantees':
      return snapshot.visibleToGrantees ? '켬' : '끔';
    case 'collectionId':
      return snapshot.collectionId != null ? '연결' : '없음';
    default:
      return '-';
  }
}
