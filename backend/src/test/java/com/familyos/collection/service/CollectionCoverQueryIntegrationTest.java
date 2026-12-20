package com.familyos.collection.service;

import com.familyos.collection.dto.CollectionRequest;
import com.familyos.collection.dto.CollectionResponse;
import com.familyos.collection.mapper.CollectionSummaryMapper;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.FamilyRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.photo.entity.Photo;
import com.familyos.photo.repository.PhotoRepository;
import com.familyos.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.verify;

/**
 * [UX-D C4, architecture/51 §6-7] 이벤트 목록 조회에서 커버 쿼리가 이벤트 수와 무관하게 1번만 나가는지
 * — {@code CollectionCoverQueryIntegrationTest}에서 {@code CommentCountQueryIntegrationTest}와 같은
 * 방식으로 {@code CollectionSummaryMapper}를 {@code @MockitoSpyBean}으로 감싸 호출 횟수를 verify 한다.
 * 스파이 적용 범위를 좁히려고 별도 클래스로 둔다.
 */
@SpringBootTest
class CollectionCoverQueryIntegrationTest extends AbstractIntegrationTest {

    @MockitoSpyBean
    CollectionSummaryMapper summaryMapper;

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired PhotoRepository photoRepository;
    @Autowired CollectionService collectionService;

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    @Test
    void 이벤트_5개_목록조회에서_커버_쿼리는_1번만_나간다() {
        Long familyId = familyRepository.saveAndFlush(new Family("UX-D쿼리가족")).getId();
        Long p = personRepository.saveAndFlush(new Person("나", null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(p).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        FamilyContext.set(new AuthUser(p, 1L, familyId, FamilyRole.PARENT));

        List<Long> collectionIds = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) {
            Long collectionId = collectionService.create(
                    new CollectionRequest("이벤트" + i, null, null, null, null, null, null)).id();
            Photo photo = photoRepository.saveAndFlush(
                    new Photo(familyId, null, "k-query-" + i, "o" + i + ".jpg", "h-query-" + i, Instant.now(), null, null));
            photo.changeCollection(collectionId);
            photoRepository.saveAndFlush(photo);
            collectionIds.add(collectionId);
        }

        List<CollectionResponse> list = collectionService.list(null, null, null, null);
        assertThat(list).extracting(CollectionResponse::id).containsAll(collectionIds);
        assertThat(list).allSatisfy(c -> {
            if (collectionIds.contains(c.id())) {
                assertThat(c.coverUrl()).isNotNull();
            }
        });

        verify(summaryMapper, org.mockito.Mockito.times(1))
                .selectCoverPhotoByCollection(any(), any(), anyBoolean(), any());
    }
}
