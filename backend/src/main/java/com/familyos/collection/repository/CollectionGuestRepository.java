package com.familyos.collection.repository;

import com.familyos.collection.entity.CollectionGuest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface CollectionGuestRepository extends JpaRepository<CollectionGuest, Long> {

    List<CollectionGuest> findByCollectionIdAndFamilyId(Long collectionId, Long familyId);

    /** 목록 응답의 guestNames 일괄 로딩 — N+1 방지. */
    List<CollectionGuest> findByCollectionIdInAndFamilyId(Collection<Long> collectionIds, Long familyId);
}
