package com.familyos.person.dto;

import com.familyos.common.domain.FamilyRole;
import com.familyos.person.entity.MemberColor;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** GET /api/v1/family — 현재 가족 정보 + 구성원 목록. */
public record FamilyOverviewResponse(
        FamilyDto family,
        List<MemberDto> members
) {

    public record FamilyDto(Long id, String name) {
    }

    /**
     * @param ledgerShared       [UX-4, W6] 뷰어가 부모이고 대상이 자녀일 때만 그 자녀의 가계부 공개 여부.
     *                           그 외(뷰어가 자녀, 대상이 부모)는 null.
     * @param sharedAccountCount [UX-4, W6] 뷰어가 부모일 때만 그 구성원이 공유받은 alive grant 수. 그 외 null.
     */
    public record MemberDto(
            Long personId,
            String name,
            FamilyRole role,
            boolean hasAccount,
            MemberColor color,
            @Nullable Boolean ledgerShared,
            @Nullable Integer sharedAccountCount
    ) {
    }
}
