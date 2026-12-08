package com.familyos.collection.mapper;

import com.familyos.collection.dto.CollectionSummaryResponse;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;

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
}
