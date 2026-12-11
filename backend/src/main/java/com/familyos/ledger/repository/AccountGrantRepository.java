package com.familyos.ledger.repository;

import com.familyos.ledger.entity.AccountGrant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** {@code @SoftDelete}가 alive 는 자동 처리. family_id 는 명시(멀티테넌트 격리, 단건 조회 관례). */
public interface AccountGrantRepository extends JpaRepository<AccountGrant, Long> {

    /** 뷰어가 받은 grant 전체(ViewerContext.grantsByAccount 구성용). */
    List<AccountGrant> findByFamilyIdAndGranteePersonId(Long familyId, Long granteePersonId);

    /** 소유자 응답(AccountResponse.grants[]) 일괄 조회 — N+1 방지. */
    List<AccountGrant> findByFamilyIdAndAccountIdIn(Long familyId, Collection<Long> accountIds);

    Optional<AccountGrant> findByFamilyIdAndAccountIdAndGranteePersonId(Long familyId, Long accountId, Long granteePersonId);

    /** [UX-4, W6] 가족 화면 자녀 줄의 "공유 중인 계좌 N개" — alive grant 수. */
    long countByFamilyIdAndGranteePersonId(Long familyId, Long granteePersonId);
}
