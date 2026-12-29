package com.familyos.photo.dto;

import jakarta.validation.constraints.NotNull;

/** POST /photos/{id}/attach-to-diary — 다른 곳(예: 같은 이벤트)의 기존 사진을 이 일기에도 첨부(architecture/60 P2). */
public record AttachToDiaryRequest(@NotNull Long diaryId) {
}
