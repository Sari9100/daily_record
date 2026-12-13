package com.familyos.notification.event;

import com.familyos.ledger.dto.LimitWarning;

import java.util.List;

/**
 * [N3·N4] 거래 생성·수정 저장 뒤 발행. 리스너는 {@code FamilyContext}에 기대지 않으므로 필요한 값을
 * 모두 싣는다. {@code created=false}(수정)에서는 SHARED_ACCOUNT_SPEND를 만들지 않는다(N5) — LIMIT_*는
 * 생성·수정 둘 다 계산한다(N7).
 */
public record TransactionSavedEvent(
        Long familyId,
        Long transactionId,
        Long writerPersonId,
        boolean created,
        List<LimitWarning> warnings
) {
}
