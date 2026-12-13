package com.familyos.notification.event;

/** [N3·N4·N8] 거래 soft-delete 뒤 발행. 해당 거래의 "아직 안 보이는" 알림을 취소한다. */
public record TransactionDeletedEvent(Long familyId, Long transactionId) {
}
