package com.familyos.ledger.history;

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
import com.familyos.ledger.history.dto.TransactionSnapshot;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;

/**
 * S6 §1.4-10: 이력·알림 실패 격리. {@code NotificationService}·{@code TransactionHistoryService}를
 * {@code @MockitoBean} 으로 바꿔치기해야 해서 {@link TransactionHistoryIntegrationTest}와는 별도
 * 클래스로 둔다(S5 {@code NotificationListenerFailureIntegrationTest}와 같은 이유 — 같은 컨텍스트를
 * 공유하면 다른 테스트들의 이력·알림이 전부 mock 처리되어 버린다).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class TransactionHistoryFailureIntegrationTest extends AbstractIntegrationTest {

    @MockitoBean
    NotificationService notificationService;

    @MockitoBean
    TransactionHistoryService historyService;

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired AccountGrantRepository grantRepository;
    @Autowired UserAccountRepository userAccountRepository;
    @Autowired TransactionRepository transactionRepository;
    @Autowired TransactionService transactionService;

    private static final TransactionSnapshot DEFAULT_SNAPSHOT = new TransactionSnapshot(
            TransactionType.EXPENSE, new BigDecimal("1000"), "KRW", null, null, null, null, null, null,
            null, Visibility.PRIVATE, Instant.now(), null, null, List.of(), List.of(), false);

    @BeforeEach
    void setUpDefaults() {
        lenient().when(historyService.snapshotOf(any(), any())).thenReturn(DEFAULT_SNAPSHOT);
        lenient().when(historyService.record(any(), any(), any(), any(), any(), any(), any())).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private Long newFamilyWithAccount(String ownerName, String writerName) {
        Long familyId = familyRepository.saveAndFlush(new Family("S6실패가족")).getId();
        Long owner = personRepository.saveAndFlush(new Person(ownerName, null, null)).getId();
        Long writer = personRepository.saveAndFlush(new Person(writerName, null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(owner).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(writer).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        userAccountRepository.saveAndFlush(new UserAccount(personRepository.findById(owner).orElseThrow(), "o" + owner, "x"));
        userAccountRepository.saveAndFlush(new UserAccount(personRepository.findById(writer).orElseThrow(), "w" + writer, "x"));
        this.ownerId = owner;
        this.writerId = writer;
        return familyId;
    }

    private Long ownerId;
    private Long writerId;

    @Test
    void 알림_리스너_실패는_수정을_막지_않는다() {
        Long familyId = newFamilyWithAccount("엄마", "아빠");
        Long acc = accountRepository.saveAndFlush(
                new Account(familyId, "신한카드", AssetType.BANK, AccountOwnerType.PERSON, ownerId, Visibility.PRIVATE)).getId();
        grantRepository.saveAndFlush(new AccountGrant(familyId, acc, writerId, true, false, null));

        FamilyContext.set(new AuthUser(writerId, 1L, familyId, FamilyRole.PARENT));
        TransactionRequest createReq = new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("4000"), "KRW",
                acc, null, null, null, Visibility.PRIVATE, Instant.now(), null, null, TransactionSource.MANUAL, null, null);
        TransactionResponse created = transactionService.create(createReq);

        doThrow(new RuntimeException("알림 생성 실패(테스트)"))
                .when(notificationService).transactionModifiedByOwner(any(), any(), any(), any(), any(), any(), any(), any(), any());
        // historyService.record() 의 반환값(changedFields)이 비어 있으면 소유자 알림 이벤트 자체가 발행되지
        // 않으므로, 이 테스트에서는 "금액이 바뀜"을 반환하도록 재정의한다.
        lenient().when(historyService.record(any(), any(), any(), any(), any(), any(), any())).thenReturn(List.of("amount"));

        FamilyContext.set(new AuthUser(ownerId, 1L, familyId, FamilyRole.PARENT));
        TransactionRequest ownerEdit = new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("4500"), "KRW",
                acc, null, null, null, Visibility.PRIVATE, created.occurredAt(), null, null, TransactionSource.MANUAL, null, null);

        TransactionResponse updated = transactionService.update(created.id(), ownerEdit); // 예외가 전파되면 안 된다

        assertThat(updated.amount()).isEqualByComparingTo("4500");
        Transaction reloaded = transactionRepository.findByIdAndFamilyId(created.id(), familyId).orElseThrow();
        assertThat(reloaded.getAmount()).isEqualByComparingTo("4500");
    }

    @Test
    void 이력_기록_실패는_수정도_롤백한다() {
        Long familyId = newFamilyWithAccount("엄마2", "아빠2");
        Long acc = accountRepository.saveAndFlush(
                new Account(familyId, "신한카드", AssetType.BANK, AccountOwnerType.PERSON, ownerId, Visibility.PRIVATE)).getId();

        FamilyContext.set(new AuthUser(ownerId, 1L, familyId, FamilyRole.PARENT));
        TransactionRequest createReq = new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("1000"), "KRW",
                acc, null, null, null, Visibility.PRIVATE, Instant.now(), null, null, TransactionSource.MANUAL, null, null);
        TransactionResponse created = transactionService.create(createReq);

        doThrow(new RuntimeException("이력 기록 실패(테스트)"))
                .when(historyService).record(any(), any(), any(), any(), any(), any(), any());

        TransactionRequest edit = new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("9999"), "KRW",
                acc, null, null, null, Visibility.PRIVATE, created.occurredAt(), null, null, TransactionSource.MANUAL, null, null);

        assertThatThrownBy(() -> transactionService.update(created.id(), edit)).isInstanceOf(RuntimeException.class);

        Transaction reloaded = transactionRepository.findByIdAndFamilyId(created.id(), familyId).orElseThrow();
        assertThat(reloaded.getAmount()).isEqualByComparingTo("1000"); // 롤백 — 안 바뀜
    }
}
