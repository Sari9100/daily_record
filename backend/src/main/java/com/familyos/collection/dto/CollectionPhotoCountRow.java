package com.familyos.collection.dto;

/** [R-b V5] 이벤트별 열람 가능 사진 수(매퍼 GROUP BY 결과). */
public record CollectionPhotoCountRow(
        Long collectionId,
        int photoCount
) {
}
