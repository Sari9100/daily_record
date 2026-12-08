package com.familyos.ledger.dto;

import org.jspecify.annotations.Nullable;

/**
 * 계좌 공유 생성·수정 요청(architecture/25 §3.3). {@code canSpend}·{@code canViewAll} 이 둘 다
 * false이면 공유 해제(DELETE)와 같게 처리한다. {@code monthlyLimit}은 저장만 하고 경고·계산은 S7에서.
 */
public record GrantRequest(
        boolean canSpend,
        boolean canViewAll,
        @Nullable Long monthlyLimit
) {
}
