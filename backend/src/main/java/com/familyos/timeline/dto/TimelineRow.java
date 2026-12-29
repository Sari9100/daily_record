package com.familyos.timeline.dto;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 타임라인 평면 행(매퍼 결과). 4개 도메인을 UNION 으로 정규화.
 *
 * @param type         SCHEDULE / DIARY / TRANSACTION / PHOTO
 * @param groupDate    날짜축 그룹 키(로컬 날짜). [HF-3 P1, architecture/50] 사진은
 *                     {@code coalesce(taken_at, created_at)} 기준 — 촬영 시각이 없으면 올린 시각으로 배치
 * @param sortInstant  정렬·표시 시각(UTC). 종일 일정은 null → 그룹 맨 위. 사진은 groupDate 와 같은
 *                     coalesce 값이라 항상 채워진다(올린 시각 기준이어도 맨 위로 가지 않는다)
 * @param title        일정/일상기록 제목(거래·사진은 null)
 * @param amount       거래 금액(그 외 null)
 * @param createdBy    [R-b V9] 작성자 Person.id. E2 항목 옆 아바타에 쓴다.
 * @param photoTakenAt [HF-3 P2] 사진의 **실제 촬영 시각만**(모르면 null) — 나머지 3종은 항상 null.
 *                     {@code sortInstant}(표시·정렬용, coalesce 결과)와 구분해서 응답 {@code takenAt}에
 *                     그대로 쓴다(촬영 시각을 거짓으로 채우지 않기 위해).
 * @param photoDiaryId [architecture/61 P1] 사진이 연결된 일기 id(없으면 standalone, null) — 나머지
 *                     3종은 항상 null. "기록 없음" 묶음 판정에 쓴다.
 */
public record TimelineRow(
        String type,
        Long id,
        LocalDate groupDate,
        @Nullable Instant sortInstant,
        @Nullable String title,
        @Nullable BigDecimal amount,
        @Nullable Long createdBy,
        @Nullable Instant photoTakenAt,
        @Nullable Long photoDiaryId
) {
}
