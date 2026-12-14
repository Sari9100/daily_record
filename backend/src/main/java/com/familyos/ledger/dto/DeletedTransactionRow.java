package com.familyos.ledger.dto;

import com.familyos.common.domain.Visibility;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.TransactionSource;
import com.familyos.ledger.entity.TransactionType;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * [S6 H11] 복원 대상 — soft-delete된 거래는 {@code @SoftDelete}가 JPA 조회를 가린다, MyBatis 원시
 * SQL로만 읽는다. 계좌 소유 정보(sourceOwnerType·targetOwnerType 등)는 <b>삭제 포함</b>으로 조인해서
 * 담는다 — {@code LedgerAccessPolicy.editRole}의 권한 판정(H2)에 쓴다.
 */
public record DeletedTransactionRow(
        Long id,
        Long familyId,
        Long createdBy,
        TransactionType transactionType,
        BigDecimal amount,
        String currency,
        @Nullable Long sourceAccountId,
        @Nullable AccountOwnerType sourceOwnerType,
        @Nullable Long sourceOwnerPersonId,
        @Nullable Long targetAccountId,
        @Nullable AccountOwnerType targetOwnerType,
        @Nullable Long targetOwnerPersonId,
        @Nullable Long categoryId,
        @Nullable Long subjectPersonId,
        Visibility visibility,
        Instant occurredAt,
        @Nullable String memo,
        @Nullable Long collectionId,
        TransactionSource source,
        boolean visibleToGrantees,
        Instant deletedAt
) {
}
