package com.familyos.person.dto;

import com.familyos.person.entity.DetailLevel;
import com.familyos.person.entity.StatsBasis;
import com.familyos.person.entity.ViewMode;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * PUT /api/v1/me/settings — 항상 설정 전체(4개 필드)를 보낸다(부분 업데이트 아님).
 * shareLedgerWithParents·statsDefaultBasis 는 예외적으로 선택(null = 기존 값 유지) — 기존
 * 클라이언트가 이 필드 없이 PUT 해도 깨지지 않게 하기 위함(S2·S4).
 */
public record UpdatePersonSettingRequest(
        @NotNull DetailLevel sharedScheduleDetailLevel,
        @NotNull ViewMode ledgerDefaultView,
        @NotNull ViewMode scheduleDefaultView,
        @NotNull ViewMode diaryDefaultView,
        @Nullable Boolean shareLedgerWithParents,
        @Nullable StatsBasis statsDefaultBasis
) {
}
