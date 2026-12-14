package com.familyos.notification.event;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.util.List;

/**
 * [S6, architecture/36 H16·H17] 계좌 소유자가 작성자의 거래를 수정·삭제했을 때 발행. 받는 사람은
 * 항상 {@code authorPersonId}. {@code label}은 메모가 있으면 메모, 없으면 카테고리명(없으면 "거래").
 * 같은 리스너 트랜잭션에서 S5의 알림들과 섞이지 않게 전용 리스너 메서드로 처리한다(problems/31 N2 교훈).
 *
 * <p>[UX-7 U4] {@code previousAmount}는 EDITED에서 금액이 바뀌었을 때 알림 세부 줄("8,000 → 8,500원")을
 * 만드는 데만 쓴다 — {@code TransactionService.update}의 소유자 수정 발행 지점만 {@code before.amount()}를
 * 넘기고, DELETED(삭제)는 항상 {@code null}(이미 {@code amount}가 삭제된 거래의 금액이라 전/후 비교가 필요 없다).
 */
public record TransactionModifiedByOwnerEvent(
        Long familyId,
        Long transactionId,
        Long actorPersonId,
        Long authorPersonId,
        Kind kind,
        List<String> changedFields,
        String label,
        BigDecimal amount,
        @Nullable BigDecimal previousAmount
) {
    public enum Kind { EDITED, DELETED }
}
