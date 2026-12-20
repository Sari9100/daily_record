package com.familyos.notification;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.NotFoundException;
import com.familyos.ledger.dto.GrantRequest;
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
import com.familyos.ledger.service.AccountGrantService;
import com.familyos.ledger.service.TransactionService;
import com.familyos.notification.dto.NotificationResponse;
import com.familyos.notification.entity.Notification;
import com.familyos.notification.entity.NotificationType;
import com.familyos.notification.repository.NotificationRepository;
import com.familyos.notification.service.NotificationService;
import com.familyos.person.entity.DetailLevel;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.entity.PersonSetting;
import com.familyos.person.entity.UserAccount;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.FamilyRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.person.repository.PersonSettingRepository;
import com.familyos.person.repository.UserAccountRepository;
import com.familyos.support.AbstractIntegrationTest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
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
 * S5(architecture/35) §1.4 통합 테스트(1~7, 9 — 8은 {@link NotificationListenerFailureIntegrationTest}).
 *
 * <p><b>의도적으로 클래스 레벨 {@code @Transactional} 을 쓰지 않는다</b> — 다른 통합테스트(예:
 * {@code LedgerLimitIntegrationTest})와 달리, 여기서는 {@code NotificationListener} 가
 * {@code AFTER_COMMIT} 에서만 실행되므로(N3), 테스트 메서드가 트랜잭션으로 감싸져 롤백되면 커밋 자체가
 * 일어나지 않아 리스너가 전혀 돌지 않는다. 대신 각 테스트가 새 Family 를 만들어 서로 격리한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class NotificationIntegrationTest extends AbstractIntegrationTest {

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired AccountGrantRepository grantRepository;
    @Autowired UserAccountRepository userAccountRepository;
    @Autowired PersonSettingRepository settingRepository;
    @Autowired TransactionService transactionService;
    @Autowired AccountGrantService accountGrantService;
    @Autowired NotificationService notificationService;
    @Autowired NotificationRepository notificationRepository;
    @Autowired PlatformTransactionManager txManager;

    @PersistenceContext
    EntityManager em;

    private Long familyId;
    private Long owner;  // 계좌 소유자(부모)
    private Long writer; // grantee(부모)

    @BeforeEach
    void setUpFamily() {
        familyId = familyRepository.saveAndFlush(new Family("S5가족")).getId();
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

    private Long account(Long ownerPersonId) {
        return accountRepository.saveAndFlush(
                new Account(familyId, "신한카드", AssetType.BANK, AccountOwnerType.PERSON, ownerPersonId, Visibility.PRIVATE)).getId();
    }

    private void grant(Long accountId, Long granteePersonId, boolean canSpend, Long monthlyLimit) {
        grantRepository.saveAndFlush(new AccountGrant(familyId, accountId, granteePersonId, canSpend, false, monthlyLimit));
    }

    private void actAs(Long personId) {
        FamilyContext.set(new AuthUser(personId, 1L, familyId, FamilyRole.PARENT));
    }

    private TransactionRequest expenseReq(Long accountId, BigDecimal amount) {
        return new TransactionRequest(TransactionType.EXPENSE, amount, "KRW", accountId, null, null, null,
                Visibility.PRIVATE, Instant.now(), null, null, TransactionSource.MANUAL, null, null);
    }

    /** [테스트 전용, §1.4-1 힌트] visible_after 를 과거로 당겨 "이미 보이는" 상태로 만든다. */
    private void makeVisibleNow(Long notificationId) {
        new TransactionTemplate(txManager).executeWithoutResult(status ->
                em.createNativeQuery("update notification set visible_after = :t where id = :id")
                        .setParameter("t", Timestamp.from(Instant.now().minusSeconds(1)))
                        .setParameter("id", notificationId)
                        .executeUpdate());
        em.clear();
    }

    private List<Notification> notificationsFor(Long personId) {
        return notificationRepository.findByFamilyIdAndRecipientPersonId(familyId, personId);
    }

    // ---- 1. 공유 계좌 지출 → 소유자 알림, 10초 전엔 안 보인다 ----

    @Test
    void 공유계좌_지출시_소유자에게_알림이_생기고_10초_전에는_안_보인다() {
        Long acc = account(owner);
        grant(acc, writer, true, null);
        actAs(writer);

        TransactionResponse tx = transactionService.create(expenseReq(acc, new BigDecimal("4500")));

        List<Notification> all = notificationsFor(owner);
        assertThat(all).hasSize(1);
        Notification n = all.get(0);
        assertThat(n.getType()).isEqualTo(NotificationType.SHARED_ACCOUNT_SPEND);
        assertThat(n.getTransactionId()).isEqualTo(tx.id());

        actAs(owner);
        assertThat(notificationService.list(false, null, null)).isEmpty(); // 10초 전
        assertThat(notificationService.unreadCount()).isZero();

        makeVisibleNow(n.getId());
        List<NotificationResponse> visible = notificationService.list(false, null, null);
        assertThat(visible).hasSize(1);
        assertThat(visible.get(0).message()).contains("4,500원 썼어요");
        assertThat(notificationService.unreadCount()).isEqualTo(1);
    }

    // ---- 2. 설정 off / 하한 미만 → 0건 ----

    @Test
    void 소유자_설정이_꺼져있거나_금액이_하한_미만이면_알림이_없다() {
        Long acc = account(owner);
        grant(acc, writer, true, null);

        PersonSetting setting = settingRepository.findByPersonId(owner).orElseGet(() -> new PersonSetting(owner, DetailLevel.FULL));
        setting.changeNotificationSettings(false, null, null, null);
        settingRepository.saveAndFlush(setting);

        actAs(writer);
        transactionService.create(expenseReq(acc, new BigDecimal("5000")));
        assertThat(notificationsFor(owner)).isEmpty();

        actAs(owner);
        setting.changeNotificationSettings(true, 10_000L, null, null);
        settingRepository.saveAndFlush(setting);

        actAs(writer);
        transactionService.create(expenseReq(acc, new BigDecimal("5000"))); // 하한 미만
        assertThat(notificationsFor(owner)).isEmpty();

        transactionService.create(expenseReq(acc, new BigDecimal("15000"))); // 하한 이상 — 생긴다
        assertThat(notificationsFor(owner)).hasSize(1);
    }

    // ---- 3. 마스킹 거래(받는 사람 기준) → 0건 ----

    @Test
    void 받는사람에게_마스킹된_거래는_알림이_없다() {
        // can_view_all 공유를 받은 "제3의 부모"에게는, 작성자(부모)의 PRIVATE·visible_to_grantees=0
        // 거래가 마스킹 행으로 보인다(LedgerAccessFragments.txMaskedCond) — N5(c)/N6 가 재사용하는
        // findVisibleRow 의 마스킹 판정을 그 수신자 시점으로 직접 검증한다(현재 가계부 규칙상 "계좌
        // 소유자 본인"은 R2로 항상 자기 계좌 거래를 보므로, 이 분기는 소유자가 아닌 can_view_all
        // 수신자에게만 실제로 일어난다 — §21-2 임의 결정 참고).
        Long thirdParent = personRepository.saveAndFlush(new Person("이모", null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(thirdParent).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        activate(thirdParent);

        Long acc = account(owner);
        grant(acc, writer, true, null);
        grantRepository.saveAndFlush(new AccountGrant(familyId, acc, thirdParent, false, true, null)); // can_view_all

        actAs(writer);
        TransactionResponse tx = transactionService.create(expenseReq(acc, new BigDecimal("4500"))); // visibleToGrantees 기본 false

        Transaction loadedTx = em.find(Transaction.class, tx.id());
        Account loadedAccount = em.find(Account.class, acc);

        notificationService.sharedSpend(familyId, thirdParent, writer, loadedTx, loadedAccount);

        assertThat(notificationsFor(thirdParent)).isEmpty();
    }

    // ---- 4. 한도 80%→NEAR(dedupe), 한번에 100%→EXCEEDED만 ----

    private List<Notification> limitNotifsFor(Long personId, Long accountId) {
        return notificationsFor(personId).stream()
                .filter(n -> accountId.equals(n.getAccountId())
                        && (n.getType() == NotificationType.LIMIT_NEAR || n.getType() == NotificationType.LIMIT_EXCEEDED))
                .toList();
    }

    @Test
    void 한도80퍼센트는_NEAR_dedupe되고_한번에_100퍼센트초과는_EXCEEDED만() {
        Long acc = account(owner);
        grant(acc, writer, true, 100_000L);
        actAs(writer);

        // 85% → NEAR(이 계좌는 공유 계좌이기도 하므로 SHARED_ACCOUNT_SPEND 도 같이 생긴다 — 한도 알림만 센다).
        transactionService.create(expenseReq(acc, new BigDecimal("85000")));
        List<Notification> after1 = limitNotifsFor(owner, acc);
        assertThat(after1).hasSize(1);
        assertThat(after1.get(0).getType()).isEqualTo(NotificationType.LIMIT_NEAR);

        transactionService.create(expenseReq(acc, new BigDecimal("1000"))); // 86% — 같은 달, 한도 알림 추가 0건(dedupe)
        assertThat(limitNotifsFor(owner, acc)).hasSize(1);

        Long acc2 = account(owner);
        grant(acc2, writer, true, 100_000L);
        transactionService.create(expenseReq(acc2, new BigDecimal("120000"))); // 한 번에 120% — EXCEEDED만
        List<Notification> acc2Notifs = limitNotifsFor(owner, acc2);
        assertThat(acc2Notifs).hasSize(1);
        assertThat(acc2Notifs.get(0).getType()).isEqualTo(NotificationType.LIMIT_EXCEEDED);
    }

    // ---- 5. 보이기 전 삭제 → 취소 + dedupe 해제 ----

    @Test
    void 보이기전_삭제하면_취소되고_dedupe가_풀려_다시_도달하면_새_알림이_생긴다() {
        Long acc = account(owner);
        grant(acc, writer, true, 100_000L);
        actAs(writer);

        // 85% → 이 계좌는 공유 계좌이기도 하므로 SHARED_ACCOUNT_SPEND + LIMIT_NEAR 둘 다 생긴다(둘 다 visible_after=+10초).
        TransactionResponse tx1 = transactionService.create(expenseReq(acc, new BigDecimal("85000")));
        List<Notification> afterCreate = notificationsFor(owner);
        assertThat(afterCreate).hasSize(2);
        List<Long> firstIds = afterCreate.stream().map(Notification::getId).toList();

        transactionService.delete(tx1.id()); // 둘 다 아직 안 보임(10초 전) → 둘 다 취소 + dedupe 해제
        em.clear();
        assertThat(notificationsFor(owner)).isEmpty(); // soft-delete 되어 @SQLRestriction 이 거른다

        TransactionResponse tx2 = transactionService.create(expenseReq(acc, new BigDecimal("85000"))); // 다시 도달
        List<Notification> afterSecond = notificationsFor(owner);
        assertThat(afterSecond).hasSize(2);
        assertThat(afterSecond).extracting(Notification::getId).doesNotContainAnyElementsOf(firstIds);
        assertThat(afterSecond).allMatch(n -> tx2.id().equals(n.getTransactionId()));
    }

    // ---- 6. grant 추가·변경·해제 → grantee 알림, 같은 값 재-PUT은 0건 ----

    @Test
    void grant_추가_변경_해제는_grantee에게_알림이_생기고_같은값_재PUT은_0건() {
        Long acc = account(owner);
        actAs(owner);

        accountGrantService.put(acc, writer, new GrantRequest(true, false, null)); // ADDED
        List<Notification> after1 = notificationsFor(writer);
        assertThat(after1).hasSize(1);
        assertThat(after1.get(0).getType()).isEqualTo(NotificationType.GRANT_CHANGED);

        accountGrantService.put(acc, writer, new GrantRequest(true, false, null)); // 같은 값 재-PUT
        assertThat(notificationsFor(writer)).hasSize(1); // 추가 0건

        accountGrantService.put(acc, writer, new GrantRequest(true, true, 50_000L)); // CHANGED
        assertThat(notificationsFor(writer)).hasSize(2);

        accountGrantService.delete(acc, writer); // REMOVED
        assertThat(notificationsFor(writer)).hasSize(3);
    }

    // ---- 7. 남의 알림 404, read-all은 본인 것만 ----

    @Test
    void 남의_알림_읽기는_404이고_모두읽음은_본인_것만_대상이다() {
        Long acc = account(owner);
        grant(acc, writer, true, null);
        actAs(writer);
        transactionService.create(expenseReq(acc, new BigDecimal("4500")));

        List<Notification> ownerNotifs = notificationsFor(owner);
        assertThat(ownerNotifs).hasSize(1);
        Long notifId = ownerNotifs.get(0).getId();
        makeVisibleNow(notifId);

        actAs(writer); // 본인 것이 아님
        assertThatThrownBy(() -> notificationService.markRead(notifId)).isInstanceOf(NotFoundException.class);

        actAs(owner);
        NotificationResponse read = notificationService.markRead(notifId);
        assertThat(read.read()).isTrue();

        // writer 에게도 별개 알림을 하나 만든다(즉시 보임, GRANT_CHANGED).
        Long acc2 = account(owner);
        accountGrantService.put(acc2, writer, new GrantRequest(true, false, null));

        actAs(owner);
        notificationService.markAllRead();
        assertThat(notificationService.unreadCount()).isZero();

        actAs(writer);
        assertThat(notificationService.unreadCount()).isEqualTo(1); // owner 의 read-all 에 영향받지 않음
    }

    // ---- 9. 텔레그램 경로도 1과 같은 결과 ----

    @Test
    void 텔레그램_경로로_생성해도_공유계좌_지출_알림이_생긴다() {
        // (C-4) 에이전트 경로(AgentApiService) 자체는 integration/agent/** 의 단위 테스트가 책임진다 —
        // 여기서는 그 경로가 강제하는 source=TELEGRAM 값만 재현해 downstream(공유계좌 지출 알림)이
        // 정상 동작하는지만 본다.
        Long acc = account(owner);
        grant(acc, writer, true, null);
        actAs(writer);
        TransactionRequest telegramSourced = new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("4500"), "KRW",
                acc, null, null, null, Visibility.PRIVATE, Instant.now(), null, null, TransactionSource.TELEGRAM, null, null);
        transactionService.create(telegramSourced);

        List<Notification> ownerNotifs = notificationsFor(owner);
        assertThat(ownerNotifs).hasSize(1);
        assertThat(ownerNotifs.get(0).getType()).isEqualTo(NotificationType.SHARED_ACCOUNT_SPEND);
    }

    // ---- 10~12. UX-7(architecture/37 §1.3) 알림 응답 3필드(actorPersonId·actorName·detail) ----

    @Test
    void 공유계좌_지출_알림의_actorPersonId는_쓴사람이고_detail은_메모다() {
        Long acc = account(owner);
        grant(acc, writer, true, null);
        actAs(writer);
        TransactionRequest req = new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("4500"), "KRW",
                acc, null, null, null, Visibility.PRIVATE, Instant.now(), "커피", null, TransactionSource.MANUAL, null, null);
        transactionService.create(req);

        List<Notification> all = notificationsFor(owner);
        assertThat(all).hasSize(1);
        makeVisibleNow(all.get(0).getId());

        actAs(owner);
        NotificationResponse n = notificationService.list(false, null, null).get(0);
        assertThat(n.actorPersonId()).isEqualTo(writer);
        assertThat(n.actorName()).isEqualTo("아빠");
        assertThat(n.detail()).isEqualTo("커피");
    }

    @Test
    void 한도80퍼센트_알림은_문장에_금액이_없고_detail에_사용액과_한도가_있다() {
        Long acc = account(owner);
        grant(acc, writer, true, 100_000L);
        actAs(writer);
        transactionService.create(expenseReq(acc, new BigDecimal("85000")));

        List<Notification> limitNotifs = limitNotifsFor(owner, acc);
        assertThat(limitNotifs).hasSize(1);
        makeVisibleNow(limitNotifs.get(0).getId());

        actAs(owner);
        NotificationResponse n = notificationService.list(false, null, null).stream()
                .filter(r -> "LIMIT_NEAR".equals(r.type())).findFirst().orElseThrow();
        assertThat(n.message()).doesNotContain("/").doesNotContain("85,000").doesNotContain("100,000");
        assertThat(n.detail()).isEqualTo("85,000 / 100,000원");
        assertThat(n.actorPersonId()).isEqualTo(writer);
    }

    @Test
    void 소유자_금액수정_알림은_메시지에_거래의가_없고_detail에_전후_금액이_있다() {
        Long acc = account(owner);
        grant(acc, writer, true, null);
        actAs(writer);
        TransactionResponse created = transactionService.create(expenseReq(acc, new BigDecimal("1000")));

        actAs(owner);
        transactionService.update(created.id(), new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("1500"), "KRW",
                acc, null, null, null, Visibility.PRIVATE, created.occurredAt(), null, null, TransactionSource.MANUAL, null, null));

        actAs(writer);
        NotificationResponse n = notificationService.list(false, null, null).stream()
                .filter(r -> "TX_EDITED_BY_OWNER".equals(r.type())).findFirst().orElseThrow();
        assertThat(n.message()).doesNotContain("거래의");
        assertThat(n.detail()).isEqualTo("1,000 → 1,500원");
        assertThat(n.actorPersonId()).isEqualTo(owner);
    }
}
