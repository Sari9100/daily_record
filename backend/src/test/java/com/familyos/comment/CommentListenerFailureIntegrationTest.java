package com.familyos.comment;

import com.familyos.comment.dto.CommentRequest;
import com.familyos.comment.dto.CommentResponse;
import com.familyos.comment.entity.CommentTargetType;
import com.familyos.comment.repository.CommentRepository;
import com.familyos.comment.service.CommentService;
import com.familyos.collection.entity.Collection;
import com.familyos.collection.repository.CollectionRepository;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.notification.service.NotificationService;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.entity.UserAccount;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.FamilyRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.person.repository.UserAccountRepository;
import com.familyos.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

/**
 * architecture/39 §4-7(다섯째 줄): 코멘트 알림 리스너(정확히는 그 아래 {@link NotificationService})가
 * 예외를 던져도 코멘트 저장은 커밋된다(K12). {@code NotificationService}를 {@code @MockitoBean}으로
 * 바꿔치기하므로 {@link CommentIntegrationTest}와는 별도 클래스로 둔다(S5
 * {@code NotificationListenerFailureIntegrationTest}와 같은 이유 — 같은 컨텍스트를 공유하면 다른
 * 테스트들도 알림이 전부 mock 처리되어 버린다).
 */
@SpringBootTest
class CommentListenerFailureIntegrationTest extends AbstractIntegrationTest {

    @MockitoBean
    NotificationService notificationService;

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired UserAccountRepository userAccountRepository;
    @Autowired CollectionRepository collectionRepository;
    @Autowired CommentService commentService;
    @Autowired CommentRepository commentRepository;

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    @Test
    void 알림_생성중_예외가_나도_코멘트_저장은_커밋된다() {
        Long familyId = familyRepository.saveAndFlush(new Family("S8실패가족")).getId();
        Long p1 = personRepository.saveAndFlush(new Person("엄마", null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(p1).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        userAccountRepository.saveAndFlush(new UserAccount(personRepository.findById(p1).orElseThrow(), "login" + p1, "x"));
        Long ev = collectionRepository.saveAndFlush(new Collection(familyId, "여행", null, null, null)).getId();

        doThrow(new RuntimeException("강제 실패(테스트)"))
                .when(notificationService).commentAdded(any(), any(), any(), any(), any(), any());
        doThrow(new RuntimeException("강제 실패(테스트)"))
                .when(notificationService).commentMention(any(), any(), any(), any(), any(), any());

        FamilyContext.set(new AuthUser(p1, 1L, familyId, FamilyRole.PARENT));
        CommentResponse res = commentService.create(new CommentRequest(CommentTargetType.EVENT, ev, "코멘트", null)); // 예외가 전파되면 안 된다

        assertThat(res.id()).isNotNull();
        assertThat(commentRepository.findByIdAndFamilyId(res.id(), familyId)).isPresent();
    }
}
