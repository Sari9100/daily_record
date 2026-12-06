package com.familyos.ledger.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * 거래 목록·단건 열람 — MyBatis. 열람 규칙은 {@code LedgerAccessFragments.txVisible} 한 곳.
 * id만 반환하고 엔티티는 JPA로 로딩한다(응답 매핑 재사용).
 * 파라미터는 record 대신 평평한 {@code @Param} 으로 넘긴다(OGNL record 접근자 의존 회피).
 */
@Mapper
public interface TransactionQueryMapper {

    List<Long> searchIds(@Param("familyId") Long familyId,
                         @Param("personId") Long personId,
                         @Param("isParent") boolean isParent,
                         @Param("parentIds") Collection<Long> parentIds,
                         @Param("openChildIds") Collection<Long> openChildIds,
                         @Param("from") @Nullable Instant from,
                         @Param("to") @Nullable Instant to,
                         @Param("type") @Nullable String type,
                         @Param("categoryId") @Nullable Long categoryId,
                         @Param("collectionId") @Nullable Long collectionId,
                         @Param("scope") @Nullable String scope,
                         @Param("q") @Nullable String q,
                         @Param("view") @Nullable String view,
                         @Param("memberId") @Nullable Long memberId,
                         @Param("offset") long offset,
                         @Param("limit") int limit);

    long countSearch(@Param("familyId") Long familyId,
                     @Param("personId") Long personId,
                     @Param("isParent") boolean isParent,
                     @Param("parentIds") Collection<Long> parentIds,
                     @Param("openChildIds") Collection<Long> openChildIds,
                     @Param("from") @Nullable Instant from,
                     @Param("to") @Nullable Instant to,
                     @Param("type") @Nullable String type,
                     @Param("categoryId") @Nullable Long categoryId,
                     @Param("collectionId") @Nullable Long collectionId,
                     @Param("scope") @Nullable String scope,
                     @Param("q") @Nullable String q,
                     @Param("view") @Nullable String view,
                     @Param("memberId") @Nullable Long memberId);

    @Nullable Long findVisibleId(@Param("familyId") Long familyId,
                                 @Param("personId") Long personId,
                                 @Param("isParent") boolean isParent,
                                 @Param("parentIds") Collection<Long> parentIds,
                                 @Param("openChildIds") Collection<Long> openChildIds,
                                 @Param("id") Long id);
}
