package com.familyos.assistant.repository;

import com.familyos.assistant.entity.AssistantMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** 조회는 항상 conversation_id + person_id 로 — 본인 메시지만(architecture/23 §4.1 사생활, 부모 권한도 예외 없음). */
public interface AssistantMessageRepository extends JpaRepository<AssistantMessage, Long> {

    /** id 내림차순 페이지(beforeId exclusive). 서비스가 다시 오름차순으로 뒤집어 반환한다. */
    List<AssistantMessage> findByConversationIdAndPersonIdAndIdLessThanOrderByIdDesc(
            Long conversationId, Long personId, Long beforeId, Pageable pageable);
}
