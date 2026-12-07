package com.familyos.assistant.repository;

import com.familyos.assistant.entity.AssistantConversation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/** 조회는 항상 family_id + person_id 로 — 본인 대화만(architecture/23 §4.1 사생활). */
public interface AssistantConversationRepository extends JpaRepository<AssistantConversation, Long> {

    /** 현재(닫히지 않은) 대화. 한 person 당 최대 1개가 되도록 서비스가 보장. */
    Optional<AssistantConversation> findFirstByFamilyIdAndPersonIdAndClosedAtIsNullOrderByIdDesc(
            @Param("familyId") Long familyId, @Param("personId") Long personId);
}
