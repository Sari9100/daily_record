package com.familyos.ledger.dto;

import com.familyos.common.domain.Visibility;
import com.familyos.ledger.access.AccountUsability;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * 계좌 응답. relation/canManage/usable 은 뷰어 기준(LedgerAccessPolicy).
 * relation: OWNER | FAMILY | CREATOR | CHILD_VIEW | GRANTEE
 *
 * <p>{@code visibility} 는 S3 이관 후 표시용 메타데이터다(architecture/25 G7) — 화면 입력에서는 빠지고,
 * 실제 공유 여부는 {@code grants}/{@code myGrant}(architecture/25 G5)로 판단한다.
 *
 * @param grants  소유자에게만 채워진다(뷰어가 OWNER). 이 계좌를 공유받은 사람 목록
 * @param myGrant grantee에게만 채워진다(뷰어가 GRANTEE). 내가 받은 공유 내용
 */
public record AccountResponse(
        Long id,
        String name,
        AssetType assetType,
        AccountOwnerType ownerType,
        @Nullable Long ownerPersonId,
        Visibility visibility,
        String relation,
        boolean canManage,
        AccountUsability usable,
        @Nullable List<GrantResponse> grants,
        @Nullable MyGrant myGrant
) {
    public static AccountResponse of(Account a, String relation, boolean canManage, AccountUsability usable,
                                     @Nullable List<GrantResponse> grants, @Nullable MyGrant myGrant) {
        return new AccountResponse(
                a.getId(), a.getName(), a.getAssetType(),
                a.getOwnerType(), a.getOwnerPersonId(), a.getVisibility(),
                relation, canManage, usable, grants, myGrant);
    }

    public record GrantResponse(Long personId, boolean canSpend, boolean canViewAll, @Nullable Long monthlyLimit) {
    }

    /** [S7] monthlyLimit — 입력 화면이 한도 상자를 그릴지 판단하는 데 쓴다(architecture/28 §1.4). */
    public record MyGrant(boolean canSpend, boolean canViewAll, @Nullable Long monthlyLimit) {
    }
}
