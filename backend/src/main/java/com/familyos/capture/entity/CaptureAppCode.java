package com.familyos.capture.entity;

/**
 * 알림을 보낸 앱 화이트리스트(architecture/53 §1.3). 화이트리스트 밖의 값은 거부하지 않고
 * {@link #UNKNOWN}으로 저장하며, 원래 문자열은 {@code app_code_raw}에 그대로 보존한다.
 */
public enum CaptureAppCode {
    KAKAOBANK,
    SHINHANBANK,
    SHINHANCARD,
    HYUNDAICARD,
    UNKNOWN
}
