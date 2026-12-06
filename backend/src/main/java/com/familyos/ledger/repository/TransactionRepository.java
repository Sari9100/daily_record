package com.familyos.ledger.repository;

import com.familyos.ledger.entity.Transaction;
import org.springframework.data.jpa.repository.JpaRepository;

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
}
