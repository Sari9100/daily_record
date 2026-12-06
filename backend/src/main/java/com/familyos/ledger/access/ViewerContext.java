package com.familyos.ledger.access;

import java.util.Set;

/**
 * 요청 1회 계산되는 뷰어 정보. 가계부 권한 판정의 입력.
 * S2 에서 openChildIds(자녀 공개 설정 반영), S3 에서 grant 집합이 추가된다.
 *
 * @param parentPersonIds 가족 내 role=PARENT 전원(본인 포함 가능)
 * @param childPersonIds  가족 내 role=CHILD 전원
 */
public record ViewerContext(
        Long personId,
        Long familyId,
        boolean isParent,
        Set<Long> parentPersonIds,
        Set<Long> childPersonIds
) {
    public boolean isChildPerson(Long personId) {
        return personId != null && childPersonIds.contains(personId);
    }

    public boolean isParentPerson(Long personId) {
        return personId != null && parentPersonIds.contains(personId);
    }
}
