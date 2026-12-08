package com.familyos.ledger.dto;

import java.time.Instant;

/**
 * 거래 목록·단건 열람 매퍼 행(architecture/25 §3.4). {@code masked=true}이면 JPA 로딩 없이
 * {@link TransactionResponse#masked(Long, Instant)} 로 응답을 만든다(민감 값을 앱 메모리에 올리지 않음).
 */
public record TransactionRow(Long id, Instant occurredAt, boolean masked) {
}
