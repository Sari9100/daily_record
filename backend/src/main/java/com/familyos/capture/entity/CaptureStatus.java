package com.familyos.capture.entity;

/**
 * 캡처된 알림의 처리 상태(architecture/53 §1.2). 1단계는 {@link #RECEIVED}/{@link #DUPLICATE}만
 * 실제로 쓴다 — 나머지 값은 2단계 이후(파싱·매칭) 몫이지만 enum은 지금 다 선언해 둔다.
 */
public enum CaptureStatus {
    /** 정상 수신, 아직(또는 1단계라서) 아무 처리도 안 함. */
    RECEIVED,
    /** 같은 기기·앱·내용이 60초 이내에 재수신됨(§1.6). */
    DUPLICATE,
    /** 2단계: 파싱은 됐지만 자동 매칭이 불확실해 사람 확인이 필요함. */
    NEEDS_REVIEW,
    /** 2단계: 거래로 연결하지 않기로 함(광고성 알림 등). */
    IGNORED,
    /** 2단계: 가계부 거래로 등록 완료. */
    PROCESSED,
    /** 2단계: 처리 시도가 실패함. */
    FAILED
}
