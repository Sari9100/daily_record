package com.familyos.push;

import com.familyos.notification.entity.NotificationType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** architecture/45 P7 — 프론트 NotificationList.go()와 같은 이동 규칙을 단언한다. */
class PushLinksTest {

    @Test
    void 거래_소유자_수정_삭제는_변경_내역으로() {
        assertThat(PushLinks.urlFor(NotificationType.TX_EDITED_BY_OWNER, 1L, null, null)).isEqualTo("/ledger-history");
        assertThat(PushLinks.urlFor(NotificationType.TX_DELETED_BY_OWNER, 1L, null, null)).isEqualTo("/ledger-history");
    }

    @Test
    void 한도_경고와_공유변경은_계좌_세그먼트로() {
        assertThat(PushLinks.urlFor(NotificationType.LIMIT_NEAR, 1L, null, null)).isEqualTo("/ledger?seg=accounts");
        assertThat(PushLinks.urlFor(NotificationType.LIMIT_EXCEEDED, 1L, null, null)).isEqualTo("/ledger?seg=accounts");
        assertThat(PushLinks.urlFor(NotificationType.GRANT_CHANGED, null, null, null)).isEqualTo("/ledger?seg=accounts");
    }

    @Test
    void 공유계좌_사용_알림은_거래_상세로() {
        assertThat(PushLinks.urlFor(NotificationType.SHARED_ACCOUNT_SPEND, 42L, null, null)).isEqualTo("/transaction/42");
    }

    @Test
    void 코멘트_알림은_대상별_상세_코멘트탭으로() {
        assertThat(PushLinks.urlFor(NotificationType.COMMENT_ADDED, 7L, "TRANSACTION", 7L))
                .isEqualTo("/transaction/7?tab=comments");
        assertThat(PushLinks.urlFor(NotificationType.COMMENT_ADDED, null, "SCHEDULE", 8L))
                .isEqualTo("/schedule/8?tab=comments");
        assertThat(PushLinks.urlFor(NotificationType.COMMENT_MENTION, null, "DIARY", 9L))
                .isEqualTo("/diary/9?tab=comments");
        assertThat(PushLinks.urlFor(NotificationType.COMMENT_MENTION, null, "EVENT", 10L))
                .isEqualTo("/collection/10?tab=comments");
    }

    @Test
    void 코멘트_알림인데_대상정보가_없으면_알림목록으로() {
        assertThat(PushLinks.urlFor(NotificationType.COMMENT_ADDED, null, null, null)).isEqualTo("/notifications");
    }

    @Test
    void 그_밖에_transactionId가_없으면_계좌_세그먼트_폴백() {
        // 지금 8종 알림 중 이 분기에 실제로 떨어지는 경우는 없다(방어적 폴백) — 프론트 NotificationList.go()의
        // 실제 마지막 else와 같다(스펙 P7 표의 "/notifications"가 아니라 "/ledger?seg=accounts", §32-2).
        assertThat(PushLinks.urlFor(NotificationType.SHARED_ACCOUNT_SPEND, null, null, null))
                .isEqualTo("/ledger?seg=accounts");
    }
}
