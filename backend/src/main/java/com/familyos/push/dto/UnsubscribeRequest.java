package com.familyos.push.dto;

import jakarta.validation.constraints.NotBlank;

/** [P15] DELETE /api/v1/me/push-subscriptions. 본인 것이면 삭제, 없거나 본인 것이 아니면 그대로 200(멱등). */
public record UnsubscribeRequest(@NotBlank String endpoint) {
}
