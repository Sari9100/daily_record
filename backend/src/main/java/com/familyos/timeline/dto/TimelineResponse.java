package com.familyos.timeline.dto;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** 통합 타임라인 응답 — 날짜별 그룹, 각 항목에 type 태그. */
public record TimelineResponse(
        List<TimelineDay> days
) {

    public record TimelineDay(
            LocalDate date,
            List<TimelineItem> items
    ) {
    }

    /**
     * R-a.2(기록 사진을 기록 행에 표시 + 촬영일 표시): 예전 사진을 오늘 기록에 붙여도 홈(이번 달만 조회)에
     * 보이도록, 사진은 PHOTO 행(촬영일 기준, 그대로)뿐 아니라 그 사진이 붙은 DIARY 행(기록 날짜 기준)에도
     * 썸네일로 중복 노출한다(사용자 결정, 중복은 수용).
     *
     * @param time         로컬 "HH:mm" (시각 없는 항목은 null)
     * @param thumbnailUrl PHOTO 의 서명 썸네일 URL (그 외 null)
     * @param takenAt      PHOTO 항목: 촬영 시각(= 매퍼 {@code sort_instant}). 그 외 null
     * @param photoCount   DIARY 항목: 그 기록에 붙은 살아 있는 사진 수(사진이 0장이어도 {@code 0}, null
     *                     아님). 그 외(DIARY 가 아닌 모든 타입) null — "그 타입에는 사진 개념이 없다"는
     *                     뜻으로만 null을 쓴다.
     * @param photos       DIARY 항목: 사진 최대 4장, {@code takenAt} 오름차순(null 은 뒤) · id 오름차순
     *                     타이브레이크로 정렬. 사진이 0장이면 빈 리스트({@code List.of()}) — null 아님.
     *                     그 외 타입은 null.
     */
    public record TimelineItem(
            String type,
            Long id,
            @Nullable String time,
            @Nullable String title,
            @Nullable BigDecimal amount,
            @Nullable String thumbnailUrl,
            @Nullable Instant takenAt,
            @Nullable Integer photoCount,
            @Nullable List<PhotoThumb> photos
    ) {
    }

    /** DIARY 행에 붙는 사진 썸네일. {@code url} 은 기존 PHOTO 행과 같은 서명 썸네일 URL 형식. */
    public record PhotoThumb(
            Long id,
            String url,
            @Nullable Instant takenAt
    ) {
    }
}
