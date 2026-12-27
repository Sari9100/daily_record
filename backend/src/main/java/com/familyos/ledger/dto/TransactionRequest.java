package com.familyos.ledger.dto;

import com.familyos.common.domain.Visibility;
import com.familyos.ledger.entity.TransactionSource;
import com.familyos.ledger.entity.TransactionType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * 거래 생성/수정 요청.
 *
 * <p>서버 결정 값(family_id, settlement_status)은 받지 않는다. visibility 는 PRIVATE/PARENTS/FAMILY 만(서비스 검증).
 * collectionId 는 alive 검증 후 연결. tagIds 는 alive 검증 후 TransactionTag 로 동기화된다(TransactionService 참고).
 * {@code visibleToGrantees}(architecture/25 §3.5)는 기본 false — 허용 조건은 {@code LedgerAccessPolicy}
 * {@code assertCanSetVisibleToGrantees} 참고.
 */
public record TransactionRequest(
        @NotNull TransactionType transactionType,
        @NotNull @Positive BigDecimal amount,
        @Nullable String currency,
        @Nullable Long sourceAccountId,
        @Nullable Long targetAccountId,
        @Nullable Long categoryId,
        @Nullable Long subjectPersonId,
        @NotNull Visibility visibility,
        @NotNull Instant occurredAt,
        @Nullable String memo,
        @Nullable Long collectionId,
        @Nullable TransactionSource source,
        @Nullable List<Long> tagIds,
        @Nullable Boolean visibleToGrantees
) {

    /**
     * 13-arg 호환 생성자 — N-4c(architecture/47)로 텔레그램은 은퇴했지만, 테스트 등 일부 호출부가
     * "공유 안 함" 기본값 거래를 간단히 만들 때 여전히 이 arity 를 쓴다. visibleToGrantees 는
     * false(기본값)로 둔다. 에이전트 경로({@code integration/agent/service/AgentApiService.withAgentSource},
     * source=TELEGRAM 고정)는 더 이상 이 생성자를 쓰지 않고 visibleToGrantees 를 포함한 캐노니컬
     * 생성자를 쓴다(P0-3).
     */
    public TransactionRequest(TransactionType transactionType, BigDecimal amount, @Nullable String currency,
                              @Nullable Long sourceAccountId, @Nullable Long targetAccountId,
                              @Nullable Long categoryId, @Nullable Long subjectPersonId,
                              Visibility visibility, Instant occurredAt, @Nullable String memo,
                              @Nullable Long collectionId, @Nullable TransactionSource source,
                              @Nullable List<Long> tagIds) {
        this(transactionType, amount, currency, sourceAccountId, targetAccountId, categoryId, subjectPersonId,
                visibility, occurredAt, memo, collectionId, source, tagIds, null);
    }

    public List<Long> tagIdsOrEmpty() {
        return tagIds == null ? List.of() : tagIds;
    }

    public boolean visibleToGranteesOrDefault() {
        return visibleToGrantees != null && visibleToGrantees;
    }
}
