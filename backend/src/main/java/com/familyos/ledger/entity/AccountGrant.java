package com.familyos.ledger.entity;

import com.familyos.common.entity.FamilyScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;

/**
 * 계좌 공유(architecture/25 §2~3). 부모 소유 계좌를 같은 가족의 다른 구성원에게 공유한다.
 *
 * <p>{@code canSpend}: 그 계좌로 지출할 수 있는지. {@code canViewAll}: 소유자의 PRIVATE 거래까지
 * 전체 열람할 수 있는지(기본 꺼짐 — 거래 자체의 공개 범위로만 봄). {@code monthlyLimit}은 저장만
 * 하고 경고·계산은 S7에서 한다.
 */
@Entity
@Table(name = "account_grant")
public class AccountGrant extends FamilyScopedEntity {

    @Column(name = "account_id", nullable = false, updatable = false)
    private Long accountId;

    @Column(name = "grantee_person_id", nullable = false, updatable = false)
    private Long granteePersonId;

    @Column(name = "can_spend", nullable = false)
    private boolean canSpend;

    @Column(name = "can_view_all", nullable = false)
    private boolean canViewAll;

    @Column(name = "monthly_limit")
    private @Nullable Long monthlyLimit;

    protected AccountGrant() {
    }

    public AccountGrant(Long familyId, Long accountId, Long granteePersonId,
                        boolean canSpend, boolean canViewAll, @Nullable Long monthlyLimit) {
        setFamilyId(familyId);
        this.accountId = accountId;
        this.granteePersonId = granteePersonId;
        this.canSpend = canSpend;
        this.canViewAll = canViewAll;
        this.monthlyLimit = monthlyLimit;
    }

    public Long getAccountId() {
        return accountId;
    }

    public Long getGranteePersonId() {
        return granteePersonId;
    }

    public boolean isCanSpend() {
        return canSpend;
    }

    public boolean isCanViewAll() {
        return canViewAll;
    }

    public @Nullable Long getMonthlyLimit() {
        return monthlyLimit;
    }

    public void update(boolean canSpend, boolean canViewAll, @Nullable Long monthlyLimit) {
        this.canSpend = canSpend;
        this.canViewAll = canViewAll;
        this.monthlyLimit = monthlyLimit;
    }
}
