package com.familyos.common.error;

import org.jspecify.annotations.Nullable;

/**
 * 도메인 비즈니스 규칙 위반 → 기본 422.
 *
 * <p>예: 거래유형-계좌 규칙 위반, 참조 대상 alive 검증 실패, settlement 규칙 위반 등.
 * 코드를 명시하지 않으면 {@link ErrorCode#BUSINESS_RULE}.
 * {@code reason} 은 클라이언트가 분기할 세부 사유 코드(예: ACCOUNT_NOT_USABLE) — 응답 {@code error.details.reason}.
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;
    private final @Nullable String reason;

    public BusinessException(String message) {
        this(ErrorCode.BUSINESS_RULE, message, null);
    }

    public BusinessException(ErrorCode errorCode, String message) {
        this(errorCode, message, null);
    }

    public BusinessException(ErrorCode errorCode, String message, @Nullable String reason) {
        super(message);
        this.errorCode = errorCode;
        this.reason = reason;
    }

    /** 세부 사유 코드를 가진 422. */
    public static BusinessException withReason(String reason, String message) {
        return new BusinessException(ErrorCode.BUSINESS_RULE, message, reason);
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public @Nullable String getReason() {
        return reason;
    }
}
