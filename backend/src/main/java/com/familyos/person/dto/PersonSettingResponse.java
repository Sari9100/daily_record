package com.familyos.person.dto;

import com.familyos.person.entity.DetailLevel;
import com.familyos.person.entity.MemberColor;
import com.familyos.person.entity.ViewMode;
import org.jspecify.annotations.Nullable;

/** GET/PUT /api/v1/me/settings 응답. */
public record PersonSettingResponse(
        DetailLevel sharedScheduleDetailLevel,
        ViewMode ledgerDefaultView,
        ViewMode scheduleDefaultView,
        ViewMode diaryDefaultView,
        boolean shareLedgerWithParents,
        @Nullable MemberColor memberColor
) {
}
