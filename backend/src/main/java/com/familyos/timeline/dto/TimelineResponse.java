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
     * @param createdBy    [R-b V9] 작성자 Person.id. E2 항목 옆 아바타에 쓴다.
     * @param commentCount [S8, architecture/39 K13·K14] TRANSACTION·SCHEDULE·DIARY 항목의 보는 사람
     *                     기준 코멘트 수. PHOTO 는 코멘트 대상이 아니라 항상 {@code null}.
     * @param diaryId      [architecture/61 P1~P2] PHOTO 항목 전용 — 그 사진이 연결된 일기 id(없으면
     *                     {@code null}, "기록 없음" 묶음 판정에 쓴다). DIARY 타입 항목 "자신의" id({@code id}
     *                     필드)와는 다른 필드이니 혼동 주의. PHOTO 가 아닌 타입은 항상 {@code null}.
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
            @Nullable List<PhotoThumb> photos,
            @Nullable Long createdBy,
            @Nullable Integer commentCount,
            @Nullable Long diaryId
    ) {
        /** [architecture/61] 11인자 — diaryId=null 위임(이 자리가 기존 "canonical"이었다, 호환용). */
        public TimelineItem(String type, Long id, @Nullable String time, @Nullable String title,
                            @Nullable BigDecimal amount, @Nullable String thumbnailUrl, @Nullable Instant takenAt,
                            @Nullable Integer photoCount, @Nullable List<PhotoThumb> photos,
                            @Nullable Long createdBy, @Nullable Integer commentCount) {
            this(type, id, time, title, amount, thumbnailUrl, takenAt, photoCount, photos, createdBy, commentCount, null);
        }

        /** [K14] 10인자 — commentCount=null 위임. 기존 10인자 호출부 호환용. */
        public TimelineItem(String type, Long id, @Nullable String time, @Nullable String title,
                            @Nullable BigDecimal amount, @Nullable String thumbnailUrl, @Nullable Instant takenAt,
                            @Nullable Integer photoCount, @Nullable List<PhotoThumb> photos, @Nullable Long createdBy) {
            this(type, id, time, title, amount, thumbnailUrl, takenAt, photoCount, photos, createdBy, null);
        }

        /**
         * [R-b §3.3, C-4 경계, K14] {@code AgentApiService.stripPhotos}가 9인자로 호출하고 있다
         * (integration/** 무수정) — createdBy=null, commentCount=null 로 위임하는 보조 생성자를 남긴다.
         */
        public TimelineItem(String type, Long id, @Nullable String time, @Nullable String title,
                            @Nullable BigDecimal amount, @Nullable String thumbnailUrl, @Nullable Instant takenAt,
                            @Nullable Integer photoCount, @Nullable List<PhotoThumb> photos) {
            this(type, id, time, title, amount, thumbnailUrl, takenAt, photoCount, photos, null);
        }
    }

    /** DIARY 행에 붙는 사진 썸네일. {@code url} 은 기존 PHOTO 행과 같은 서명 썸네일 URL 형식. */
    public record PhotoThumb(
            Long id,
            String url,
            @Nullable Instant takenAt
    ) {
    }
}
