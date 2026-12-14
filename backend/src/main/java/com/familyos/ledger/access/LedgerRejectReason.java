package com.familyos.ledger.access;

/** 가계부 권한 관련 422 세부 사유(error.details.reason). 문자열은 클라이언트·Hermes 스킬과의 계약. */
public final class LedgerRejectReason {
    public static final String ACCOUNT_NOT_USABLE = "ACCOUNT_NOT_USABLE";
    public static final String ACCOUNT_OWNER_NOT_ALLOWED = "ACCOUNT_OWNER_NOT_ALLOWED";
    public static final String ACCOUNT_OWNER_IMMUTABLE = "ACCOUNT_OWNER_IMMUTABLE";
    public static final String VISIBILITY_NOT_ALLOWED = "VISIBILITY_NOT_ALLOWED";
    public static final String GRANT_OWNER_NOT_PARENT = "GRANT_OWNER_NOT_PARENT";
    public static final String GRANT_INVALID_TARGET = "GRANT_INVALID_TARGET";
    /** [S6 H4] 계좌 소유자가 유형·계좌·공개 범위·공유 설정·대상 인물을 바꾸려 함. */
    public static final String OWNER_EDIT_RESTRICTED = "OWNER_EDIT_RESTRICTED";
    /** [S6 H11] 삭제 후 30일이 지나 복원할 수 없음. */
    public static final String RESTORE_EXPIRED = "RESTORE_EXPIRED";
    /** [S6 H11] 복원하려는 거래가 참조하는 계좌·카테고리·대상·이벤트 중 하나가 삭제됨. */
    public static final String RESTORE_REFERENCE_GONE = "RESTORE_REFERENCE_GONE";

    private LedgerRejectReason() {
    }
}
