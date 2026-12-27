package com.familyos.capture.security;

/**
 * 기기 토큰으로 해석된 신원(architecture/53 §1.4). 로그인용 {@code AuthUser}와 분리된 타입이다 —
 * 이 토큰에는 {@code accountId}/{@code role}이 없고, 쓸 수 있는 경로도 {@code /api/v1/ingest/**}뿐이라
 * 섞어 쓰면 다른 보호 경로에 잘못 쓰일 위험이 있다(architecture/23 §3.1 AuthUser와 다른 축).
 */
public record CaptureDeviceIdentity(Long deviceId, Long familyId, Long personId) {
}
