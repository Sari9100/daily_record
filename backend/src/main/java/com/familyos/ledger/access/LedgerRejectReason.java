package com.familyos.ledger.access;

/** 가계부 권한 관련 422 세부 사유(error.details.reason). 문자열은 클라이언트·Hermes 스킬과의 계약. */
public final class LedgerRejectReason {
    public static final String ACCOUNT_NOT_USABLE = "ACCOUNT_NOT_USABLE";
    public static final String ACCOUNT_OWNER_NOT_ALLOWED = "ACCOUNT_OWNER_NOT_ALLOWED";
    public static final String ACCOUNT_OWNER_IMMUTABLE = "ACCOUNT_OWNER_IMMUTABLE";
    public static final String VISIBILITY_NOT_ALLOWED = "VISIBILITY_NOT_ALLOWED";
    public static final String GRANT_OWNER_NOT_PARENT = "GRANT_OWNER_NOT_PARENT";
    public static final String GRANT_INVALID_TARGET = "GRANT_INVALID_TARGET";

    private LedgerRejectReason() {
    }
}
