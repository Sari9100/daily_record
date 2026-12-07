package com.familyos.photo.meta;

import org.jspecify.annotations.Nullable;

import java.time.Instant;

/**
 * 사진에서 서버가 추출한 메타(촬영 시각 + 픽셀 크기). 세 필드 모두 추출 실패 시 null 일 수 있다.
 *
 * <p>클라이언트가 보낸 값을 덮어쓰지 않는다 — {@code Photo.fillMissingMeta} 가 빈 필드만 채운다(1.1).
 */
public record PhotoMeta(@Nullable Instant takenAt, @Nullable Integer width, @Nullable Integer height) {

    /** 추출 실패/정보 없음 — 모든 필드 null. */
    public static final PhotoMeta EMPTY = new PhotoMeta(null, null, null);
}
