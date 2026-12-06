package com.familyos.ledger.repository;

import com.familyos.ledger.entity.Account;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * ★ 단건 조회는 family_id 를 명시한다. Hibernate @Filter 는 em.find(by id) 에 적용되지 않으므로
 * findByIdAndFamilyId 로 멀티테넌트 격리를 직접 보장한다. @SoftDelete 가 alive 는 자동 처리.
 */
public interface AccountRepository extends JpaRepository<Account, Long> {

    Optional<Account> findByIdAndFamilyId(Long id, Long familyId);

    /** 거래 응답의 계좌 표시/마스킹 해석용 일괄 로딩(alive 만). */
    List<Account> findByIdInAndFamilyId(Collection<Long> ids, Long familyId);

    /**
     * 본인이 볼 수 있는 계좌 목록 — LedgerAccessPolicy.canSee 와 같은 조건(DB WHERE, 메모리 필터 금지).
     * 공용 / 소유자 / 생성자 / 부모→자녀 소유 / [L1] 부모→다른 부모의 PARENTS·FAMILY 개인 계좌.
     * childIds·parentIds 가 비면 호출부가 센티널(-1L)을 넣는다(빈 IN 방지).
     */
    @Query("""
            select a from Account a
            where a.familyId = :familyId
              and (a.ownerType = com.familyos.ledger.entity.AccountOwnerType.FAMILY
                   or a.ownerPersonId = :personId
                   or a.createdBy = :personId
                   or (:isParent = true and a.ownerPersonId in :childIds)
                   or (:isParent = true and a.ownerPersonId in :parentIds
                       and a.visibility in (com.familyos.common.domain.Visibility.PARENTS,
                                            com.familyos.common.domain.Visibility.FAMILY)))
            order by a.id asc
            """)
    List<Account> findVisible(@Param("familyId") Long familyId,
                              @Param("personId") Long personId,
                              @Param("isParent") boolean isParent,
                              @Param("childIds") Collection<Long> childIds,
                              @Param("parentIds") Collection<Long> parentIds);
}
