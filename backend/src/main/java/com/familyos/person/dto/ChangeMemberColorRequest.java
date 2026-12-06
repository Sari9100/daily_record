package com.familyos.person.dto;

import com.familyos.person.entity.MemberColor;
import org.jspecify.annotations.Nullable;

/** PUT /api/v1/me/settings/member-color. color=null 은 기본 배정으로 되돌림. */
public record ChangeMemberColorRequest(@Nullable MemberColor color) {
}
