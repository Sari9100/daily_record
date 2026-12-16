package com.familyos.ledger.dto;

import com.familyos.common.domain.Visibility;
import com.familyos.ledger.entity.SettlementStatus;
import com.familyos.ledger.entity.TransactionType;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * 거래 응답.
 *
 * <p>결제 계좌(source/target)는 <b>그 계좌를 볼 수 있는 사람에게만 노출</b>
 * (S2, {@code LedgerAccessPolicy.canSee} 기준) — 볼 수 없으면 null. tags 는 연결된 태그
 * 이름 목록(TransactionTag 조인, TransactionService 참고).
 *
 * <p><b>마스킹(architecture/25 §2.4·G4·G8)</b>: {@code masked=true}이면 {@code id}와
 * {@code occurredAt} 외 모든 필드가 null이다(SQL CASE로 애초에 금액·메모를 비워 내려줌 — 앱 메모리에
 * 민감값이 올라오지 않는다). {@link #masked(Long, Instant)} 로만 만든다.
 */
public record TransactionResponse(
        Long id,
        @Nullable TransactionType transactionType,
        @Nullable BigDecimal amount,
        @Nullable String currency,
        @Nullable CategoryRef category,
        @Nullable AccountRef sourceAccount,
        @Nullable AccountRef targetAccount,
        @Nullable Long subjectPersonId,
        @Nullable Visibility visibility,
        @Nullable SettlementStatus settlementStatus,
        Instant occurredAt,
        @Nullable String memo,
        @Nullable Long collectionId,
        @Nullable List<String> tags,
        @Nullable Long createdBy,
        boolean canEdit,
        boolean masked,
        boolean visibleToGrantees,
        List<LimitWarning> warnings,
        /** [S6 H6] "AUTHOR"/"OWNER"/null. {@code canEdit = editRole != null}(의미 확장, 필드는 유지). */
        @Nullable String editRole,
        /** [S6 H7] updated_by가 있고 created_by와 다르면 그 값, 아니면 null(마스킹 행 포함). */
        @Nullable Long modifiedBy,
        /** [S8, architecture/39 K13] 보는 사람 기준 코멘트 수. 마스킹 행은 null(민감 집계 금지). */
        @Nullable Integer commentCount
) {
    /** 마스킹 행(architecture/25 §3.4 txMaskedCond) — 날짜만 보이고 나머지는 전부 null. */
    public static TransactionResponse masked(Long id, Instant occurredAt) {
        return new TransactionResponse(id, null, null, null, null, null, null, null, null, null,
                occurredAt, null, null, null, null, false, true, false, List.of(), null, null, null);
    }

    /** [S7] create/update 에서 flush 뒤 계산한 한도 경고를 붙인다(목록·단건 조회는 항상 빈 리스트). */
    public TransactionResponse withWarnings(List<LimitWarning> warnings) {
        return new TransactionResponse(id, transactionType, amount, currency, category, sourceAccount, targetAccount,
                subjectPersonId, visibility, settlementStatus, occurredAt, memo, collectionId, tags, createdBy,
                canEdit, masked, visibleToGrantees, warnings, editRole, modifiedBy, commentCount);
    }

    public record AccountRef(Long id, String name) {
    }

    public record CategoryRef(Long id, String name, @Nullable String icon) {
    }
}
