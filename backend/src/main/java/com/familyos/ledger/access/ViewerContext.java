package com.familyos.ledger.access;

import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 요청 1회 계산되는 뷰어 정보. 가계부 권한 판정의 입력.
 * S2 에서 openChildIds(자녀 공개 설정 반영)가 추가됐고, S3(architecture/25)에서 grantsByAccount가 추가됐다.
 *
 * @param parentPersonIds 가족 내 role=PARENT 전원(본인 포함 가능)
 * @param childPersonIds  가족 내 role=CHILD 전원
 * @param openChildIds    childPersonIds 중 share_ledger_with_parents = 1(설정 행이 없으면 1로 간주) — R3 입력
 * @param grantsByAccount 내(뷰어)가 받은 alive 공유 — accountId → {@link GrantView}
 */
public record ViewerContext(
        Long personId,
        Long familyId,
        boolean isParent,
        Set<Long> parentPersonIds,
        Set<Long> childPersonIds,
        Set<Long> openChildIds,
        Map<Long, GrantView> grantsByAccount
) {
    public boolean isChildPerson(Long personId) {
        return personId != null && childPersonIds.contains(personId);
    }

    public boolean isParentPerson(Long personId) {
        return personId != null && parentPersonIds.contains(personId);
    }

    public boolean isGrantee(@Nullable Long accountId) {
        return accountId != null && grantsByAccount.containsKey(accountId);
    }

    public @Nullable GrantView grantFor(@Nullable Long accountId) {
        return accountId == null ? null : grantsByAccount.get(accountId);
    }

    /** R4 전체 열람 — can_view_all 이 켜진 계좌 id 집합. */
    public Set<Long> viewAllAccountIds() {
        return grantsByAccount.entrySet().stream()
                .filter(e -> e.getValue().canViewAll())
                .map(Map.Entry::getKey)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** 내가 공유받은(alive grant가 있는) 계좌 id 집합(지출 가능 여부와 무관). */
    public Set<Long> grantedAccountIds() {
        return grantsByAccount.keySet();
    }

    /** @param canSpend   이 계좌로 지출할 수 있는지
     *  @param canViewAll 소유자의 PRIVATE 거래까지 전체 열람할 수 있는지(R4) */
    public record GrantView(boolean canSpend, boolean canViewAll) {
    }
}
