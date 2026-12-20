package com.familyos.collection.service;

import com.familyos.collection.dto.CollectionCandidatesResponse;
import com.familyos.collection.dto.CollectionItemsResponse;
import com.familyos.collection.dto.CollectionRequest;
import com.familyos.collection.dto.CollectionResponse;
import com.familyos.collection.dto.CollectionStatus;
import com.familyos.collection.repository.CollectionGuestRepository;
import com.familyos.collection.repository.CollectionMemberRepository;
import com.familyos.collection.repository.CollectionRepository;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.common.audit.SoftDeleteSupport;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.diary.entity.Diary;
import com.familyos.diary.repository.DiaryRepository;
import com.familyos.diary.service.DiaryService;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountGrant;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import com.familyos.ledger.entity.SettlementStatus;
import com.familyos.ledger.entity.Transaction;
import com.familyos.ledger.entity.TransactionSource;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.repository.AccountGrantRepository;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.ledger.repository.TransactionRepository;
import com.familyos.ledger.service.TransactionStatisticsService;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.FamilyRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.photo.entity.Photo;
import com.familyos.photo.repository.PhotoRepository;
import com.familyos.schedule.entity.Schedule;
import com.familyos.schedule.entity.ScheduleType;
import com.familyos.schedule.repository.ScheduleRepository;
import com.familyos.schedule.service.ScheduleService;
import com.familyos.support.AbstractIntegrationTest;
import com.familyos.tag.entity.Tag;
import com.familyos.tag.repository.TagRepository;
import com.familyos.timeline.dto.TimelineResponse;
import com.familyos.timeline.service.TimelineService;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * R-b(architecture/30) 통합 검증. {@code GrantAccessIntegrationTest} 의 픽스처 방식을 따른다.
 * A·B(부모), 필요 시 다른 가족(otherFamily).
 */
@Transactional
// webEnvironment=MOCK — GrantAccessIntegrationTest 와 같은 이유(TelegramActorResolver 선행 결함 우회).
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class CollectionEventsIntegrationTest extends AbstractIntegrationTest {

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired AccountGrantRepository accountGrantRepository;
    @Autowired TransactionRepository transactionRepository;
    @Autowired DiaryRepository diaryRepository;
    @Autowired ScheduleRepository scheduleRepository;
    @Autowired PhotoRepository photoRepository;
    @Autowired CollectionRepository collectionRepository;
    @Autowired CollectionMemberRepository memberRepository;
    @Autowired CollectionGuestRepository guestRepository;
    @Autowired TagRepository tagRepository;
    @Autowired CollectionService collectionService;
    @Autowired CollectionItemService collectionItemService;
    @Autowired TimelineService timelineService;
    @Autowired TransactionStatisticsService statisticsService;
    @Autowired ScheduleService scheduleService;
    @Autowired DiaryService diaryService;
    @Autowired SoftDeleteSupport softDeleteSupport;

    private Long familyId;
    private Long a; // 부모A
    private Long b; // 부모B

    @BeforeEach
    void setUpFamily() {
        familyId = familyRepository.saveAndFlush(new Family("R-b가족")).getId();
        a = personRepository.saveAndFlush(new Person("부모A", null, "Asia/Seoul")).getId();
        b = personRepository.saveAndFlush(new Person("부모B", null, "Asia/Seoul")).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(a).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(b).orElseThrow(), FamilyRole.PARENT, Instant.now()));
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private void actAs(Long personId, FamilyRole role) {
        FamilyContext.set(new AuthUser(personId, 1L, familyId, role));
    }

    private Long account(AccountOwnerType ownerType, Long ownerPersonId, Visibility visibility) {
        return accountRepository.saveAndFlush(new Account(familyId, "계좌", AssetType.BANK, ownerType, ownerPersonId, visibility)).getId();
    }

    private Long expense(Long sourceAccountId, Long createdBy, BigDecimal amount, @Nullable Long collectionId, boolean visibleToGrantees) {
        FamilyContext.set(new AuthUser(createdBy, 1L, familyId, FamilyRole.PARENT));
        return transactionRepository.saveAndFlush(new Transaction(familyId, TransactionType.EXPENSE,
                amount, "KRW", sourceAccountId, null, null, null,
                Visibility.PRIVATE, SettlementStatus.NONE, Instant.now(), null, collectionId,
                TransactionSource.MANUAL, visibleToGrantees)).getId();
    }

    // ---- 1~4: memberIds/guestNames ----

    @Test
    void 생성_시_참여자와_게스트가_저장되고_중복_게스트는_합쳐진다() {
        actAs(a, FamilyRole.PARENT);
        CollectionRequest req = new CollectionRequest("여행", null, null, null, null,
                List.of(a, b), List.of(" 민수 ", "민수", "지아"));
        CollectionResponse created = collectionService.create(req);

        assertThat(created.memberIds()).containsExactlyInAnyOrder(a, b);
        assertThat(created.guestNames()).containsExactlyInAnyOrder("민수", "지아");

        CollectionResponse fetched = collectionService.get(created.id());
        assertThat(fetched.memberIds()).containsExactlyInAnyOrder(a, b);
        assertThat(fetched.guestNames()).containsExactlyInAnyOrder("민수", "지아");
    }

    @Test
    void PUT에_필드가_없으면_기존_참여자_게스트를_유지한다() {
        actAs(a, FamilyRole.PARENT);
        Long id = collectionService.create(
                new CollectionRequest("여행", null, null, null, null, List.of(a), List.of("민수"))).id();

        CollectionResponse updated = collectionService.update(id,
                new CollectionRequest("여행(수정)", null, null, null, null, null, null));

        assertThat(updated.name()).isEqualTo("여행(수정)");
        assertThat(updated.memberIds()).containsExactly(a);
        assertThat(updated.guestNames()).containsExactly("민수");
    }

    @Test
    void PUT에_빈배열이면_참여자_게스트를_비운다() {
        actAs(a, FamilyRole.PARENT);
        Long id = collectionService.create(
                new CollectionRequest("여행", null, null, null, null, List.of(a), List.of("민수"))).id();

        CollectionResponse updated = collectionService.update(id,
                new CollectionRequest("여행", null, null, null, null, List.of(), List.of()));

        assertThat(updated.memberIds()).isEmpty();
        assertThat(updated.guestNames()).isEmpty();
    }

    @Test
    void 다른_가족_personId를_참여자로_고르면_422() {
        Long otherPerson = personRepository.saveAndFlush(new Person("타가족", null, null)).getId();
        actAs(a, FamilyRole.PARENT);
        assertThatThrownBy(() -> collectionService.create(
                new CollectionRequest("여행", null, null, null, null, List.of(otherPerson), null)))
                .isInstanceOf(BusinessException.class);
    }

    // ---- 5: 목록 필터·정렬 ----

    @Test
    void 목록은_상태별로_묶이고_그룹_내에서_정렬된다() {
        actAs(a, FamilyRole.PARENT);
        Instant now = Instant.now();
        Long ongoing = create("진행중", now.minus(1, ChronoUnit.HOURS), null);
        Long upcomingNear = create("곧시작1", now.plus(5, ChronoUnit.DAYS), null);
        Long upcomingFar = create("곧시작2", now.plus(10, ChronoUnit.DAYS), null);
        Long pastNear = create("최근종료", now.minus(5, ChronoUnit.DAYS), now.minus(4, ChronoUnit.DAYS));
        Long pastFar = create("오래전종료", now.minus(10, ChronoUnit.DAYS), now.minus(9, ChronoUnit.DAYS));
        Long undated1 = create("날짜없음1", null, null);
        Long undated2 = create("날짜없음2", null, null);

        List<Long> order = collectionService.list(null, null, null, null).stream().map(CollectionResponse::id).toList();

        assertThat(order).containsExactly(ongoing, upcomingNear, upcomingFar, pastNear, pastFar, undated2, undated1);

        List<CollectionResponse> upcomingOnly = collectionService.list("UPCOMING", null, null, null);
        assertThat(upcomingOnly).extracting(CollectionResponse::id).containsExactly(upcomingNear, upcomingFar);
        assertThat(upcomingOnly).extracting(CollectionResponse::status).containsOnly(CollectionStatus.UPCOMING);
    }

    @Test
    void 목록은_year_tagId_memberId로_필터링된다() {
        actAs(a, FamilyRole.PARENT);
        Tag tag = tagRepository.saveAndFlush(new Tag(familyId, "가족여행"));

        Long withTagAndYear = collectionService.create(new CollectionRequest(
                "제주", null, Instant.parse("2024-03-01T00:00:00Z"), null,
                List.of(tag.getId()), List.of(a), null)).id();
        Long withoutTag = collectionService.create(new CollectionRequest(
                "부산", null, Instant.parse("2024-05-01T00:00:00Z"), null,
                null, List.of(b), null)).id();
        Long otherYear = collectionService.create(new CollectionRequest(
                "작년", null, Instant.parse("2023-01-01T00:00:00Z"), null,
                List.of(tag.getId()), null, null)).id();

        assertThat(collectionService.list(null, 2024, null, null))
                .extracting(CollectionResponse::id).containsExactlyInAnyOrder(withTagAndYear, withoutTag);
        assertThat(collectionService.list(null, null, tag.getId(), null))
                .extracting(CollectionResponse::id).containsExactlyInAnyOrder(withTagAndYear, otherYear);
        assertThat(collectionService.list(null, null, null, a))
                .extracting(CollectionResponse::id).containsExactly(withTagAndYear);
    }

    private Long create(String name, @Nullable Instant started, @Nullable Instant ended) {
        return collectionService.create(new CollectionRequest(name, null, started, ended, null, null, null)).id();
    }

    // ---- 6: 집계는 열람 규칙을 따른다 ----

    @Test
    void 목록_집계는_남의_PRIVATE_마스킹_타인사진을_제외한다() {
        Long a1 = account(AccountOwnerType.PERSON, a, Visibility.PRIVATE);
        accountGrantRepository.saveAndFlush(new AccountGrant(familyId, a1, b, false, true, null));

        actAs(a, FamilyRole.PARENT);
        Long collectionId = create("여행", null, null);

        // 계좌 소유자 A가 쓴 PRIVATE 지출 — B(grantee, canViewAll)에게는 visibleToGrantees 로만 공개 여부가 갈린다.
        expense(a1, a, new BigDecimal("9000"), collectionId, false); // A 작성, B 에게 마스킹
        expense(a1, a, new BigDecimal("4000"), collectionId, true);  // A 작성, B 에게 공개

        actAs(a, FamilyRole.PARENT);
        Photo myPhoto = new Photo(familyId, null, "k1", "o1.jpg", "h1", null, null, null);
        myPhoto.changeCollection(collectionId);
        photoRepository.saveAndFlush(myPhoto);

        actAs(b, FamilyRole.PARENT);
        Photo othersPhoto = new Photo(familyId, null, "k2", "o2.jpg", "h2", null, null, null);
        othersPhoto.changeCollection(collectionId);
        photoRepository.saveAndFlush(othersPhoto);

        // B(grantee) 시점: 마스킹된 9000 은 빠지고 공개된 4000 만, standalone 사진은 B 본인 것만.
        actAs(b, FamilyRole.PARENT);
        CollectionResponse response = collectionService.get(collectionId);
        assertThat(response.visibleExpense()).isEqualByComparingTo(new BigDecimal("4000"));
        assertThat(response.photoCount()).isEqualTo(1); // 내(B) standalone 사진만
    }

    // ---- 7: 가져오기 후보 ----

    @Test
    void 후보는_내것만_TRANSFER제외_미연결만_보인다() {
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        Instant now = Instant.now();

        actAs(a, FamilyRole.PARENT);
        Long a1 = account(AccountOwnerType.PERSON, a, Visibility.PRIVATE);
        Long a2 = account(AccountOwnerType.PERSON, a, Visibility.PRIVATE);

        Long myExpense = expense(a1, a, new BigDecimal("1000"), null, false);
        Long myTransfer = transactionRepository.saveAndFlush(new Transaction(familyId, TransactionType.TRANSFER,
                new BigDecimal("500"), "KRW", a1, a2, null, null,
                Visibility.PRIVATE, SettlementStatus.NONE, now, null, null, TransactionSource.MANUAL, false)).getId();
        Long linkedCollectionId = create("기존", null, null);
        Long alreadyLinked = expense(a1, a, new BigDecimal("2000"), linkedCollectionId, false);
        Long othersExpense = expense(a1, b, new BigDecimal("3000"), null, false);

        actAs(a, FamilyRole.PARENT); // expense(..., b, ...) 가 ctx 를 b로 바꿔 놓았으므로 되돌린다.
        Diary myDiary = diaryRepository.saveAndFlush(new Diary(familyId, "오늘", "내용", Visibility.PRIVATE, now, today, null));
        Photo myPhoto = photoRepository.saveAndFlush(new Photo(familyId, null, "k3", "o3.jpg", "h3", now, null, null));
        CollectionCandidatesResponse candidates = collectionItemService.candidates(today.minusDays(1), today.plusDays(1));

        assertThat(candidates.transactions()).extracting(CollectionCandidatesResponse.CandidateTransaction::id)
                .containsExactly(myExpense);
        assertThat(candidates.diaries()).extracting(CollectionCandidatesResponse.CandidateDiary::id)
                .containsExactly(myDiary.getId());
        assertThat(candidates.photos()).extracting(CollectionCandidatesResponse.CandidatePhoto::id)
                .containsExactly(myPhoto.getId());
        assertThat(candidates.totals().transactionCount()).isEqualTo(1);
        assertThat(candidates.totals().transactionExpense()).isEqualByComparingTo(new BigDecimal("1000"));

        assertThatThrownBy(() -> collectionItemService.candidates(today, today.plusDays(93)))
                .isInstanceOf(BusinessException.class);
    }

    // ---- 8: 일괄 연결 ----

    @Test
    void 일괄연결은_정상이면_성공하고_남의_항목이_섞이면_예외를_던진다() {
        actAs(a, FamilyRole.PARENT);
        Long a1 = account(AccountOwnerType.PERSON, a, Visibility.PRIVATE);
        Long myTx = expense(a1, a, new BigDecimal("1000"), null, false);
        Long othersTx = expense(a1, b, new BigDecimal("2000"), null, false);
        actAs(a, FamilyRole.PARENT);
        Long collectionId = create("여행", null, null);

        CollectionItemsResponse ok = collectionItemService.linkItems(collectionId, List.of(myTx), null, null);
        assertThat(ok.transactions()).isEqualTo(1);
        Transaction updated = transactionRepository.findByIdAndFamilyId(myTx, familyId).orElseThrow();
        assertThat(updated.getCollectionId()).isEqualTo(collectionId);

        assertThatThrownBy(() -> collectionItemService.linkItems(collectionId, List.of(othersTx), null, null))
                .isInstanceOf(NotFoundException.class);
    }

    // ---- 9·10: 타임라인 ----

    @Test
    void 타임라인_collectionId는_연결된_항목만_기간없이_보여준다() {
        actAs(a, FamilyRole.PARENT);
        Long collectionId = create("여행", null, null);
        Long otherCollectionId = create("다른이벤트", null, null);

        Instant farPast = Instant.parse("2020-01-01T00:00:00Z");
        Schedule schedule = scheduleRepository.saveAndFlush(new Schedule(familyId, "일정", null, null,
                farPast, null, null, null, false, Visibility.FAMILY, ScheduleType.EVENT, null, collectionId));
        Diary diary = diaryRepository.saveAndFlush(new Diary(familyId, "기록", "내용", Visibility.FAMILY,
                farPast, LocalDate.parse("2020-01-01"), collectionId));
        Photo attachedPhoto = photoRepository.saveAndFlush(
                new Photo(familyId, diary.getId(), "k4", "o4.jpg", "h4", farPast, null, null));
        Long a1 = account(AccountOwnerType.PERSON, a, Visibility.PRIVATE);
        Long tx = expense(a1, a, new BigDecimal("1000"), collectionId, false);
        Photo standalonePhoto = new Photo(familyId, null, "k5", "o5.jpg", "h5", farPast, null, null);
        standalonePhoto.changeCollection(collectionId);
        photoRepository.saveAndFlush(standalonePhoto);

        // 다른 이벤트에 연결 — 제외되어야 함
        scheduleRepository.saveAndFlush(new Schedule(familyId, "다른일정", null, null,
                farPast, null, null, null, false, Visibility.FAMILY, ScheduleType.EVENT, null, otherCollectionId));
        // 미연결(collectionId=null) — 제외되어야 함
        scheduleRepository.saveAndFlush(new Schedule(familyId, "미연결", null, null,
                farPast, null, null, null, false, Visibility.FAMILY, ScheduleType.EVENT, null, null));
        // B가 쓴 PRIVATE, 같은 이벤트에 연결 — A 에게는 안 보여야 함
        actAs(b, FamilyRole.PARENT);
        diaryRepository.saveAndFlush(new Diary(familyId, "B의비공개", "내용", Visibility.PRIVATE,
                farPast, LocalDate.parse("2020-01-01"), collectionId));

        actAs(a, FamilyRole.PARENT);
        TimelineResponse response = timelineService.timeline(null, null, null, collectionId);
        List<Long> ids = response.days().stream().flatMap(d -> d.items().stream())
                .map(TimelineResponse.TimelineItem::id).toList();

        assertThat(ids).containsExactlyInAnyOrder(schedule.getId(), diary.getId(), tx, attachedPhoto.getId(), standalonePhoto.getId());

        // 존재하지 않는 이벤트는 404
        assertThatThrownBy(() -> timelineService.timeline(null, null, null, 999_999L))
                .isInstanceOf(NotFoundException.class);
    }

    /** [C-4 경계] 3인자 레거시 경로가 여전히 동작한다(텔레그램이 쓰는 경로, 회귀 없음). */
    @Test
    void 레거시_3인자_timeline_경로가_그대로_동작한다() {
        actAs(a, FamilyRole.PARENT);
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        TimelineResponse response = timelineService.timeline(today, null, null);
        assertThat(response).isNotNull();
    }

    // ---- 11: 날짜별 지출 ----

    @Test
    void 날짜별_지출은_basis를_따르고_마스킹을_제외하며_62일_초과는_422() {
        Long a1 = account(AccountOwnerType.PERSON, a, Visibility.PRIVATE);
        accountGrantRepository.saveAndFlush(new AccountGrant(familyId, a1, b, false, true, null));
        expense(a1, a, new BigDecimal("9000"), null, false); // visibleToGrantees=false → B 에게 마스킹

        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        actAs(a, FamilyRole.PARENT);
        List<com.familyos.ledger.dto.DayExpense> asA = statisticsService.expenseByDay(today, today, null);
        assertThat(asA).hasSize(1);
        assertThat(asA.get(0).expense()).isEqualByComparingTo(new BigDecimal("9000"));

        actAs(b, FamilyRole.PARENT);
        assertThat(statisticsService.expenseByDay(today, today, null)).isEmpty();
        assertThat(statisticsService.expenseByDay(today, today, "ACCOUNT_OWNER")).isEmpty();

        actAs(a, FamilyRole.PARENT);
        assertThatThrownBy(() -> statisticsService.expenseByDay(today.minusDays(62), today, null))
                .isInstanceOf(BusinessException.class);
    }

    // ---- 12: 단건 schedule·diary 열람 규칙 ----

    @Test
    void 단건_schedule_diary는_남의_PRIVATE면_404() {
        actAs(b, FamilyRole.PARENT);
        Schedule schedule = scheduleRepository.saveAndFlush(new Schedule(familyId, "비공개일정", null, null,
                Instant.now(), null, null, null, false, Visibility.PRIVATE, ScheduleType.EVENT, null, null));
        Diary diary = diaryRepository.saveAndFlush(new Diary(familyId, "비공개기록", "내용", Visibility.PRIVATE,
                Instant.now(), LocalDate.now(), null));

        actAs(a, FamilyRole.PARENT);
        assertThatThrownBy(() -> scheduleService.get(schedule.getId())).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> diaryService.get(diary.getId())).isInstanceOf(NotFoundException.class);

        actAs(b, FamilyRole.PARENT);
        assertThat(scheduleService.get(schedule.getId())).isNotNull();
        assertThat(diaryService.get(diary.getId())).isNotNull();
    }

    // ---- 13: 삭제 시 member·guest soft-delete ----

    @Test
    void 이벤트_삭제시_참여자와_게스트도_soft_delete된다() {
        actAs(a, FamilyRole.PARENT);
        Long id = collectionService.create(
                new CollectionRequest("여행", null, null, null, null, List.of(a, b), List.of("민수"))).id();

        collectionService.delete(id);

        assertThat(memberRepository.findByCollectionIdAndFamilyId(id, familyId)).isEmpty();
        assertThat(guestRepository.findByCollectionIdAndFamilyId(id, familyId)).isEmpty();
    }

    // ---- UX-D(architecture/51) C1~C5: 이벤트 대표 사진(coverUrl) ----

    @Test
    void 지정한_대표사진이_보이면_coverUrl은_그_사진이다_목록과_단건_모두() {
        actAs(a, FamilyRole.PARENT);
        Long collectionId = create("여행", null, null);
        Photo earlier = photoRepository.saveAndFlush(
                new Photo(familyId, null, "k-ux-d-1", "o1.jpg", "h-ux-d-1", Instant.parse("2026-01-01T00:00:00Z"), null, null));
        earlier.changeCollection(collectionId);
        photoRepository.saveAndFlush(earlier);
        Photo later = photoRepository.saveAndFlush(
                new Photo(familyId, null, "k-ux-d-2", "o2.jpg", "h-ux-d-2", Instant.parse("2026-02-01T00:00:00Z"), null, null));
        later.changeCollection(collectionId);
        photoRepository.saveAndFlush(later);

        // earlier가 기본 후보지만, later를 명시 지정하면 지정값이 우선해야 한다.
        CollectionResponse afterSet = collectionService.setCover(collectionId, later.getId());
        assertThat(afterSet.coverPhotoId()).isEqualTo(later.getId());
        assertThat(afterSet.coverUrl()).contains("/photos/" + later.getId() + "/raw");

        CollectionResponse single = collectionService.get(collectionId);
        assertThat(single.coverUrl()).contains("/photos/" + later.getId() + "/raw");

        CollectionResponse listed = collectionService.list(null, null, null, null).stream()
                .filter(c -> c.id().equals(collectionId)).findFirst().orElseThrow();
        assertThat(listed.coverUrl()).contains("/photos/" + later.getId() + "/raw");
    }

    @Test
    void 대표사진이_배우자의_비공개_기록사진이면_나는_내가_볼수있는_가장_이른_사진이다() {
        actAs(a, FamilyRole.PARENT);
        Long collectionId = create("여행", null, null);
        Photo myPhoto = photoRepository.saveAndFlush(
                new Photo(familyId, null, "k-ux-d-3", "o3.jpg", "h-ux-d-3", Instant.parse("2026-03-01T00:00:00Z"), null, null));
        myPhoto.changeCollection(collectionId);
        photoRepository.saveAndFlush(myPhoto);

        actAs(b, FamilyRole.PARENT);
        Diary privateDiary = diaryRepository.saveAndFlush(new Diary(familyId, "비공개 일기", "내용", Visibility.PRIVATE,
                Instant.parse("2026-01-01T00:00:00Z"), LocalDate.parse("2026-01-01"), collectionId));
        Photo spousePhoto = photoRepository.saveAndFlush(
                new Photo(familyId, privateDiary.getId(), "k-ux-d-4", "o4.jpg", "h-ux-d-4", Instant.parse("2026-01-01T00:00:00Z"), null, null));
        // 본인(b)은 자기 PRIVATE 기록 사진을 볼 수 있으므로 지정이 성공해야 한다.
        CollectionResponse bView = collectionService.setCover(collectionId, spousePhoto.getId());
        assertThat(bView.coverUrl()).contains("/photos/" + spousePhoto.getId() + "/raw");

        actAs(a, FamilyRole.PARENT);
        CollectionResponse aView = collectionService.get(collectionId);
        // 지정값(coverPhotoId) 자체는 그대로 보이지만(C5), a는 그 사진을 볼 수 없어 내 사진으로 대체된다.
        assertThat(aView.coverPhotoId()).isEqualTo(spousePhoto.getId());
        assertThat(aView.coverUrl()).contains("/photos/" + myPhoto.getId() + "/raw");
    }

    @Test
    void 대표없으면_가장_이른_사진이_coverUrl이다_촬영시각없는사진은_올린시각으로_비교() {
        actAs(a, FamilyRole.PARENT);
        Long collectionId = create("여행", null, null);
        // 촬영 시각이 미래로 찍힌 사진 — 올린 시각(now)이 분명히 더 이른 noTakenAt에 져야 한다.
        Photo takenInFuture = photoRepository.saveAndFlush(new Photo(familyId, null, "k-ux-d-5", "o5.jpg", "h-ux-d-5",
                Instant.now().plus(10, ChronoUnit.DAYS), null, null));
        takenInFuture.changeCollection(collectionId);
        photoRepository.saveAndFlush(takenInFuture);
        Photo noTakenAt = photoRepository.saveAndFlush(new Photo(familyId, null, "k-ux-d-6", "o6.jpg", "h-ux-d-6", null, null, null));
        noTakenAt.changeCollection(collectionId);
        photoRepository.saveAndFlush(noTakenAt);

        CollectionResponse res = collectionService.get(collectionId);
        assertThat(res.coverPhotoId()).isNull();
        assertThat(res.coverUrl()).contains("/photos/" + noTakenAt.getId() + "/raw");
    }

    @Test
    void 사진없는_이벤트는_coverUrl이_null이다() {
        actAs(a, FamilyRole.PARENT);
        Long collectionId = create("빈 이벤트", null, null);

        assertThat(collectionService.get(collectionId).coverUrl()).isNull();
    }

    @Test
    void 대표사진이_소프트삭제되면_다음_후보로_넘어간다() {
        actAs(a, FamilyRole.PARENT);
        Long collectionId = create("여행", null, null);
        Photo cover = photoRepository.saveAndFlush(
                new Photo(familyId, null, "k-ux-d-7", "o7.jpg", "h-ux-d-7", Instant.parse("2026-01-01T00:00:00Z"), null, null));
        cover.changeCollection(collectionId);
        photoRepository.saveAndFlush(cover);
        Photo next = photoRepository.saveAndFlush(
                new Photo(familyId, null, "k-ux-d-8", "o8.jpg", "h-ux-d-8", Instant.parse("2026-02-01T00:00:00Z"), null, null));
        next.changeCollection(collectionId);
        photoRepository.saveAndFlush(next);
        collectionService.setCover(collectionId, cover.getId());
        assertThat(collectionService.get(collectionId).coverUrl()).contains("/photos/" + cover.getId() + "/raw");

        softDeleteSupport.softDelete(cover, photoRepository);
        // 실제 요청이라면 트랜잭션 커밋 시점에 flush되지만, 이 테스트는 한 트랜잭션 안에서 바로 다음
        // 조회(MyBatis, Hibernate 자동 flush 감지 밖)까지 이어지므로 명시적으로 flush한다.
        photoRepository.flush();

        CollectionResponse res = collectionService.get(collectionId);
        assertThat(res.coverPhotoId()).isEqualTo(cover.getId()); // 지정값 자체는 지우지 않는다(C5)
        assertThat(res.coverUrl()).contains("/photos/" + next.getId() + "/raw"); // 다음 후보로
    }

    @Test
    void PUT_cover는_다른이벤트_볼수없음_타가족_사진을_거부하고_null이면_해제한다() {
        actAs(a, FamilyRole.PARENT);
        Long collectionId = create("여행", null, null);
        Long otherCollectionId = create("다른 여행", null, null);

        // ① 다른 이벤트의 사진
        Photo otherCollectionPhoto = photoRepository.saveAndFlush(
                new Photo(familyId, null, "k-ux-d-9", "o9.jpg", "h-ux-d-9", Instant.now(), null, null));
        otherCollectionPhoto.changeCollection(otherCollectionId);
        photoRepository.saveAndFlush(otherCollectionPhoto);
        assertThatThrownBy(() -> collectionService.setCover(collectionId, otherCollectionPhoto.getId()))
                .isInstanceOf(BusinessException.class);

        // ② 볼 수 없는 사진(타인의 PRIVATE 기록 사진) — b가 쓴 비공개 일기의 사진을 a가 지정 시도.
        actAs(b, FamilyRole.PARENT);
        Diary othersPrivateDiary = diaryRepository.saveAndFlush(new Diary(familyId, "비공개", "내용", Visibility.PRIVATE,
                Instant.now(), LocalDate.now(), collectionId));
        Photo unviewablePhoto = photoRepository.saveAndFlush(
                new Photo(familyId, othersPrivateDiary.getId(), "k-ux-d-10", "o10.jpg", "h-ux-d-10", Instant.now(), null, null));
        actAs(a, FamilyRole.PARENT);
        assertThatThrownBy(() -> collectionService.setCover(collectionId, unviewablePhoto.getId()))
                .isInstanceOf(BusinessException.class);

        // ③ 다른 가족의 사진(같은 family_id 조건에 안 걸림)
        Long otherFamilyId = familyRepository.saveAndFlush(new Family("다른 가족")).getId();
        Photo otherFamilyPhoto = photoRepository.saveAndFlush(
                new Photo(otherFamilyId, null, "k-ux-d-11", "o11.jpg", "h-ux-d-11", Instant.now(), null, null));
        assertThatThrownBy(() -> collectionService.setCover(collectionId, otherFamilyPhoto.getId()))
                .isInstanceOf(BusinessException.class);

        // ④ 이벤트 자체가 없거나 다른 가족이면 지금 이벤트 API와 같은 404.
        assertThatThrownBy(() -> collectionService.setCover(999_999L, null))
                .isInstanceOf(NotFoundException.class);

        // ⑤ photoId:null → 해제.
        Photo validPhoto = photoRepository.saveAndFlush(
                new Photo(familyId, null, "k-ux-d-12", "o12.jpg", "h-ux-d-12", Instant.now(), null, null));
        validPhoto.changeCollection(collectionId);
        photoRepository.saveAndFlush(validPhoto);
        collectionService.setCover(collectionId, validPhoto.getId());
        CollectionResponse unset = collectionService.setCover(collectionId, null);
        assertThat(unset.coverPhotoId()).isNull();
    }
}
