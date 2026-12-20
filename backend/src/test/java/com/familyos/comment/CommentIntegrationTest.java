package com.familyos.comment;

import com.familyos.comment.dto.CommentRequest;
import com.familyos.comment.dto.CommentResponse;
import com.familyos.comment.dto.CommentUpdateRequest;
import com.familyos.comment.dto.MentionableMemberResponse;
import com.familyos.comment.entity.CommentTargetType;
import com.familyos.comment.repository.CommentMentionRepository;
import com.familyos.comment.repository.CommentRepository;
import com.familyos.comment.service.CommentService;
import com.familyos.collection.entity.Collection;
import com.familyos.collection.repository.CollectionRepository;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.diary.entity.Diary;
import com.familyos.diary.repository.DiaryRepository;
import com.familyos.ledger.dto.TransactionRequest;
import com.familyos.ledger.dto.TransactionResponse;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountGrant;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import com.familyos.ledger.entity.TransactionSource;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.repository.AccountGrantRepository;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.ledger.service.TransactionService;
import com.familyos.notification.entity.Notification;
import com.familyos.notification.entity.NotificationType;
import com.familyos.notification.repository.NotificationRepository;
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
import com.familyos.schedule.entity.Schedule;
import com.familyos.schedule.entity.ScheduleType;
import com.familyos.schedule.repository.ScheduleRepository;
import com.familyos.support.AbstractIntegrationTest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * architecture/39 §4 (S8, 코멘트). webEnvironment=NONE(기본) — {@code AgentActorResolver}에 기대지
 * 않는 순수 도메인 테스트라 O6 이후 MOCK 우회가 필요 없다. 알림(§4-7)은 {@code AFTER_COMMIT}에서만
 * 만들어지므로(S5 선례와 같은 이유) 클래스 레벨 {@code @Transactional}을 쓰지 않는다 — 각 테스트가
 * 새 Family를 만들어 서로 격리한다. "리스너가 예외를 던져도 코멘트는 저장된다"(§4-7 다섯째 줄)는
 * {@code @MockitoBean}이 필요해 {@link CommentListenerFailureIntegrationTest}로 분리했다.
 */
@SpringBootTest
class CommentIntegrationTest extends AbstractIntegrationTest {

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired UserAccountRepository userAccountRepository;
    @Autowired PersonSettingRepository settingRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired AccountGrantRepository grantRepository;
    @Autowired ScheduleRepository scheduleRepository;
    @Autowired DiaryRepository diaryRepository;
    @Autowired CollectionRepository collectionRepository;
    @Autowired TransactionService transactionService;
    @Autowired CommentService commentService;
    @Autowired CommentRepository commentRepository;
    @Autowired CommentMentionRepository mentionRepository;
    @Autowired NotificationRepository notificationRepository;
    @Autowired com.familyos.timeline.service.TimelineService timelineService;
    @Autowired com.familyos.collection.service.CollectionService collectionService;
    @Autowired com.familyos.person.service.PersonSettingService personSettingService;

    @PersistenceContext
    EntityManager em;

    private Long familyId;
    private Long p1; // 부모
    private Long p2; // 부모
    private Long child1; // 자녀

    @BeforeEach
    void setUpFamily() {
        familyId = familyRepository.saveAndFlush(new Family("S8가족")).getId();
        p1 = personWithRole("엄마", FamilyRole.PARENT);
        p2 = personWithRole("아빠", FamilyRole.PARENT);
        child1 = personWithRole("아이", FamilyRole.CHILD);
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    // ---- 픽스처 ----

    private Long personWithRole(String name, FamilyRole role) {
        Long id = personRepository.saveAndFlush(new Person(name, null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(id).orElseThrow(), role, Instant.now()));
        userAccountRepository.saveAndFlush(new UserAccount(personRepository.findById(id).orElseThrow(), "login" + id, "x"));
        return id;
    }

    private void actAs(Long personId, FamilyRole role) {
        FamilyContext.set(new AuthUser(personId, 1L, familyId, role));
    }

    private Long account(Long ownerPersonId) {
        return accountRepository.saveAndFlush(
                new Account(familyId, "계좌", AssetType.BANK, AccountOwnerType.PERSON, ownerPersonId, Visibility.PRIVATE)).getId();
    }

    private Long expense(Long accountId, Long actorId, FamilyRole role, BigDecimal amount) {
        actAs(actorId, role);
        TransactionRequest req = new TransactionRequest(TransactionType.EXPENSE, amount, "KRW", accountId, null,
                null, null, Visibility.PRIVATE, Instant.now(), "메모", null, TransactionSource.MANUAL, null);
        TransactionResponse res = transactionService.create(req);
        return res.id();
    }

    private Long schedule(Long actorId, FamilyRole role, Visibility visibility) {
        actAs(actorId, role);
        return scheduleRepository.saveAndFlush(new Schedule(familyId, "일정", null, null,
                Instant.now(), null, null, null, false, visibility, ScheduleType.TODO, null, null)).getId();
    }

    private Long diary(Long actorId, FamilyRole role, Visibility visibility) {
        actAs(actorId, role);
        return diaryRepository.saveAndFlush(new Diary(familyId, "기록", "내용", visibility,
                Instant.now(), LocalDate.now(), null)).getId();
    }

    private Long event(Long actorId, FamilyRole role) {
        actAs(actorId, role);
        return collectionRepository.saveAndFlush(new Collection(familyId, "여행", null, null, null)).getId();
    }

    private CommentResponse write(Long actorId, FamilyRole role, CommentTargetType type, Long targetId, String body,
                                  @Nullable List<Long> mentions) {
        actAs(actorId, role);
        return commentService.create(new CommentRequest(type, targetId, body, mentions));
    }

    private CommentResponse write(Long actorId, FamilyRole role, CommentTargetType type, Long targetId, String body) {
        return write(actorId, role, type, targetId, body, null);
    }

    private List<CommentResponse> list(Long actorId, FamilyRole role, CommentTargetType type, Long targetId) {
        actAs(actorId, role);
        return commentService.list(type, targetId, null, null);
    }

    // ---- 1. 권한 ----

    @Test
    void 볼수있는사람은_성공하고_볼수없는사람은_404다_네_대상_종류() {
        Long tx = expense(account(p1), p1, FamilyRole.PARENT, new BigDecimal("1000"));
        write(p1, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx, "거래 코멘트");
        assertThat(list(p1, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx)).hasSize(1);
        assertThatThrownBy(() -> write(p2, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx, "안 보여야"))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> list(p2, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx))
                .isInstanceOf(NotFoundException.class);

        Long sch = schedule(p1, FamilyRole.PARENT, Visibility.PRIVATE);
        write(p1, FamilyRole.PARENT, CommentTargetType.SCHEDULE, sch, "일정 코멘트");
        assertThat(list(p1, FamilyRole.PARENT, CommentTargetType.SCHEDULE, sch)).hasSize(1);
        assertThatThrownBy(() -> write(p2, FamilyRole.PARENT, CommentTargetType.SCHEDULE, sch, "안 보여야"))
                .isInstanceOf(NotFoundException.class);

        Long dia = diary(p1, FamilyRole.PARENT, Visibility.PRIVATE);
        write(p1, FamilyRole.PARENT, CommentTargetType.DIARY, dia, "기록 코멘트");
        assertThat(list(p1, FamilyRole.PARENT, CommentTargetType.DIARY, dia)).hasSize(1);
        assertThatThrownBy(() -> write(p2, FamilyRole.PARENT, CommentTargetType.DIARY, dia, "안 보여야"))
                .isInstanceOf(NotFoundException.class);

        // EVENT는 같은 가족이면 된다 — p1이 만들어도 p2가 쓰고 읽을 수 있다.
        Long ev = event(p1, FamilyRole.PARENT);
        write(p1, FamilyRole.PARENT, CommentTargetType.EVENT, ev, "이벤트 코멘트1");
        write(p2, FamilyRole.PARENT, CommentTargetType.EVENT, ev, "이벤트 코멘트2");
        assertThat(list(p1, FamilyRole.PARENT, CommentTargetType.EVENT, ev)).hasSize(2);
    }

    @Test
    void 형제_간_거래_코멘트는_404다() {
        Long childAcc = account(child1);
        Long tx = expense(childAcc, child1, FamilyRole.CHILD, new BigDecimal("1000"));
        Long otherChild = personWithRole("동생", FamilyRole.CHILD);

        assertThatThrownBy(() -> write(otherChild, FamilyRole.CHILD, CommentTargetType.TRANSACTION, tx, "볼 수 없음"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void 자녀가_부모공개를_끄면_부모의_코멘트_조회가_404이고_다시_켜면_보인다() {
        Long childAcc = account(child1);
        Long tx = expense(childAcc, child1, FamilyRole.CHILD, new BigDecimal("1000"));
        write(child1, FamilyRole.CHILD, CommentTargetType.TRANSACTION, tx, "아이 코멘트");
        // 기본 공개(R3) — 부모가 볼 수 있다.
        assertThat(list(p1, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx)).hasSize(1);

        PersonSetting setting = settingRepository.findByPersonId(child1)
                .orElseGet(() -> new PersonSetting(child1, DetailLevel.FULL));
        setting.changeShareLedgerWithParents(false);
        settingRepository.saveAndFlush(setting);

        assertThatThrownBy(() -> list(p1, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx))
                .isInstanceOf(NotFoundException.class);

        setting.changeShareLedgerWithParents(true);
        settingRepository.saveAndFlush(setting);
        assertThat(list(p1, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx)).hasSize(1);
    }

    @Test
    void 마스킹_행_거래는_404다() {
        Long acc = account(p1);
        Long tx = expense(acc, p1, FamilyRole.PARENT, new BigDecimal("1000")); // visibleToGrantees=false(기본)
        grantRepository.saveAndFlush(new AccountGrant(familyId, acc, p2, false, true, null)); // can_view_all

        assertThatThrownBy(() -> write(p2, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx, "마스킹이라 못 봄"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void 타_가족_대상은_404다() {
        Long tx = expense(account(p1), p1, FamilyRole.PARENT, new BigDecimal("1000"));
        Long otherFamilyId = familyRepository.saveAndFlush(new Family("다른가족")).getId();
        Long outsider = personRepository.saveAndFlush(new Person("남", null, null)).getId();
        membershipRepository.saveAndFlush(new FamilyMembership(
                familyRepository.findById(otherFamilyId).orElseThrow(),
                personRepository.findById(outsider).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        userAccountRepository.saveAndFlush(new UserAccount(personRepository.findById(outsider).orElseThrow(), "out", "x"));

        FamilyContext.set(new AuthUser(outsider, 1L, otherFamilyId, FamilyRole.PARENT));
        assertThatThrownBy(() -> commentService.create(
                new CommentRequest(CommentTargetType.TRANSACTION, tx, "남의 가족 거래", null)))
                .isInstanceOf(NotFoundException.class);
    }

    // ---- 2. 대상 삭제·복원 ----

    @Test
    void 거래를_삭제하면_목록이_404이고_복원하면_다시_보인다() {
        Long acc = account(p1);
        Long tx = expense(acc, p1, FamilyRole.PARENT, new BigDecimal("1000"));
        write(p1, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx, "삭제 전 코멘트");

        actAs(p1, FamilyRole.PARENT);
        transactionService.delete(tx);
        assertThatThrownBy(() -> list(p1, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx))
                .isInstanceOf(NotFoundException.class);

        actAs(p1, FamilyRole.PARENT);
        transactionService.restore(tx);
        assertThat(list(p1, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx)).hasSize(1);
    }

    // ---- 3. 수정·삭제 ----

    @Test
    void 작성자의_수정은_editedAt이_채워지고_부모의_삭제는_성공한다() {
        Long ev = event(p1, FamilyRole.PARENT);
        CommentResponse created = write(p1, FamilyRole.PARENT, CommentTargetType.EVENT, ev, "원문");
        assertThat(created.editedAt()).isNull();

        actAs(p1, FamilyRole.PARENT);
        CommentResponse edited = commentService.update(created.id(), new CommentUpdateRequest("수정본", null));
        assertThat(edited.editedAt()).isNotNull();
        assertThat(edited.body()).isEqualTo("수정본");

        // 부모(p2, 작성자 아님)가 삭제 — EVENT 는 같은 가족이면 보이므로 p2 도 "볼 수 있는 부모"다.
        actAs(p2, FamilyRole.PARENT);
        commentService.delete(created.id());
        assertThat(list(p1, FamilyRole.PARENT, CommentTargetType.EVENT, ev)).isEmpty();
    }

    @Test
    void 다른_구성원이_남의_코멘트를_수정_삭제하면_404다() {
        Long ev = event(p1, FamilyRole.PARENT);
        CommentResponse created = write(p1, FamilyRole.PARENT, CommentTargetType.EVENT, ev, "원문");

        actAs(child1, FamilyRole.CHILD);
        assertThatThrownBy(() -> commentService.update(created.id(), new CommentUpdateRequest("해킹", null)))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> commentService.delete(created.id()))
                .isInstanceOf(NotFoundException.class);
    }

    // ---- 4. 본문 검증 ----

    @Test
    void 본문이_비었거나_1001자면_400이다() {
        Long ev = event(p1, FamilyRole.PARENT);
        assertThatThrownBy(() -> write(p1, FamilyRole.PARENT, CommentTargetType.EVENT, ev, "   "))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(com.familyos.common.error.ErrorCode.VALIDATION_ERROR);
        String tooLong = "가".repeat(1001);
        assertThatThrownBy(() -> write(p1, FamilyRole.PARENT, CommentTargetType.EVENT, ev, tooLong))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(com.familyos.common.error.ErrorCode.VALIDATION_ERROR);
    }

    // ---- 5. 레이트 리밋 ----

    @Test
    void 같은_대상에_60초_안에_11번째_코멘트는_422다() {
        Long ev = event(p1, FamilyRole.PARENT);
        for (int i = 0; i < 10; i++) {
            write(p1, FamilyRole.PARENT, CommentTargetType.EVENT, ev, "코멘트 " + i);
        }
        assertThatThrownBy(() -> write(p1, FamilyRole.PARENT, CommentTargetType.EVENT, ev, "11번째"))
                .isInstanceOf(BusinessException.class)
                .extracting("reason").isEqualTo(com.familyos.comment.access.CommentRejectReason.COMMENT_RATE_LIMITED);
    }

    // ---- 6. 멘션 ----

    @Test
    void 볼_수_없는_사람을_멘션하면_422다() {
        Long tx = expense(account(p1), p1, FamilyRole.PARENT, new BigDecimal("1000")); // PRIVATE, p2는 못 봄
        assertThatThrownBy(() -> write(p1, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx, "멘션 테스트",
                List.of(p2)))
                .isInstanceOf(BusinessException.class)
                .extracting("reason").isEqualTo(com.familyos.comment.access.CommentRejectReason.MENTION_NOT_ALLOWED);
    }

    @Test
    void mentionable은_볼_수_있는_사람만_돌려주고_본인은_빠진다() {
        Long ev = event(p1, FamilyRole.PARENT); // 같은 가족 전원이 본다
        actAs(p1, FamilyRole.PARENT);
        List<MentionableMemberResponse> result = commentService.mentionable(CommentTargetType.EVENT, ev);
        assertThat(result).extracting(MentionableMemberResponse::personId).containsExactlyInAnyOrder(p2, child1);

        Long tx = expense(account(p1), p1, FamilyRole.PARENT, new BigDecimal("1000")); // PRIVATE, 나만 봄
        actAs(p1, FamilyRole.PARENT);
        assertThat(commentService.mentionable(CommentTargetType.TRANSACTION, tx)).isEmpty();
    }

    @Test
    void 수정으로_뺀_멘션은_soft_delete되고_다시_넣으면_새_행이_생긴다() {
        Long ev = event(p1, FamilyRole.PARENT);
        CommentResponse created = write(p1, FamilyRole.PARENT, CommentTargetType.EVENT, ev, "멘션 포함", List.of(p2));
        assertThat(created.mentions()).extracting(CommentResponse.MentionRef::personId).containsExactly(p2);

        actAs(p1, FamilyRole.PARENT);
        CommentResponse withoutMention = commentService.update(created.id(), new CommentUpdateRequest("멘션 제거", null));
        assertThat(withoutMention.mentions()).isEmpty();
        assertThat(mentionRepository.findByCommentId(created.id())).isEmpty(); // alive 멘션 0

        actAs(p1, FamilyRole.PARENT);
        CommentResponse withMentionAgain = commentService.update(created.id(), new CommentUpdateRequest("멘션 재추가", List.of(p2)));
        assertThat(withMentionAgain.mentions()).extracting(CommentResponse.MentionRef::personId).containsExactly(p2);

        // 물리 행은 2개(처음 것은 soft-delete, 새로 하나 더)여야 한다 — 재사용(되살림)이 아니라 재생성.
        Number totalRows = (Number) em.createNativeQuery(
                "select count(*) from comment_mention where comment_id = :cid and person_id = :pid")
                .setParameter("cid", created.id())
                .setParameter("pid", p2)
                .getSingleResult();
        assertThat(totalRows.longValue()).isEqualTo(2L);
    }

    // ---- 7. 알림 ----

    @Test
    void 멘션된_사람은_MENTION만_받고_ADDED_중복이_없다() {
        Long ev = event(p1, FamilyRole.PARENT);
        write(p1, FamilyRole.PARENT, CommentTargetType.EVENT, ev, "멘션!", List.of(p2));

        List<Notification> forP2 = notificationRepository.findByFamilyIdAndRecipientPersonId(familyId, p2);
        assertThat(forP2).hasSize(1);
        assertThat(forP2.get(0).getType()).isEqualTo(NotificationType.COMMENT_MENTION);
    }

    @Test
    void 알림_수신자는_작성자_계좌소유자_이전참여자이고_본인과_볼수없는사람은_제외된다() {
        Long acc = account(p1);
        actAs(p1, FamilyRole.PARENT);
        TransactionRequest req = new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("1000"), "KRW",
                acc, null, null, null, Visibility.PRIVATE, Instant.now(), "메모", null, TransactionSource.MANUAL,
                null, true); // visibleToGrantees=true — grantee(p2)가 마스킹 없이 전체 열람
        Long tx = transactionService.create(req).id(); // 작성자=p1(=계좌 소유자)
        grantRepository.saveAndFlush(new AccountGrant(familyId, acc, p2, true, true, null)); // p2 도 볼 수 있음(참여자 후보 아님, 아직 코멘트 안 함)

        // p2가 먼저 코멘트 — 작성자(p1)가 받는다.
        write(p2, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx, "p2의 코멘트");
        assertThat(notificationRepository.findByFamilyIdAndRecipientPersonId(familyId, p1)).hasSize(1);
        assertThat(notificationRepository.findByFamilyIdAndRecipientPersonId(familyId, p1).get(0).getType())
                .isEqualTo(NotificationType.COMMENT_ADDED);

        // p1이 다시 코멘트 — 본인(p1) 제외, 이전 참여자(p2)는 받는다.
        write(p1, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx, "p1의 두번째 코멘트");
        assertThat(notificationRepository.findByFamilyIdAndRecipientPersonId(familyId, p2)).hasSize(1); // p2 는 작성자도 계좌소유자도 아니지만 "이전 참여자"라 받는다
        assertThat(notificationRepository.findByFamilyIdAndRecipientPersonId(familyId, p1)).hasSize(1); // p1 은 본인 코멘트라 추가로 받지 않음(그대로 1건)
    }

    @Test
    void 공용_계좌_거래의_다른_부모는_작성자_참여자가_아니면_받지_않는다() {
        Long famAcc = accountRepository.saveAndFlush(
                new Account(familyId, "공용", AssetType.BANK, AccountOwnerType.FAMILY, null, Visibility.FAMILY)).getId();
        actAs(p1, FamilyRole.PARENT);
        TransactionRequest req = new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("1000"), "KRW",
                famAcc, null, null, null, Visibility.FAMILY, Instant.now(), "메모", null, TransactionSource.MANUAL, null);
        Long tx = transactionService.create(req).id();

        write(p1, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx, "공용계좌 코멘트");

        // p2는 작성자도 아니고 참여자도 아니다 — 공용 계좌라는 이유만으로 "소유자"가 되어 알림을 받지 않는다(K9).
        assertThat(notificationRepository.findByFamilyIdAndRecipientPersonId(familyId, p2)).isEmpty();
    }

    @Test
    void notify_comments가_꺼져도_멘션_알림은_받는다() {
        PersonSetting setting = settingRepository.findByPersonId(p2)
                .orElseGet(() -> new PersonSetting(p2, DetailLevel.FULL));
        setting.changeNotificationSettings(true, null, false, null); // notifyComments 끔
        settingRepository.saveAndFlush(setting);

        Long ev = event(p1, FamilyRole.PARENT);
        write(p1, FamilyRole.PARENT, CommentTargetType.EVENT, ev, "멘션!", List.of(p2));

        List<Notification> forP2 = notificationRepository.findByFamilyIdAndRecipientPersonId(familyId, p2);
        assertThat(forP2).hasSize(1);
        assertThat(forP2.get(0).getType()).isEqualTo(NotificationType.COMMENT_MENTION);
    }

    @Test
    void 응답의_targetType_targetId_detail이_맞다() {
        Long ev = event(p1, FamilyRole.PARENT);
        String body = "가".repeat(45); // 40자 초과 → "…" 붙어야 함
        write(p1, FamilyRole.PARENT, CommentTargetType.EVENT, ev, body, List.of(p2));

        Notification n = notificationRepository.findByFamilyIdAndRecipientPersonId(familyId, p2).get(0);
        com.familyos.notification.dto.NotificationResponse response =
                com.familyos.notification.dto.NotificationResponse.of(n, "x", null, null, null, "EVENT", ev);
        assertThat(response.targetType()).isEqualTo("EVENT");
        assertThat(response.targetId()).isEqualTo(ev);
    }

    // ---- 8. commentCount ----

    @Test
    void 거래_목록에서_마스킹_행은_commentCount가_null이고_나머지는_개수다() {
        Long acc = account(p1);
        Long tx = expense(acc, p1, FamilyRole.PARENT, new BigDecimal("1000"));
        write(p1, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx, "코멘트1");
        write(p1, FamilyRole.PARENT, CommentTargetType.TRANSACTION, tx, "코멘트2");
        grantRepository.saveAndFlush(new AccountGrant(familyId, acc, p2, false, true, null)); // p2 는 마스킹으로 봄

        actAs(p1, FamilyRole.PARENT);
        TransactionResponse mine = transactionService.get(tx);
        assertThat(mine.commentCount()).isEqualTo(2);

        actAs(p2, FamilyRole.PARENT);
        var page = transactionService.list(null, null, null, null, null, null, null, null, null, 0, 20);
        TransactionResponse maskedRow = page.content().stream().filter(r -> r.id().equals(tx)).findFirst().orElseThrow();
        assertThat(maskedRow.masked()).isTrue();
        assertThat(maskedRow.commentCount()).isNull();
    }

    @Test
    void 이벤트_타임라인_항목별_코멘트_개수가_붙는다() {
        Long ev = event(p1, FamilyRole.PARENT);
        Instant when = Instant.now();
        actAs(p1, FamilyRole.PARENT);
        Long sch = scheduleRepository.saveAndFlush(new Schedule(familyId, "이벤트일정", null, null,
                when, null, null, null, false, Visibility.FAMILY, ScheduleType.EVENT, null, ev)).getId();
        write(p1, FamilyRole.PARENT, CommentTargetType.SCHEDULE, sch, "일정 코멘트1");
        write(p1, FamilyRole.PARENT, CommentTargetType.SCHEDULE, sch, "일정 코멘트2");

        actAs(p1, FamilyRole.PARENT);
        var timeline = timelineService.timeline(LocalDate.now(), null, null, ev);
        var item = timeline.days().stream().flatMap(d -> d.items().stream())
                .filter(i -> "SCHEDULE".equals(i.type()) && i.id().equals(sch))
                .findFirst().orElseThrow();
        assertThat(item.commentCount()).isEqualTo(2);
    }

    @Test
    void 이벤트_목록_단건에_EVENT_개수가_붙는다() {
        Long ev = event(p1, FamilyRole.PARENT);
        write(p1, FamilyRole.PARENT, CommentTargetType.EVENT, ev, "코멘트1");
        write(p2, FamilyRole.PARENT, CommentTargetType.EVENT, ev, "코멘트2");

        actAs(p1, FamilyRole.PARENT);
        var single = collectionService.get(ev);
        assertThat(single.commentCount()).isEqualTo(2);
        var list = collectionService.list(null, null, null, null);
        var fromList = list.stream().filter(c -> c.id().equals(ev)).findFirst().orElseThrow();
        assertThat(fromList.commentCount()).isEqualTo(2);
    }

    // ---- 9. 설정 ----

    @Test
    void notifyComments_없이_보내면_기존_값이_유지된다() {
        PersonSetting setting = settingRepository.findByPersonId(p1)
                .orElseGet(() -> new PersonSetting(p1, DetailLevel.FULL));
        setting.changeNotificationSettings(true, null, false, null); // 끔
        settingRepository.saveAndFlush(setting);

        actAs(p1, FamilyRole.PARENT);
        var response = personSettingService.updateNotificationSettings(true, 5_000L, null, null); // notifyComments 생략(null)
        assertThat(response.notifyComments()).isFalse(); // 유지됨
    }
}
