package com.familyos.ledger.repository;

import com.familyos.ledger.entity.Transaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 거래 쓰기·단건 로딩용 JPA 리포지토리.
 *
 * <p>목록·단건 열람(권한 판정 포함)은 S2(architecture/17)부터 MyBatis
 * {@code TransactionQueryMapper}(id만 반환)로 이관했다 — 열람 규칙은
 * {@code LedgerAccessFragments.txVisible} 한 곳. 이 리포지토리는 수정·삭제 전 엔티티 로딩에만 쓴다.
 */
public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    Optional<Transaction> findByIdAndFamilyId(Long id, Long familyId);

    /**
     * [S7, architecture/28 §1.1] 공유 계좌 월 한도 — 그 계좌·그 작성자(grantee)·EXPENSE·그 기간의 합.
     * {@code @SoftDelete}가 삭제된 행을 자동으로 거른다.
     */
    @Query("select coalesce(sum(t.amount), 0) from Transaction t where t.familyId = :familyId and t.sourceAccountId = :accountId "
            + "and t.createdBy = :personId and t.transactionType = com.familyos.ledger.entity.TransactionType.EXPENSE "
            + "and t.occurredAt >= :from and t.occurredAt < :to")
    BigDecimal sumGranteeExpense(@Param("familyId") Long familyId, @Param("accountId") Long accountId,
                                @Param("personId") Long personId, @Param("from") Instant from, @Param("to") Instant to);

    /**
     * [R-b §2.4, V6] 이벤트 가져오기 후보 — 내가 쓴 것만, TRANSFER 제외, 아직 이벤트에 안 연결된 것.
     * {@code @SoftDelete}가 삭제된 행을 자동으로 거른다.
     */
    @Query("select t from Transaction t where t.familyId = :familyId and t.createdBy = :personId "
            + "and t.collectionId is null and t.transactionType <> com.familyos.ledger.entity.TransactionType.TRANSFER "
            + "and t.occurredAt >= :from and t.occurredAt < :to order by t.occurredAt desc")
    List<Transaction> findCandidates(@Param("familyId") Long familyId, @Param("personId") Long personId,
                                     @Param("from") Instant from, @Param("to") Instant to);
}
