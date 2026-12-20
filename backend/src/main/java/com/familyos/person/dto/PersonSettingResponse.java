package com.familyos.person.dto;

import com.familyos.person.entity.DetailLevel;
import com.familyos.person.entity.MemberColor;
import com.familyos.person.entity.StatsBasis;
import com.familyos.person.entity.ViewMode;
import org.jspecify.annotations.Nullable;

/** GET/PUT /api/v1/me/settings 응답. {@code statsDefaultBasis}는 항상 해석된 값(S4) — 저장값이 없으면 역할 기본값. */
public record PersonSettingResponse(
        DetailLevel sharedScheduleDetailLevel,
        ViewMode ledgerDefaultView,
        ViewMode scheduleDefaultView,
        ViewMode diaryDefaultView,
        boolean shareLedgerWithParents,
        @Nullable MemberColor memberColor,
        StatsBasis statsDefaultBasis,
        boolean notifySharedSpend,
        @Nullable Long notifyMinAmount,
        boolean notifyComments,
        boolean notifyDailyBrief
) {
}
