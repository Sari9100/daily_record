package com.familyos.capture.dto;

import org.jspecify.annotations.Nullable;

/**
 * 수신 API 응답 — 접수 ID만 반환하고 알림 내용은 되돌리지 않는다(원안 §3.2). 인증번호 알림(§1.3
 * 마지막 항목)처럼 아예 저장하지 않은 경우 {@code id}는 null이다(그래도 202는 응답한다).
 */
public record CaptureIngestAckResponse(@Nullable Long id) {
}
