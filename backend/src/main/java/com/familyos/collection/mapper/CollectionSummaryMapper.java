package com.familyos.collection.mapper;

import com.familyos.collection.dto.CollectionCoverRow;
import com.familyos.collection.dto.CollectionExpenseRow;
import com.familyos.collection.dto.CollectionPhotoCountRow;
import com.familyos.collection.dto.CollectionSummaryResponse;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

/**
 * 묶음 요약 집계 — MyBatis (집계는 JPA 금지 영역).
 *
 * <p><b>★ 멀티테넌트/soft-delete</b>: Hibernate 필터 미적용 → 모든 WHERE 에
 * {@code family_id = #{familyId}} 와 {@code deleted_at IS NULL} 직접 명시.
 * 거래 열람 조건은 {@code LedgerAccessFragments.txVisible} 한 곳(S2, architecture/17)을 따른다.
 * {@code viewAllAccountIds}([S3] R4 공유 계좌, architecture/25)도 txVisible 이 참조하므로 넘겨야
 * 한다 — 묶음 요약은 마스킹 행을 포함하지 않는다(txVisible 만 쓰므로 자동으로 제외됨).
 */
@Mapper
public interface CollectionSummaryMapper {

    CollectionSummaryResponse selectSummary(@Param("familyId") Long familyId,
                                            @Param("collectionId") Long collectionId,
                                            @Param("personId") Long personId,
                                            @Param("isParent") boolean isParent,
                                            @Param("parentIds") Collection<Long> parentIds,
                                            @Param("openChildIds") Collection<Long> openChildIds,
                                            @Param("viewAllAccountIds") Collection<Long> viewAllAccountIds);

    /** [R-b V5] 이벤트 목록 카드의 "이번 달 사용"과 같은 성격 — 열람 가능 지출 합계, 이벤트 id 목록 일괄. */
    List<CollectionExpenseRow> selectVisibleExpenseByCollection(@Param("familyId") Long familyId,
                                                                @Param("personId") Long personId,
                                                                @Param("isParent") boolean isParent,
                                                                @Param("parentIds") Collection<Long> parentIds,
                                                                @Param("openChildIds") Collection<Long> openChildIds,
                                                                @Param("viewAllAccountIds") Collection<Long> viewAllAccountIds,
                                                                @Param("collectionIds") Collection<Long> collectionIds);

    /** [R-b V5] 이벤트별 열람 가능 사진 수, 이벤트 id 목록 일괄. */
    List<CollectionPhotoCountRow> selectPhotoCountByCollection(@Param("familyId") Long familyId,
                                                               @Param("personId") Long personId,
                                                               @Param("isParent") boolean isParent,
                                                               @Param("collectionIds") Collection<Long> collectionIds);

    /**
     * [UX-D C4, architecture/51] 이벤트별 커버 후보 사진 1건(ROW_NUMBER, N+1 금지). 지정된 대표 사진을
     * 이 사람이 볼 수 있으면 그것, 아니면 볼 수 있는 가장 이른 사진. 사진이 하나도 없으면 그 이벤트
     * id는 결과에 아예 나오지 않는다(호출부가 coverUrl=null로 처리).
     */
    List<CollectionCoverRow> selectCoverPhotoByCollection(@Param("familyId") Long familyId,
                                                          @Param("personId") Long personId,
                                                          @Param("isParent") boolean isParent,
                                                          @Param("collectionIds") Collection<Long> collectionIds);
}
