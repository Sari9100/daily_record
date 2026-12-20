package com.familyos.collection.dto;

/** [UX-D C4] 이벤트별 커버 후보 사진(매퍼 ROW_NUMBER 결과, 이벤트당 1건). */
public record CollectionCoverRow(
        Long collectionId,
        Long photoId
) {
}
