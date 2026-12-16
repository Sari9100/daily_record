package com.familyos.comment.dto;

/** GET /api/v1/comments/mentionable — 그 대상을 볼 수 있는 같은 가족 구성원(본인 제외, K7). */
public record MentionableMemberResponse(Long personId, String name, String role) {
}
