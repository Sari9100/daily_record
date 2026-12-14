package com.familyos.notification.event;

import java.math.BigDecimal;
import java.util.List;

/**
 * [S6, architecture/36 H16·H17] 계좌 소유자가 작성자의 거래를 수정·삭제했을 때 발행. 받는 사람은
 * 항상 {@code authorPersonId}. {@code label}은 메모가 있으면 메모, 없으면 카테고리명(없으면 "거래").
 * 같은 리스너 트랜잭션에서 S5의 알림들과 섞이지 않게 전용 리스너 메서드로 처리한다(problems/31 N2 교훈).
 */
public record TransactionModifiedByOwnerEvent(
        Long familyId,
        Long transactionId,
        Long actorPersonId,
        Long authorPersonId,
        Kind kind,
        List<String> changedFields,
        String label,
        BigDecimal amount
) {
    public enum Kind { EDITED, DELETED }
}
