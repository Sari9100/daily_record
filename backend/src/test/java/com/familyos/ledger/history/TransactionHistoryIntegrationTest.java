package com.familyos.ledger.history;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.ledger.access.LedgerRejectReason;
import com.familyos.ledger.dto.TransactionRequest;
import com.familyos.ledger.dto.TransactionResponse;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountGrant;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import com.familyos.ledger.entity.TransactionSource;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.history.dto.LedgerHistoryResponse;
import com.familyos.ledger.history.dto.TransactionHistoryItemResponse;
import com.familyos.ledger.repository.AccountGrantRepository;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.ledger.service.TransactionService;
import com.familyos.notification.entity.Notification;
import com.familyos.notification.entity.NotificationType;
import com.familyos.notification.repository.NotificationRepository;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.entity.UserAccount;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.FamilyRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.person.repository.UserAccountRepository;
import com.familyos.tag.entity.Tag;
import com.familyos.tag.repository.TagRepository;
import com.familyos.support.AbstractIntegrationTest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * S6(architecture/36) §1.4 통합 테스트(1~9 — 10은 {@link TransactionHistoryFailureIntegrationTest}).
 *
 * <p>S5({@code NotificationIntegrationTest})와 같은 이유로 클래스 레벨 {@code @Transactional} 을 쓰지
 * 않는다 — 소유자 알림은 {@code AFTER_COMMIT} 에서만 만들어지므로 테스트가 트랜잭션으로 감싸져
 * 롤백되면 리스너가 전혀 돌지 않는다. 각 테스트가 새 Family 를 만들어 서로 격리한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class TransactionHistoryIntegrationTest extends AbstractIntegrationTest {

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired AccountGrantRepository grantRepository;
    @Autowired UserAccountRepository userAccountRepository;
    @Autowired TagRepository tagRepository;
    @Autowired com.familyos.ledger.repository.TransactionRepository transactionRepository;
    @Autowired TransactionService transactionService;
    @Autowired TransactionHistoryService historyService;
    @Autowired TransactionHistoryRepository historyRepository;
    @Autowired NotificationRepository notificationRepository;
    @Autowired PlatformTransactionManager txManager;

    @PersistenceContext
    EntityManager em;

    private Long familyId;
    private Long owner;  // 부모, 계좌 소유자
    private Long writer; // 부모, grantee(작성자)

    @BeforeEach
    void setUpFamily() {
        familyId = familyRepository.saveAndFlush(new Family("S6가족")).getId();
        owner = personRepository.saveAndFlush(new Person("엄마", null, null)).getId();
        writer = personRepository.saveAndFlush(new Person("아빠", null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(owner).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(writer).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        activate(owner);
        activate(writer);
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    // ---- 픽스처 ----

    private void activate(Long personId) {
        userAccountRepository.saveAndFlush(
                new UserAccount(personRepository.findById(personId).orElseThrow(), "login" + personId, "x"));
    }

    private Long personWithRole(String name, FamilyRole role) {
        Long id = personRepository.saveAndFlush(new Person(name, null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(id).orElseThrow(), role, Instant.now()));
        activate(id);
        return id;
    }

    private Long account(Long ownerPersonId) {
        return accountRepository.saveAndFlush(
                new Account(familyId, "계좌", AssetType.BANK, AccountOwnerType.PERSON, ownerPersonId, Visibility.PRIVATE)).getId();
    }

    private void grant(Long accountId, Long granteePersonId, boolean canSpend, boolean canViewAll, @Nullable Long monthlyLimit) {
        grantRepository.saveAndFlush(new AccountGrant(familyId, accountId, granteePersonId, canSpend, canViewAll, monthlyLimit));
    }

    private void actAs(Long personId) {
        actAs(personId, FamilyRole.PARENT);
    }

    private void actAs(Long personId, FamilyRole role) {
        FamilyContext.set(new AuthUser(personId, 1L, familyId, role));
    }

    private TransactionRequest req(Long accountId, BigDecimal amount, Instant occurredAt, @Nullable List<Long> tagIds) {
        return new TransactionRequest(TransactionType.EXPENSE, amount, "KRW", accountId, null, null, null,
                Visibility.PRIVATE, occurredAt, null, null, TransactionSource.MANUAL, tagIds, null);
    }

    private TransactionRequest req(Long accountId, BigDecimal amount) {
        return req(accountId, amount, Instant.now(), null);
    }

    /** [테스트 전용] created_at 을 과거로 당긴다 — 60초 실행취소 제외 규칙(H15) 검증용. */
    private void backdateCreatedAt(Long transactionId, Instant at) {
        new TransactionTemplate(txManager).executeWithoutResult(status ->
                em.createNativeQuery("update `transaction` set created_at = :t where id = :id")
                        .setParameter("t", Timestamp.from(at))
                        .setParameter("id", transactionId)
                        .executeUpdate());
        em.clear();
    }

    /** [테스트 전용] deleted_at 을 과거로 당긴다 — 30일 복원 기한(H11) 검증용. */
    private void backdateDeletedAt(Long transactionId, Instant at) {
        new TransactionTemplate(txManager).executeWithoutResult(status ->
                em.createNativeQuery("update `transaction` set deleted_at = :t where id = :id")
                        .setParameter("t", Timestamp.from(at))
                        .setParameter("id", transactionId)
                        .executeUpdate());
        em.clear();
    }

    /**
     * [테스트 전용] 그 거래의 특정 태그 연결의 deleted_at 을 과거로 당긴다 — H12의 "같은 delete() 호출로
     * 지워진 것"(10초 창) 과 "그 전에 사용자가 뗀 것"을 구분하는 테스트는 실제로 10초 넘게 떨어뜨려야
     * 한다(두 호출이 수 ms 안에 연속 실행되면 창 안에 들어가 버린다).
     */
    private void backdateTagDeletedAt(Long transactionId, Long tagId, Instant at) {
        new TransactionTemplate(txManager).executeWithoutResult(status ->
                em.createNativeQuery("update transaction_tag set deleted_at = :t where transaction_id = :txId and tag_id = :tagId")
                        .setParameter("t", Timestamp.from(at))
                        .setParameter("txId", transactionId)
                        .setParameter("tagId", tagId)
                        .executeUpdate());
        em.clear();
    }

    // ---- 1. 생성·수정·삭제·복원마다 이력 1행, 같은 값 PUT은 0행, changed_fields 정확 ----

    @Test
    void 생성_수정_삭제_복원마다_이력이_남고_같은값_PUT은_추가되지_않는다() {
        Long acc = account(owner);
        actAs(owner);
        Instant occurredAt = Instant.parse("2026-06-19T08:30:00Z");
        TransactionRequest original = req(acc, new BigDecimal("10000"), occurredAt, null);

        TransactionResponse created = transactionService.create(original);
        List<TransactionHistory> h1 = historyRepository.findByFamilyIdAndTransactionIdOrderByChangedAtAsc(familyId, created.id());
        assertThat(h1).hasSize(1);
        assertThat(h1.get(0).getAction()).isEqualTo(HistoryAction.CREATE);

        transactionService.update(created.id(), original); // 같은 값
        assertThat(historyRepository.findByFamilyIdAndTransactionIdOrderByChangedAtAsc(familyId, created.id())).hasSize(1);

        transactionService.update(created.id(), req(acc, new BigDecimal("20000"), occurredAt, null)); // 금액만
        List<TransactionHistory> h3 = historyRepository.findByFamilyIdAndTransactionIdOrderByChangedAtAsc(familyId, created.id());
        assertThat(h3).hasSize(2);
        assertThat(h3.get(1).getAction()).isEqualTo(HistoryAction.UPDATE);
        assertThat(h3.get(1).getChangedFields()).isEqualTo("amount");

        transactionService.delete(created.id());
        List<TransactionHistory> h4 = historyRepository.findByFamilyIdAndTransactionIdOrderByChangedAtAsc(familyId, created.id());
        assertThat(h4).hasSize(3);
        assertThat(h4.get(2).getAction()).isEqualTo(HistoryAction.DELETE);

        transactionService.restore(created.id());
        List<TransactionHistory> h5 = historyRepository.findByFamilyIdAndTransactionIdOrderByChangedAtAsc(familyId, created.id());
        assertThat(h5).hasSize(4);
        assertThat(h5.get(3).getAction()).isEqualTo(HistoryAction.RESTORE);
    }

    // ---- 2. 소유자가 grantee 의 PRIVATE 거래를 금액만 수정 → 성공 + 알림, 잠금 필드 시도 → 422 ----

    @Test
    void 소유자는_금액만_고칠_수_있고_잠금필드_시도는_422다() {
        Long acc = account(owner);
        grant(acc, writer, true, false, null);
        actAs(writer);
        TransactionResponse created = transactionService.create(req(acc, new BigDecimal("3000")));

        actAs(owner);
        TransactionResponse updated = transactionService.update(created.id(),
                req(acc, new BigDecimal("3500"), created.occurredAt(), null));
        assertThat(updated.amount()).isEqualByComparingTo("3500");
        assertThat(updated.editRole()).isEqualTo("OWNER");

        List<Notification> writerNotifs = notificationRepository.findByFamilyIdAndRecipientPersonId(familyId, writer);
        assertThat(writerNotifs).anyMatch(n -> n.getType() == NotificationType.TX_EDITED_BY_OWNER);

        Long otherAccount = account(owner);
        assertThatThrownBy(() -> transactionService.update(created.id(),
                req(otherAccount, new BigDecimal("3500"), created.occurredAt(), null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.OWNER_EDIT_RESTRICTED);
    }

    // ---- 3. 공용 계좌 거래: 다른 부모가 수정·삭제 → 성공(OWNER) ----

    @Test
    void 공용계좌_거래는_다른_부모가_OWNER로_수정_삭제할_수_있다() {
        Long familyAcc = accountRepository.saveAndFlush(
                new Account(familyId, "공용계좌", AssetType.BANK, AccountOwnerType.FAMILY, null, Visibility.FAMILY)).getId();
        actAs(owner);
        TransactionResponse created = transactionService.create(
                new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("5000"), "KRW", familyAcc, null,
                        null, null, Visibility.FAMILY, Instant.now(), null, null, TransactionSource.MANUAL, null, null));

        actAs(writer); // 다른 부모
        TransactionResponse updated = transactionService.update(created.id(),
                new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("6000"), "KRW", familyAcc, null,
                        null, null, Visibility.FAMILY, created.occurredAt(), null, null, TransactionSource.MANUAL, null, null));
        assertThat(updated.editRole()).isEqualTo("OWNER");

        transactionService.delete(created.id()); // 예외 없이 성공
    }

    // ---- 4. 계좌 생성자(소유자 아님)·R3 열람 부모·grantee(can_view_all) → 404 ----

    @Test
    void 생성자_R3열람_뷰전용grantee는_수정할_수_없다() {
        Long child = personWithRole("자녀", FamilyRole.CHILD);

        // (a) 부모가 자녀 소유 계좌를 만들어줌 — 생성자(owner)는 소유자(child)가 아니라 수정 불가
        actAs(owner);
        Long childAcc = account(child);
        actAs(child, FamilyRole.CHILD);
        TransactionResponse byChild = transactionService.create(req(childAcc, new BigDecimal("1000")));
        actAs(owner);
        assertThatThrownBy(() -> transactionService.update(byChild.id(), req(childAcc, new BigDecimal("1100"))))
                .isInstanceOf(NotFoundException.class);

        // (b) R3 자동열람 부모(writer) — 자녀 자신 소유 계좌의 거래를 보기만, 수정은 불가
        actAs(child, FamilyRole.CHILD);
        Long childOwnAcc = account(child);
        TransactionResponse byChild2 = transactionService.create(req(childOwnAcc, new BigDecimal("1000")));
        actAs(writer);
        assertThatThrownBy(() -> transactionService.update(byChild2.id(), req(childOwnAcc, new BigDecimal("1100"))))
                .isInstanceOf(NotFoundException.class);

        // (c) can_view_all 만 받은 grantee — 전체 열람은 되지만 편집은 불가
        Long acc = account(owner);
        grant(acc, writer, false, true, null);
        actAs(owner);
        TransactionResponse byOwner = transactionService.create(req(acc, new BigDecimal("2000")));
        actAs(writer);
        assertThatThrownBy(() -> transactionService.update(byOwner.id(), req(acc, new BigDecimal("2100"))))
                .isInstanceOf(NotFoundException.class);
    }

    // ---- 5. 소유자 삭제 → 작성자에게 알림. 작성자 자신의 삭제 → 알림 없음 ----

    @Test
    void 소유자_삭제는_작성자에게_알림이_가고_작성자_자신의_삭제는_알림이_없다() {
        Long acc = account(owner);
        grant(acc, writer, true, false, null);
        actAs(writer);
        TransactionResponse created = transactionService.create(req(acc, new BigDecimal("1200")));

        actAs(owner);
        transactionService.delete(created.id());
        List<Notification> writerNotifs = notificationRepository.findByFamilyIdAndRecipientPersonId(familyId, writer);
        assertThat(writerNotifs).anyMatch(n -> n.getType() == NotificationType.TX_DELETED_BY_OWNER);

        long before = writerNotifs.stream().filter(n -> n.getType() == NotificationType.TX_DELETED_BY_OWNER).count();
        actAs(writer);
        TransactionResponse created2 = transactionService.create(req(acc, new BigDecimal("1300")));
        transactionService.delete(created2.id()); // 작성자 자신의 삭제
        long after = notificationRepository.findByFamilyIdAndRecipientPersonId(familyId, writer).stream()
                .filter(n -> n.getType() == NotificationType.TX_DELETED_BY_OWNER).count();
        assertThat(after).isEqualTo(before);
    }

    // ---- 6. 복원: 30일 안(+태그 10초 창) / 31일 만료 / 참조 삭제 / 공유해제 후 작성자·소유자 ----

    @Test
    void 복원_30일_태그10초창() {
        Long acc = account(owner);
        Tag tag1 = tagRepository.saveAndFlush(new Tag(familyId, "태그1"));
        Tag tag2 = tagRepository.saveAndFlush(new Tag(familyId, "태그2"));
        actAs(owner);
        Instant occurredAt = Instant.now();
        TransactionResponse created = transactionService.create(
                req(acc, new BigDecimal("4000"), occurredAt, List.of(tag1.getId(), tag2.getId())));

        // 삭제 전에 태그2를 뗀다(같은 delete() 호출이 아님 — 10초 창 밖으로 직접 당겨둔다).
        transactionService.update(created.id(), req(acc, new BigDecimal("4000"), occurredAt, List.of(tag1.getId())));
        backdateTagDeletedAt(created.id(), tag2.getId(), Instant.now().minusSeconds(120));

        transactionService.delete(created.id());
        TransactionResponse restored = transactionService.restore(created.id());

        assertThat(restored.tags()).containsExactly("태그1");
    }

    @Test
    void 복원_31일이면_만료다() {
        Long acc = account(owner);
        actAs(owner);
        TransactionResponse created = transactionService.create(req(acc, new BigDecimal("1000")));
        transactionService.delete(created.id());
        backdateDeletedAt(created.id(), Instant.now().minusSeconds(31L * 24 * 3600));

        assertThatThrownBy(() -> transactionService.restore(created.id()))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.RESTORE_EXPIRED);
    }

    @Test
    void 복원_참조계좌가_삭제되면_422다() {
        Long acc = account(owner);
        actAs(owner);
        TransactionResponse created = transactionService.create(req(acc, new BigDecimal("1000")));
        transactionService.delete(created.id());
        accountRepository.findByIdAndFamilyId(acc, familyId).ifPresent(accountRepository::delete);

        assertThatThrownBy(() -> transactionService.restore(created.id()))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.RESTORE_REFERENCE_GONE);
    }

    @Test
    void 복원_공유해제후_작성자는_422_소유자는_성공() {
        Long acc = account(owner);
        grant(acc, writer, true, false, null);
        actAs(writer);
        TransactionResponse created = transactionService.create(req(acc, new BigDecimal("1000")));
        transactionService.delete(created.id());

        actAs(owner);
        grantRepository.findByFamilyIdAndAccountIdAndGranteePersonId(familyId, acc, writer)
                .ifPresent(grantRepository::delete);

        actAs(writer);
        assertThatThrownBy(() -> transactionService.restore(created.id()))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(LedgerRejectReason.ACCOUNT_NOT_USABLE);

        actAs(owner);
        TransactionResponse restored = transactionService.restore(created.id());
        assertThat(restored.id()).isEqualTo(created.id());
    }

    // ---- 7. 이력 조회: 작성자·소유자 → 200, 그 외(마스킹 대상 포함) → 404. 삭제된 거래도 조회 ----

    @Test
    void 이력조회는_작성자_소유자만_되고_그외는_404다() {
        Long acc = account(owner);
        grant(acc, writer, true, false, null);
        Long maskedViewer = personWithRole("이모", FamilyRole.PARENT);
        grant(acc, maskedViewer, false, true, null); // can_view_all 뿐 — 마스킹 대상

        actAs(writer);
        TransactionResponse created = transactionService.create(req(acc, new BigDecimal("1500")));

        assertThat(historyService.historyFor(created.id())).isNotEmpty(); // 작성자

        actAs(owner);
        assertThat(historyService.historyFor(created.id())).isNotEmpty(); // 소유자

        actAs(maskedViewer);
        assertThatThrownBy(() -> historyService.historyFor(created.id())).isInstanceOf(NotFoundException.class);

        actAs(writer);
        transactionService.delete(created.id());
        List<TransactionHistoryItemResponse> afterDelete = historyService.historyFor(created.id());
        assertThat(afterDelete).extracting(TransactionHistoryItemResponse::action)
                .contains("CREATE", "DELETE");
    }

    // ---- problems/32 B1: 이력 스냅샷의 계좌 이름도 거래 상세와 같은 열람 권한으로 가려야 한다 ----

    @Test
    void 이력의_계좌이름은_볼_수_없으면_가려지고_볼_수_있으면_보인다() {
        // [문서 재현과 다른 계좌 구성] 재현 문서는 "엄마 PERSON 계좌 A를 아빠에게 공유"라고 적었지만,
        // TRANSFER의 출금측 사용 권한(`LedgerAccessPolicy.usability`의 transferSource)은 공용(FAMILY)
        // 계좌이거나 소유자 본인일 때만 허용되고 canSpend grant만으로는 안 된다(06-auth-design §4-5
        // 표의 "TRANSFER | owner, 공용, [L1]"). 그래서 A를 FAMILY(공용) 계좌로 두면 엄마도 "FAMILY계좌+
        // 부모"로 OWNER 역할을 그대로 얻으면서, 실제로 거래를 만들 수 있는 구성이 된다 — 검증하려는
        // 것(OWNER가 작성자 아닌 쪽에서 상대 계좌 이름이 가려지는지)은 동일하다.
        Long accA = accountRepository.saveAndFlush(
                new Account(familyId, "공용계좌", AssetType.BANK, AccountOwnerType.FAMILY, null, Visibility.PRIVATE)).getId();
        Long accB = account(writer); // 아빠 개인 계좌 B(엄마는 못 봄)

        actAs(writer);
        TransactionResponse created = transactionService.create(new TransactionRequest(
                TransactionType.TRANSFER, new BigDecimal("3000"), "KRW", accA, accB, null, null,
                Visibility.PRIVATE, Instant.now(), null, null, TransactionSource.MANUAL, null, null));

        actAs(owner); // A의 소유자(OWNER) — B는 못 봄
        TransactionHistoryItemResponse ownerView = historyService.historyFor(created.id()).get(0);
        assertThat(ownerView.after().get("targetAccountId").asLong()).isEqualTo(accB);
        assertThat(ownerView.after().get("targetAccountName").isNull()).isTrue();

        actAs(writer); // 작성자이자 B의 소유자 — 이름이 그대로 보임
        TransactionHistoryItemResponse writerView = historyService.historyFor(created.id()).get(0);
        assertThat(writerView.after().get("targetAccountName").asString()).isEqualTo("계좌");
    }

    // ---- UX-7(architecture/37 §1.3-2): 변경 내역 목록에도 before/after가 있고 같은 계좌 이름 가림을 거친다 ----

    @Test
    void 변경내역목록의_UPDATE_행에_before_after가_있다() {
        Long acc = account(owner);
        grant(acc, writer, true, false, null);
        actAs(writer);
        TransactionResponse created = transactionService.create(req(acc, new BigDecimal("1000")));

        actAs(owner);
        transactionService.update(created.id(), req(acc, new BigDecimal("1500"), created.occurredAt(), null));

        actAs(writer);
        LedgerHistoryResponse row = historyService.historyList(null, null).stream()
                .filter(r -> r.transactionId().equals(created.id()) && r.action().equals("UPDATE"))
                .findFirst().orElseThrow();
        assertThat(row.before()).isNotNull();
        assertThat(row.after()).isNotNull();
        assertThat(row.before().get("amount").asLong()).isEqualTo(1000L);
        assertThat(row.after().get("amount").asLong()).isEqualTo(1500L);
    }

    @Test
    void 변경내역목록도_단건이력과_같은_계좌이름가림을_거친다() {
        Long accA = accountRepository.saveAndFlush(
                new Account(familyId, "공용계좌", AssetType.BANK, AccountOwnerType.FAMILY, null, Visibility.PRIVATE)).getId();
        Long accB = account(writer); // 아빠 개인 계좌 B(엄마는 못 봄)

        actAs(writer);
        TransactionResponse created = transactionService.create(new TransactionRequest(
                TransactionType.TRANSFER, new BigDecimal("3000"), "KRW", accA, accB, null, null,
                Visibility.PRIVATE, Instant.now(), null, null, TransactionSource.MANUAL, null, null));
        transactionService.update(created.id(), new TransactionRequest(
                TransactionType.TRANSFER, new BigDecimal("3500"), "KRW", accA, accB, null, null,
                Visibility.PRIVATE, created.occurredAt(), null, null, TransactionSource.MANUAL, null, null));

        actAs(owner); // A(공용)의 부모 — OWNER. B는 못 봄
        LedgerHistoryResponse row = historyService.historyList(null, null).stream()
                .filter(r -> r.transactionId().equals(created.id()) && r.action().equals("UPDATE"))
                .findFirst().orElseThrow();
        assertThat(row.after().get("targetAccountId").asLong()).isEqualTo(accB);
        assertThat(row.after().get("targetAccountName").isNull()).isTrue();
    }

    // ---- 8. 변경 내역 목록: 남이 한 변경 + 내 삭제(30일 안)가 나온다. 실행취소(60초 안)는 빠진다 ----

    @Test
    void 변경내역목록은_남의변경과_내_삭제를_보여주고_실행취소는_뺀다() {
        Long acc = account(owner);
        grant(acc, writer, true, false, null);
        actAs(writer);
        TransactionResponse editedByOwner = transactionService.create(req(acc, new BigDecimal("1000")));

        actAs(owner);
        transactionService.update(editedByOwner.id(), req(acc, new BigDecimal("1100"), editedByOwner.occurredAt(), null));

        actAs(writer);
        TransactionResponse oldDeleted = transactionService.create(req(acc, new BigDecimal("2000")));
        backdateCreatedAt(oldDeleted.id(), Instant.now().minusSeconds(120));
        transactionService.delete(oldDeleted.id());

        TransactionResponse freshDeleted = transactionService.create(req(acc, new BigDecimal("3000")));
        transactionService.delete(freshDeleted.id()); // 60초 안 자기 삭제 — 실행취소

        actAs(writer);
        List<LedgerHistoryResponse> list = historyService.historyList(null, null);
        assertThat(list).anyMatch(r -> r.transactionId().equals(editedByOwner.id()) && r.action().equals("UPDATE"));
        assertThat(list).anyMatch(r -> r.transactionId().equals(oldDeleted.id()) && r.action().equals("DELETE"));
        assertThat(list).noneMatch(r -> r.transactionId().equals(freshDeleted.id()));

        // 리뷰어 CONCERN — 작성자 본인이 아닌 "계좌 소유자"가 목록을 볼 때도 같은 실행취소는 빠져야 한다.
        actAs(owner);
        List<LedgerHistoryResponse> ownerList = historyService.historyList(null, null);
        assertThat(ownerList).noneMatch(r -> r.transactionId().equals(freshDeleted.id()));
    }

    // ---- 9. 텔레그램 경로 생성 → 이력 CREATE, changed_via = HERMES ----

    @Test
    void 텔레그램_경로_생성은_changedVia가_HERMES다() {
        // (C-4) 에이전트 경로(AgentApiService) 자체는 integration/agent/** 가 책임지는 단위 테스트의
        // 영역이다 — 여기서는 그 경로가 강제하는 source=TELEGRAM 값만 그대로 재현해, 이 값이 history의
        // changed_via=HERMES로 이어지는지(TransactionService 자신의 로직)를 검증한다.
        Long acc = account(owner);
        actAs(owner);
        TransactionRequest telegramSourced = new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("900"), "KRW",
                acc, null, null, null, Visibility.PRIVATE, Instant.now(), null, null, TransactionSource.TELEGRAM, null, null);
        TransactionResponse created = transactionService.create(telegramSourced);

        List<TransactionHistory> h = historyRepository.findByFamilyIdAndTransactionIdOrderByChangedAtAsc(familyId, created.id());
        assertThat(h).hasSize(1);
        assertThat(h.get(0).getAction()).isEqualTo(HistoryAction.CREATE);
        assertThat(h.get(0).getChangedVia()).isEqualTo(ChangedVia.HERMES);
    }
}
