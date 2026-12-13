package com.familyos.notification;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.ledger.dto.TransactionRequest;
import com.familyos.ledger.dto.TransactionResponse;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountGrant;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import com.familyos.ledger.entity.Transaction;
import com.familyos.ledger.entity.TransactionSource;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.repository.AccountGrantRepository;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.ledger.repository.TransactionRepository;
import com.familyos.ledger.service.TransactionService;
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

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

/**
 * S5 §1.4-8: 리스너(정확히는 그 아래 {@link NotificationService})가 예외를 던져도 거래 저장은
 * 커밋된다(N3). {@code NotificationService} 를 {@code @MockitoBean} 으로 바꿔치기하므로
 * {@link NotificationIntegrationTest} 와는 별도 클래스로 둔다(같은 컨텍스트를 공유하면 다른 테스트들도
 * 알림이 전부 mock 처리되어 버린다).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class NotificationListenerFailureIntegrationTest extends AbstractIntegrationTest {

    @MockitoBean
    NotificationService notificationService;

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired AccountGrantRepository grantRepository;
    @Autowired UserAccountRepository userAccountRepository;
    @Autowired TransactionService transactionService;
    @Autowired TransactionRepository transactionRepository;

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    @Test
    void 알림_생성중_예외가_나도_거래_저장은_커밋된다() {
        Long familyId = familyRepository.saveAndFlush(new Family("S5실패가족")).getId();
        Long owner = personRepository.saveAndFlush(new Person("엄마", null, null)).getId();
        Long writer = personRepository.saveAndFlush(new Person("아빠", null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(owner).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(writer).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        userAccountRepository.saveAndFlush(new UserAccount(personRepository.findById(owner).orElseThrow(), "o" + owner, "x"));
        userAccountRepository.saveAndFlush(new UserAccount(personRepository.findById(writer).orElseThrow(), "w" + writer, "x"));
        Long acc = accountRepository.saveAndFlush(
                new Account(familyId, "신한카드", AssetType.BANK, AccountOwnerType.PERSON, owner, Visibility.PRIVATE)).getId();
        grantRepository.saveAndFlush(new AccountGrant(familyId, acc, writer, true, false, null));

        doThrow(new RuntimeException("강제 실패(테스트)"))
                .when(notificationService).sharedSpend(any(), any(), any(), any(), any());

        FamilyContext.set(new AuthUser(writer, 1L, familyId, FamilyRole.PARENT));
        TransactionRequest req = new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("4500"), "KRW",
                acc, null, null, null, Visibility.PRIVATE, Instant.now(), null, null, TransactionSource.MANUAL, null, null);

        TransactionResponse res = transactionService.create(req); // 예외가 전파되면 안 된다

        assertThat(res.id()).isNotNull();
        Transaction saved = transactionRepository.findByIdAndFamilyId(res.id(), familyId).orElseThrow();
        assertThat(saved.getAmount()).isEqualByComparingTo("4500");
    }
}
