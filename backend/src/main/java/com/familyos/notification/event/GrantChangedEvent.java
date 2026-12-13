package com.familyos.notification.event;

/** [N4·N10] {@code AccountGrantService.put}(추가·변경)·{@code delete}(해제)에서 값이 실제로 바뀌었을 때만 발행. */
public record GrantChangedEvent(
        Long familyId,
        Long accountId,
        Long granteePersonId,
        Kind kind,
        Long actorPersonId
) {
    public enum Kind { ADDED, CHANGED, REMOVED }
}
