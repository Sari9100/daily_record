package com.familyos.collection.dto;

import org.jspecify.annotations.Nullable;

/** [UX-D C1] 대표 사진 지정/해제. {@code photoId=null}이면 지정을 해제한다. */
public record CollectionCoverRequest(@Nullable Long photoId) {
}
