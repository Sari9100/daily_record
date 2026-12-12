package com.familyos.collection.repository;

import com.familyos.collection.entity.CollectionMember;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface CollectionMemberRepository extends JpaRepository<CollectionMember, Long> {

    List<CollectionMember> findByCollectionIdAndFamilyId(Long collectionId, Long familyId);

    /** 목록 응답의 memberIds 일괄 로딩 — N+1 방지. */
    List<CollectionMember> findByCollectionIdInAndFamilyId(Collection<Long> collectionIds, Long familyId);
}
