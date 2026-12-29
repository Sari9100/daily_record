package com.familyos.photo.dto;

import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/** PATCH /photos/{id} — 촬영일 수동 수정(업로드 후, architecture/55 P4). */
public record UpdateTakenAtRequest(@NotNull Instant takenAt) {
}
