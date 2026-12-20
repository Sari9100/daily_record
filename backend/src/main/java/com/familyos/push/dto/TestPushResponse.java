package com.familyos.push.dto;

/** [P16] POST /api/v1/me/push-subscriptions/test 응답. */
public record TestPushResponse(int sent, int failed) {
}
