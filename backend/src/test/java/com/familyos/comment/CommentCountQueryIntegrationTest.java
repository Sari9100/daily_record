package com.familyos.comment;

import com.familyos.comment.dto.CommentRequest;
import com.familyos.comment.entity.CommentTargetType;
import com.familyos.comment.repository.CommentRepository;
import com.familyos.comment.service.CommentService;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.ledger.dto.TransactionRequest;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import com.familyos.ledger.entity.TransactionSource;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.ledger.service.TransactionService;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;

/**
 * architecture/39 §4-8(쿼리 수): 거래 목록에서 commentCount 집계 쿼리가 "항목 수와 무관하게" 1번만
 * 나가는지 {@code CommentRepository}를 {@code @MockitoSpyBean}으로 감싸 호출 횟수를 verify 한다
 * (K13 — 단일 GROUP BY, N+1 금지). 스파이 적용 범위를 좁히려고 별도 클래스로 둔다.
 */
@SpringBootTest
class CommentCountQueryIntegrationTest extends AbstractIntegrationTest {

    @MockitoSpyBean
    CommentRepository commentRepository;

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired UserAccountRepository userAccountRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired TransactionService transactionService;
    @Autowired CommentService commentService;

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    @Test
    void 거래_목록_20건에서_commentCount_집계_쿼리는_1번만_나간다() {
        Long familyId = familyRepository.saveAndFlush(new Family("S8쿼리가족")).getId();
        Long p1 = personRepository.saveAndFlush(new Person("엄마", null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(p1).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        userAccountRepository.saveAndFlush(new UserAccount(personRepository.findById(p1).orElseThrow(), "login" + p1, "x"));
        Long acc = accountRepository.saveAndFlush(
                new Account(familyId, "계좌", AssetType.BANK, AccountOwnerType.PERSON, p1, Visibility.PRIVATE)).getId();

        FamilyContext.set(new AuthUser(p1, 1L, familyId, FamilyRole.PARENT));
        List<Long> txIds = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) {
            TransactionRequest req = new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("1000"), "KRW",
                    acc, null, null, null, Visibility.PRIVATE, Instant.now(), "메모" + i, null,
                    TransactionSource.MANUAL, null);
            txIds.add(transactionService.create(req).id());
        }
        // 20건 중 5건에만 코멘트를 남겨 "맵에 없는 id는 0"도 같이 확인한다.
        for (int i = 0; i < 5; i++) {
            commentService.create(new CommentRequest(CommentTargetType.TRANSACTION, txIds.get(i), "코멘트" + i, null));
        }

        var page = transactionService.list(null, null, null, null, null, null, null, null, null, 0, 20);
        assertThat(page.content()).hasSize(20);
        assertThat(page.content().stream().filter(r -> r.commentCount() != null && r.commentCount() > 0).count()).isEqualTo(5);

        verify(commentRepository, org.mockito.Mockito.times(1))
                .countByTargets(any(), any(), any());
    }
}
