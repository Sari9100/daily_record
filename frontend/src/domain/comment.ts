/** [S8, architecture/39] 코멘트 대상 종류 — 백엔드 `CommentTargetType`과 1:1. */
export type CommentTargetType = 'EVENT' | 'TRANSACTION' | 'SCHEDULE' | 'DIARY';

export type CommentAuthor = { personId: number; name: string };
export type CommentMention = { personId: number; name: string };

export type Comment = {
  id: number;
  author: CommentAuthor;
  body: string;
  mentions: CommentMention[];
  createdAt: string;
  editedAt: string | null;
  /** 본인 코멘트만 true. */
  canEdit: boolean;
  canDelete: boolean;
};

export type CommentCreate = {
  targetType: CommentTargetType;
  targetId: number;
  body: string;
  mentionPersonIds?: number[];
};

export type CommentUpdate = {
  body: string;
  mentionPersonIds?: number[];
};

/** `GET /comments/mentionable` 응답 1건 — 그 대상을 볼 수 있는 사람(본인 제외). */
export type Mentionable = { personId: number; name: string; role: 'PARENT' | 'CHILD' };
