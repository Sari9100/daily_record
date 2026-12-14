package com.familyos.ledger.dto;

import org.jspecify.annotations.Nullable;

import java.time.Instant;

/**
 * 거래 목록·단건 열람 매퍼 행(architecture/25 §3.4). {@code masked=true}이면 JPA 로딩 없이
 * {@link TransactionResponse#masked(Long, Instant)} 로 응답을 만든다(민감 값을 앱 메모리에 올리지 않음).
 *
 * <p>{@code modifiedBy}(S6 H7): {@code updated_by}가 있고 {@code created_by}와 다르면 그 값, 아니면
 * {@code null}(마스킹 행 포함). 3-arg 생성자는 기존 호출부 호환용(모든 기존 호출은 non-masked 신규
 * 생성이라 {@code modifiedBy=null}이 맞다).
 */
public record TransactionRow(Long id, Instant occurredAt, boolean masked, @Nullable Long modifiedBy) {

    public TransactionRow(Long id, Instant occurredAt, boolean masked) {
        this(id, occurredAt, masked, null);
    }
}
