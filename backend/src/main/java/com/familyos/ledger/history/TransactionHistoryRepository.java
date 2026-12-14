package com.familyos.ledger.history;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** [S6 H14] 단건 이력 조회 — 작성자·소유자 권한 판정은 서비스에서(TransactionService.editRole 과 같은 규칙). */
public interface TransactionHistoryRepository extends JpaRepository<TransactionHistory, Long> {

    List<TransactionHistory> findByFamilyIdAndTransactionIdOrderByChangedAtAsc(Long familyId, Long transactionId);
}
