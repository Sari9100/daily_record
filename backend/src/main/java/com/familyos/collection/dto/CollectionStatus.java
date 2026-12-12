package com.familyos.collection.dto;

/**
 * 이벤트 상태(R-b V4) — 서버가 뷰어 timezone 기준으로 계산한다.
 * ONGOING(시작 ≤ 지금 ≤ 끝, 끝이 없으면 시작한 날 하루) / UPCOMING(시작 &gt; 지금) / PAST / UNDATED(시작 없음).
 */
public enum CollectionStatus {
    ONGOING,
    UPCOMING,
    PAST,
    UNDATED
}
