package com.familyos.collection.entity;

import com.familyos.common.entity.FamilyScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * 이벤트(Collection)의 가족 참여자(R-b, architecture/30 D3-1). 요청에 memberIds 가 없으면(null) 기존
 * 값을 유지하고, {@code []}이면 비운다(V2) — 서비스 계층에서 구분한다. UNIQUE(collection_id, person_id,
 * alive_uk) 는 DDL.
 */
@Entity
@Table(name = "collection_member")
public class CollectionMember extends FamilyScopedEntity {

    @Column(name = "collection_id", nullable = false, updatable = false)
    private Long collectionId;

    @Column(name = "person_id", nullable = false, updatable = false)
    private Long personId;

    protected CollectionMember() {
    }

    public CollectionMember(Long familyId, Long collectionId, Long personId) {
        setFamilyId(familyId);
        this.collectionId = collectionId;
        this.personId = personId;
    }

    public Long getCollectionId() {
        return collectionId;
    }

    public Long getPersonId() {
        return personId;
    }
}
