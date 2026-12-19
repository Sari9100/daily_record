import type { FamilyRole, MemberColor, Visibility } from './types';

export type ScheduleType = 'EVENT' | 'TODO' | 'REMINDER';
export type SyncStatus = 'SYNCED' | 'PENDING' | 'CONFLICT' | 'DELETED_REMOTE';

export type Schedule = {
  id: number;
  title: string;
  description: string | null;
  location: string | null;
  startedAt: string | null;
  endedAt: string | null;
  startDate: string | null;
  endDate: string | null;
  allDay: boolean;
  visibility: Visibility;
  scheduleType: ScheduleType;
  isDone: boolean;
  recurrenceRule: string | null;
  subjects: number[];
  participants: number[];
  collectionId: number | null;
  syncStatus: SyncStatus | null;
  /** [S8, UX-9] 단건 조회에만 있다(저장 응답은 null/0 — 쓰지 않는다). */
  commentCount?: number | null;
};

/** 일정 생성/수정 요청. 이원화: allDay=true→startDate(필수)/endDate, false→startedAt(필수)/endedAt. */
export type ScheduleCreate = {
  title: string;
  description?: string | null;
  location?: string | null;
  startedAt?: string | null;
  endedAt?: string | null;
  startDate?: string | null;
  endDate?: string | null;
  allDay: boolean;
  visibility: Visibility;
  scheduleType: ScheduleType;
  recurrenceRule?: string | null;
  collectionId?: number | null;
  subjectPersonIds?: number[];
  participantPersonIds?: number[];
};

export type FamilyMember = {
  personId: number;
  name: string;
  role: FamilyRole;
  hasAccount: boolean;
  /** 실제 배정된 구성원 색(S2). 항상 8색 중 하나. */
  color: MemberColor;
  /** [UX-4, W6] 뷰어가 부모이고 이 구성원이 자녀일 때만 그 자녀의 가계부 공개 여부. 그 외 null/undefined. */
  ledgerShared?: boolean | null;
  /** [UX-4, W6] 뷰어가 부모일 때만 그 구성원이 공유받은 alive grant 수. 그 외 null/undefined. */
  sharedAccountCount?: number | null;
};

export const SCHEDULE_TYPE_LABEL: Record<ScheduleType, string> = {
  EVENT: '일정',
  TODO: '할일',
  REMINDER: '리마인더',
};

export const SYNC_STATUS_LABEL: Record<SyncStatus, string> = {
  SYNCED: '구글',
  PENDING: '동기화 대기',
  CONFLICT: '충돌',
  DELETED_REMOTE: '구글삭제',
};
