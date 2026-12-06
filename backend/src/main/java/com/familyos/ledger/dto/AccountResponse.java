package com.familyos.ledger.dto;

import com.familyos.common.domain.Visibility;
import com.familyos.ledger.access.AccountUsability;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import org.jspecify.annotations.Nullable;

/**
 * 계좌 응답. relation/canManage/usable 은 뷰어 기준(LedgerAccessPolicy).
 * relation: OWNER | FAMILY | CREATOR | CHILD_VIEW | LEGACY_SHARED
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
        AccountUsability usable
) {
    public static AccountResponse of(Account a, String relation, boolean canManage, AccountUsability usable) {
        return new AccountResponse(
                a.getId(), a.getName(), a.getAssetType(),
                a.getOwnerType(), a.getOwnerPersonId(), a.getVisibility(),
                relation, canManage, usable);
    }
}
