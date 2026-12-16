package com.familyos.comment.access;

/** 코멘트 관련 422 세부 사유(error.details.reason). ledger/access/LedgerRejectReason 과 같은 관례. */
public final class CommentRejectReason {
    public static final String COMMENT_RATE_LIMITED = "COMMENT_RATE_LIMITED";
    public static final String MENTION_NOT_ALLOWED = "MENTION_NOT_ALLOWED";

    private CommentRejectReason() {
    }
}
