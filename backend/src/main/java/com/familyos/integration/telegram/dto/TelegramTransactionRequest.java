package com.familyos.integration.telegram.dto;

import com.familyos.ledger.dto.TransactionRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * Hermes 거래 등록 요청(내부). 행동 주체는 {@code X-Agent-Token}(있으면 우선) 또는 telegramUserId 로 결정한다
 * (architecture/23 §3.1 — 둘 다 없으면 400, 서비스 계층 {@code TelegramActorResolver} 가 판정).
 * source 는 서버가 TELEGRAM 으로 강제(클라 값 무시).
 */
public record TelegramTransactionRequest(
        @Nullable Long telegramUserId,
        @NotNull @Valid TransactionRequest transaction
) {
}
