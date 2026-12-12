package com.familyos.collection.entity;

import com.familyos.common.entity.FamilyScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * 이벤트(Collection)에 참여했지만 앱을 쓰지 않는 사람 — 이름만 둔다, 권한과 무관(R-b, architecture/30
 * D3-2). 요청에 guestNames 가 없으면(null) 기존 값을 유지하고, {@code []}이면 비운다(V3). 같은 이벤트
 * 안에서 이름 중복(앞뒤 공백 제거 후)은 서비스 계층에서 하나로 합친다. UNIQUE(collection_id, name,
 * alive_uk) 는 DDL.
 */
@Entity
@Table(name = "collection_guest")
public class CollectionGuest extends FamilyScopedEntity {

    @Column(name = "collection_id", nullable = false, updatable = false)
    private Long collectionId;

    @Column(name = "name", nullable = false, length = 30)
    private String name;

    protected CollectionGuest() {
    }

    public CollectionGuest(Long familyId, Long collectionId, String name) {
        setFamilyId(familyId);
        this.collectionId = collectionId;
        this.name = name;
    }

    public Long getCollectionId() {
        return collectionId;
    }

    public String getName() {
        return name;
    }
}
