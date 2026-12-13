/** S5(architecture/35 N2) — 알림 4종. docs/05-api-spec.md 참고. */
export type NotificationType = 'SHARED_ACCOUNT_SPEND' | 'LIMIT_NEAR' | 'LIMIT_EXCEEDED' | 'GRANT_CHANGED';

/** [N12] GET /notifications 응답 1건. createdAt 은 서버의 visible_after(실제 보이기 시작한 시각). */
export type AppNotification = {
  id: number;
  type: NotificationType;
  message: string;
  transactionId: number | null;
  accountId: number | null;
  createdAt: string;
  read: boolean;
};
