package com.familyos.integration.agent.dto;

import com.familyos.ledger.dto.TransactionRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * Hermes 거래 등록 요청(내부). 행동 주체는 {@code X-Agent-Token} 으로만 결정한다(architecture/23 §3.1,
 * C-4 §3.1 — 옛 telegramUserId 필드는 없앴다). source 는 서버가 TELEGRAM 으로 강제(클라 값 무시).
 */
public record AgentTransactionRequest(
        @NotNull @Valid TransactionRequest transaction
) {
}
