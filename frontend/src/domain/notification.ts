/** S5(architecture/35 N2) 4종 + S6(architecture/36 H16) 2종. docs/05-api-spec.md 참고. */
export type NotificationType =
  | 'SHARED_ACCOUNT_SPEND'
  | 'LIMIT_NEAR'
  | 'LIMIT_EXCEEDED'
  | 'GRANT_CHANGED'
  | 'TX_EDITED_BY_OWNER'
  | 'TX_DELETED_BY_OWNER';

/**
 * [N12, UX-7 U3] GET /notifications 응답 1건. createdAt 은 서버의 visible_after(실제 보이기 시작한
 * 시각). actorPersonId·actorName·detail은 이 3필드를 추가하기 전에 만들어진 알림은 전부 null(기존 행은
 * 아바타 없이 문장만 그린다, U6).
 */
export type AppNotification = {
  id: number;
  type: NotificationType;
  message: string;
  transactionId: number | null;
  accountId: number | null;
  createdAt: string;
  read: boolean;
  actorPersonId: number | null;
  actorName: string | null;
  detail: string | null;
};
