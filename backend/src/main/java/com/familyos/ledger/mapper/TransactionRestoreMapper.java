package com.familyos.ledger.mapper;

import com.familyos.ledger.dto.DeletedTransactionRow;
import com.familyos.ledger.dto.LedgerHistoryRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;

/**
 * [S6, architecture/36 H11·H12·H15] 복원·변경 내역 — {@code @SoftDelete}가 가리는 삭제된 행을 MyBatis
 * 원시 SQL로 직접 다룬다. 모든 SQL에 {@code family_id} 조건을 둔다(H13, {@code MyBatisFamilyIdConventionTest}).
 */
@Mapper
public interface TransactionRestoreMapper {

    /** [H11 ①] 삭제된 거래 단건(삭제 포함 계좌 소유 정보까지). 없으면 null. */
    @Nullable DeletedTransactionRow findDeletedTransaction(@Param("familyId") Long familyId, @Param("id") Long id);

    /** [H11 ⑥] deleted_at/deleted_by 를 비운다. 영향 행 수(0이면 이미 복원됐거나 없음). */
    int restoreTransaction(@Param("familyId") Long familyId, @Param("id") Long id);

    /**
     * [H12] 그 거래의 {@code transaction_tag} 중 {@code [txDeletedAt-10초, txDeletedAt]}에 삭제됐고
     * 태그 자체가 alive인 것만 되살린다. {@code txDeletedAt}은 복원 UPDATE 전에 미리 읽어둔 값이어야 한다.
     */
    int restoreTagLinks(@Param("familyId") Long familyId, @Param("transactionId") Long transactionId,
                        @Param("txDeletedAt") Instant txDeletedAt);

    /** [H15] 변경 내역 목록 — 작성자·H2 소유자 권한, cursor(마지막 historyId) 기준 최신순. */
    List<LedgerHistoryRow> searchHistory(@Param("familyId") Long familyId, @Param("personId") Long personId,
                                         @Param("isParent") boolean isParent,
                                         @Param("cursor") @Nullable Long cursor, @Param("limit") int limit);
}
