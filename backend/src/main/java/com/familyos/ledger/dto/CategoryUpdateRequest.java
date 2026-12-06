package com.familyos.ledger.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** 카테고리 수정. type 은 변경하지 않는다(통계 일관성). icon 은 선택(S2). */
public record CategoryUpdateRequest(
        @NotBlank String name,
        @Nullable Long parentId,
        @Nullable @Size(max = 50) @Pattern(regexp = "^[a-z0-9-]+$") String icon
) {
}
