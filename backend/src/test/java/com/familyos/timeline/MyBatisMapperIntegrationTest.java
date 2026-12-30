package com.familyos.timeline;

import com.familyos.collection.dto.CollectionSummaryResponse;
import com.familyos.collection.entity.Collection;
import com.familyos.collection.mapper.CollectionSummaryMapper;
import com.familyos.collection.repository.CollectionRepository;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.ledger.dto.StatTotals;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import com.familyos.ledger.entity.SettlementStatus;
import com.familyos.ledger.entity.Transaction;
import com.familyos.ledger.entity.TransactionSource;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.mapper.TransactionStatisticsMapper;
import com.familyos.ledger.repository.AccountGrantRepository;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.ledger.repository.TransactionRepository;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.FamilyRepository;
import com.familyos.photo.entity.Photo;
import com.familyos.photo.repository.PhotoRepository;
import com.familyos.support.AbstractIntegrationTest;
import com.familyos.timeline.dto.TimelineRow;
import com.familyos.timeline.mapper.TimelineMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 실 MySQL 통합테스트: MyBatis 매퍼가 실제로 실행되고 record 생성자 매핑이 되는지 검증.
 * (단위테스트가 못 잡는 영역 — UNION/CONVERT_TZ/record 매핑/매퍼 XML 파싱)
 *
 * <p>architecture/16 §8-T5: 묶음 요약의 visibility 결함 수정(F1), 계좌 findVisible 의 L1 레거시
 * 호환·소유 규칙도 실 DB 로 검증한다(FK 제약·soft-delete alive 필터는 단위테스트가 못 잡는다).
 * 테스트별로 새 Family 를 만들어 다른 테스트의 familyId=1L 가정과 겹치지 않게 하고, @Transactional 로 롤백한다.
 */
@Transactional
class MyBatisMapperIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    TransactionStatisticsMapper statisticsMapper;
    @Autowired
    TimelineMapper timelineMapper;
    @Autowired
    FamilyRepository familyRepository;
    @Autowired
    com.familyos.person.repository.PersonRepository personRepository;
    @Autowired
    FamilyMembershipRepository membershipRepository;
    @Autowired
    AccountRepository accountRepository;
    @Autowired
    AccountGrantRepository accountGrantRepository;
    @Autowired
    TransactionRepository transactionRepository;
    @Autowired
    CollectionRepository collectionRepository;
    @Autowired
    CollectionSummaryMapper collectionSummaryMapper;
    @Autowired
    com.familyos.ledger.mapper.TransactionQueryMapper queryMapper;
    @Autowired
    PhotoRepository photoRepository;
    @Autowired
    com.familyos.diary.repository.DiaryRepository diaryRepository;

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    @Test
    void 통계_매퍼_record_매핑이_동작한다() {
        // 빈 데이터: coalesce 로 0 행이 반환되어 record 로 매핑되어야 함
        StatTotals totals = statisticsMapper.selectTotals(1L, 1L, true, List.of(), List.of(), List.of(), null, null, null, null, 1L);
        assertThat(totals).isNotNull();
        assertThat(totals.totalIncome()).isNotNull();
        assertThat(totals.totalExpense()).isNotNull();
    }

    @Test
    void 타임라인_매퍼_record_매핑이_동작한다() {
        List<TimelineRow> rows = timelineMapper.timeline(
                1L, 1L, true, List.of(), List.of(), List.of(),
                LocalDate.parse("2026-06-01"), LocalDate.parse("2026-06-30"), "+09:00", null);
        assertThat(rows).isEmpty(); // 데이터 없음 → 빈 목록(예외 없이 실행되는 것이 핵심)
    }

    /**
     * architecture/25 §3.2(S3): L1(레거시 부모↔부모 PARENTS/FAMILY 자동 공유)은 제거됐다 — grant 가
     * 없으면 다른 부모의 PARENTS 계좌도 보이지 않는다. grant가 있으면 보인다(§6-1).
     */
    @Test
    void findVisible은_grant없는_타부모_계좌는_제외하고_grant있으면_포함한다() {
        Long familyId = familyRepository.saveAndFlush(new Family("가족")).getId();
        Long p = personRepository.saveAndFlush(new Person("부모1", null, null)).getId();
        Long p2 = personRepository.saveAndFlush(new Person("부모2", null, null)).getId();
        Long c = personRepository.saveAndFlush(new Person("자녀1", null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(p).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(p2).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(c).orElseThrow(), FamilyRole.CHILD, Instant.now()));

        Long familyAccId = accountRepository.saveAndFlush(
                new Account(familyId, "공용", AssetType.BANK, AccountOwnerType.FAMILY, null, Visibility.FAMILY)).getId();
        Long pAccId = accountRepository.saveAndFlush(
                new Account(familyId, "P개인", AssetType.BANK, AccountOwnerType.PERSON, p, Visibility.PRIVATE)).getId();
        Long p2PrivateId = accountRepository.saveAndFlush(
                new Account(familyId, "P2개인", AssetType.BANK, AccountOwnerType.PERSON, p2, Visibility.PRIVATE)).getId();
        Long p2NoGrantId = accountRepository.saveAndFlush(
                new Account(familyId, "P2(공유없음)", AssetType.BANK, AccountOwnerType.PERSON, p2, Visibility.PARENTS)).getId();
        Long p2GrantedId = accountRepository.saveAndFlush(
                new Account(familyId, "P2(공유함)", AssetType.BANK, AccountOwnerType.PERSON, p2, Visibility.PARENTS)).getId();
        accountGrantRepository.saveAndFlush(new com.familyos.ledger.entity.AccountGrant(
                familyId, p2GrantedId, p, true, false, null));
        Long cAccId = accountRepository.saveAndFlush(
                new Account(familyId, "자녀용돈", AssetType.BANK, AccountOwnerType.PERSON, c, Visibility.PRIVATE)).getId();

        List<Long> visibleIds = accountRepository
                .findVisible(familyId, p, true, List.of(c))
                .stream().map(Account::getId).toList();

        assertThat(visibleIds).contains(familyAccId, pAccId, p2GrantedId, cAccId);
        assertThat(visibleIds).doesNotContain(p2PrivateId, p2NoGrantId);
    }

    /** architecture/16 §8-T5: 묶음 요약 — 타 구성원 PRIVATE 거래 금액·개수 제외, FAMILY 는 포함(F1). */
    @Test
    void 묶음_요약은_타구성원_PRIVATE_거래를_제외하고_FAMILY는_포함한다() {
        Long familyId = familyRepository.saveAndFlush(new Family("가족2")).getId();
        Long p = personRepository.saveAndFlush(new Person("부모A", null, null)).getId();
        Long p2 = personRepository.saveAndFlush(new Person("부모B", null, null)).getId();
        Long collectionId = collectionRepository.saveAndFlush(
                new Collection(familyId, "여행", null, null, null)).getId();

        FamilyContext.set(new AuthUser(p, 1L, familyId, FamilyRole.PARENT));
        transactionRepository.saveAndFlush(new Transaction(familyId, TransactionType.EXPENSE,
                new BigDecimal("1000"), "KRW", null, null, null, null,
                Visibility.PRIVATE, SettlementStatus.NONE, Instant.now(), null, collectionId, TransactionSource.MANUAL, false));

        FamilyContext.set(new AuthUser(p2, 2L, familyId, FamilyRole.PARENT));
        transactionRepository.saveAndFlush(new Transaction(familyId, TransactionType.EXPENSE,
                new BigDecimal("2000"), "KRW", null, null, null, null,
                Visibility.PRIVATE, SettlementStatus.NONE, Instant.now(), null, collectionId, TransactionSource.MANUAL, false));
        transactionRepository.saveAndFlush(new Transaction(familyId, TransactionType.INCOME,
                new BigDecimal("5000"), "KRW", null, null, null, null,
                Visibility.FAMILY, SettlementStatus.NONE, Instant.now(), null, collectionId, TransactionSource.MANUAL, false));

        CollectionSummaryResponse summary = collectionSummaryMapper.selectSummary(
                familyId, collectionId, p, true, List.of(), List.of(), List.of());

        assertThat(summary.totalExpense()).isEqualByComparingTo("1000"); // P2 의 PRIVATE 2000 은 제외
        assertThat(summary.totalIncome()).isEqualByComparingTo("5000");  // FAMILY 는 포함
        assertThat(summary.transactionCount()).isEqualTo(2);             // PRIVATE(P 본인) + FAMILY, P2 PRIVATE 제외
    }

    /**
     * architecture/17 §9-T4: 같은 데이터셋에서 "목록에 보이는 EXPENSE 합 = 통계 totalExpense = 묶음 요약
     * totalExpense"이고 "타임라인 거래 id 집합 = 목록 id 집합"(기간 동일)이어야 한다 — 네 경로 모두
     * LedgerAccessFragments.txVisible 한 곳을 따르므로 결과가 갈라지면 회귀다.
     */
    @Test
    void 목록_통계_묶음요약_타임라인의_거래_범위가_일치한다() {
        Long familyId = familyRepository.saveAndFlush(new Family("가족3")).getId();
        Long p = personRepository.saveAndFlush(new Person("부모P", null, null)).getId();
        Long collectionId = collectionRepository.saveAndFlush(
                new Collection(familyId, "6월", null, null, null)).getId();
        Long a1 = accountRepository.saveAndFlush(
                new Account(familyId, "P개인", AssetType.BANK, AccountOwnerType.PERSON, p, Visibility.PRIVATE)).getId();
        Long familyAcc = accountRepository.saveAndFlush(
                new Account(familyId, "공용", AssetType.BANK, AccountOwnerType.FAMILY, null, Visibility.FAMILY)).getId();

        Instant occurredAt = Instant.parse("2026-06-15T03:00:00Z");
        FamilyContext.set(new AuthUser(p, 1L, familyId, FamilyRole.PARENT));
        Long tx1 = transactionRepository.saveAndFlush(new Transaction(familyId, TransactionType.EXPENSE,
                new BigDecimal("1000"), "KRW", a1, null, null, null,
                Visibility.PRIVATE, SettlementStatus.NONE, occurredAt, null, collectionId, TransactionSource.MANUAL, false)).getId();
        Long tx2 = transactionRepository.saveAndFlush(new Transaction(familyId, TransactionType.EXPENSE,
                new BigDecimal("2000"), "KRW", a1, null, null, null,
                Visibility.PRIVATE, SettlementStatus.NONE, occurredAt, null, collectionId, TransactionSource.MANUAL, false)).getId();
        // TRANSFER 는 통계·묶음요약 금액에서는 제외되지만 목록·타임라인에는 포함된다
        Long tx3 = transactionRepository.saveAndFlush(new Transaction(familyId, TransactionType.TRANSFER,
                new BigDecimal("500"), "KRW", a1, familyAcc, null, null,
                Visibility.PRIVATE, SettlementStatus.NONE, occurredAt, null, collectionId, TransactionSource.MANUAL, false)).getId();

        Instant from = Instant.parse("2026-06-01T00:00:00Z");
        Instant to = Instant.parse("2026-06-30T23:59:59Z");
        LocalDate fromDate = LocalDate.parse("2026-06-01");
        LocalDate toDate = LocalDate.parse("2026-06-30");

        StatTotals totals = statisticsMapper.selectTotals(familyId, p, true, List.of(p), List.of(), List.of(),
                from, to, null, null, p);

        List<Long> listIds = queryMapper.searchRows(familyId, p, true, List.of(p), List.of(), List.of(),
                from, to, null, null, null, null, null, null, null, 0, 100)
                .stream().map(com.familyos.ledger.dto.TransactionRow::id).toList();
        BigDecimal expenseSumFromList = transactionRepository.findAllById(listIds).stream()
                .filter(t -> t.getTransactionType() == TransactionType.EXPENSE)
                .map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        CollectionSummaryResponse summary = collectionSummaryMapper.selectSummary(
                familyId, collectionId, p, true, List.of(p), List.of(), List.of());

        List<TimelineRow> timelineRows = timelineMapper.timeline(familyId, p, true, List.of(p), List.of(), List.of(),
                fromDate, toDate, "+09:00", null);
        Set<Long> timelineTxIds = timelineRows.stream()
                .filter(r -> "TRANSACTION".equals(r.type()))
                .map(TimelineRow::id)
                .collect(java.util.stream.Collectors.toSet());

        assertThat(listIds).containsExactlyInAnyOrder(tx1, tx2, tx3);
        assertThat(expenseSumFromList).isEqualByComparingTo("3000");
        assertThat(totals.totalExpense()).isEqualByComparingTo(expenseSumFromList);
        assertThat(summary.totalExpense()).isEqualByComparingTo(expenseSumFromList);
        assertThat(summary.transactionCount()).isEqualTo(2); // TRANSFER 제외
        assertThat(timelineTxIds).isEqualTo(Set.copyOf(listIds));
    }

    // ---- HF-3(architecture/50): 촬영 시각 없는 사진은 올린 시각(created_at) 기준으로 타임라인에 나온다 ----

    @Test
    void 촬영시각없는_사진은_올린시각_기준으로_타임라인에_나오고_photoTakenAt은_null이다() {
        Long familyId = familyRepository.saveAndFlush(new Family("가족HF3a")).getId();
        Long p = personRepository.saveAndFlush(new Person("사람1", null, null)).getId();
        Long collectionId = collectionRepository.saveAndFlush(
                new Collection(familyId, "이벤트", null, null, null)).getId();

        FamilyContext.set(new AuthUser(p, 1L, familyId, FamilyRole.PARENT));
        Photo photo = new Photo(familyId, null, "k-hf3-1", "o1.jpg", "h-hf3-1", null, null, null);
        photo.changeCollection(collectionId);
        photoRepository.saveAndFlush(photo);
        Instant createdAt = photo.getCreatedAt().truncatedTo(ChronoUnit.MICROS);

        List<TimelineRow> rows = timelineMapper.timeline(familyId, p, true, List.of(), List.of(), List.of(),
                null, null, "+09:00", collectionId);

        assertThat(rows).hasSize(1);
        TimelineRow row = rows.get(0);
        assertThat(row.type()).isEqualTo("PHOTO");
        assertThat(row.id()).isEqualTo(photo.getId());
        assertThat(row.photoTakenAt()).isNull(); // [P2] 촬영 시각을 모르므로 응답 takenAt 은 null 이어야 함
        assertThat(row.sortInstant()).isEqualTo(createdAt); // [P1] coalesce 결과 = 올린 시각
        assertThat(row.groupDate()).isEqualTo(createdAt.atZone(ZoneId.of("Asia/Seoul")).toLocalDate());
    }

    @Test
    void 촬영시각있는_사진은_기존처럼_촬영시각_위치에_나오고_takenAt은_촬영시각이다() {
        Long familyId = familyRepository.saveAndFlush(new Family("가족HF3b")).getId();
        Long p = personRepository.saveAndFlush(new Person("사람2", null, null)).getId();
        Long collectionId = collectionRepository.saveAndFlush(
                new Collection(familyId, "이벤트", null, null, null)).getId();
        Instant takenAt = Instant.parse("2026-03-05T10:15:00Z");

        FamilyContext.set(new AuthUser(p, 1L, familyId, FamilyRole.PARENT));
        Photo photo = new Photo(familyId, null, "k-hf3-2", "o2.jpg", "h-hf3-2", takenAt, null, null);
        photo.changeCollection(collectionId);
        photoRepository.saveAndFlush(photo);

        List<TimelineRow> rows = timelineMapper.timeline(familyId, p, true, List.of(), List.of(), List.of(),
                null, null, "+09:00", collectionId);

        assertThat(rows).hasSize(1);
        TimelineRow row = rows.get(0);
        assertThat(row.photoTakenAt()).isEqualTo(takenAt); // 회귀: 촬영 시각이 있으면 그대로 응답
        assertThat(row.sortInstant()).isEqualTo(takenAt);
        assertThat(row.groupDate()).isEqualTo(takenAt.atZone(ZoneId.of("Asia/Seoul")).toLocalDate());
    }

    @Test
    void 타인의_단독사진은_촬영시각이_없어도_계속_안보인다() {
        Long familyId = familyRepository.saveAndFlush(new Family("가족HF3c")).getId();
        Long me = personRepository.saveAndFlush(new Person("나", null, null)).getId();
        Long other = personRepository.saveAndFlush(new Person("남", null, null)).getId();

        FamilyContext.set(new AuthUser(other, 1L, familyId, FamilyRole.PARENT));
        // diary_id null(단독) + taken_at null — P1 전에는 애초에 빠졌지만, 지금은 "권한"으로만 걸러져야 한다.
        Photo othersPhoto = photoRepository.saveAndFlush(
                new Photo(familyId, null, "k-hf3-3", "o3.jpg", "h-hf3-3", null, null, null));
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));

        FamilyContext.set(new AuthUser(me, 2L, familyId, FamilyRole.PARENT));
        List<TimelineRow> rows = timelineMapper.timeline(familyId, me, true, List.of(), List.of(), List.of(),
                today.minusDays(1), today.plusDays(1), "+09:00", null);

        assertThat(rows).noneMatch(r -> "PHOTO".equals(r.type()) && r.id().equals(othersPhoto.getId()));
    }

    // ---- architecture/61 P1: PHOTO 행의 photo_diary_id 매핑 ----

    @Test
    void 일기에_연결된_사진의_photoDiaryId가_그_일기_id로_채워진다() {
        Long familyId = familyRepository.saveAndFlush(new Family("가족61a")).getId();
        Long p = personRepository.saveAndFlush(new Person("사람", null, null)).getId();
        FamilyContext.set(new AuthUser(p, 1L, familyId, FamilyRole.PARENT));

        Long diaryId = diaryRepository.saveAndFlush(
                new com.familyos.diary.entity.Diary(familyId, "기록", "내용", Visibility.FAMILY, Instant.now(), LocalDate.now(), null)).getId();
        Photo photo = photoRepository.saveAndFlush(
                new Photo(familyId, diaryId, "k-61a", "o1.jpg", "h-61a", Instant.now(), null, null));

        List<TimelineRow> rows = timelineMapper.timeline(familyId, p, true, List.of(), List.of(), List.of(),
                LocalDate.now(ZoneId.of("Asia/Seoul")).minusDays(1), LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(1),
                "+09:00", null);

        TimelineRow row = rows.stream().filter(r -> "PHOTO".equals(r.type()) && r.id().equals(photo.getId())).findFirst().orElseThrow();
        assertThat(row.photoDiaryId()).isEqualTo(diaryId);
    }

    @Test
    void 단독_사진의_photoDiaryId는_null이다() {
        Long familyId = familyRepository.saveAndFlush(new Family("가족61b")).getId();
        Long p = personRepository.saveAndFlush(new Person("사람", null, null)).getId();
        FamilyContext.set(new AuthUser(p, 1L, familyId, FamilyRole.PARENT));

        Photo photo = photoRepository.saveAndFlush(
                new Photo(familyId, null, "k-61b", "o2.jpg", "h-61b", Instant.now(), null, null));

        List<TimelineRow> rows = timelineMapper.timeline(familyId, p, true, List.of(), List.of(), List.of(),
                LocalDate.now(ZoneId.of("Asia/Seoul")).minusDays(1), LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(1),
                "+09:00", null);

        TimelineRow row = rows.stream().filter(r -> "PHOTO".equals(r.type()) && r.id().equals(photo.getId())).findFirst().orElseThrow();
        assertThat(row.photoDiaryId()).isNull();
    }

    @Test
    void findCandidates는_촬영시각없고_올린시각이_기간안이면_후보에_포함한다() {
        Long familyId = familyRepository.saveAndFlush(new Family("가족HF3d")).getId();
        Long p = personRepository.saveAndFlush(new Person("나", null, null)).getId();

        FamilyContext.set(new AuthUser(p, 1L, familyId, FamilyRole.PARENT));
        Photo photo = photoRepository.saveAndFlush(
                new Photo(familyId, null, "k-hf3-4", "o4.jpg", "h-hf3-4", null, null, null));
        Instant createdAt = photo.getCreatedAt();

        List<Photo> candidates = photoRepository.findCandidates(
                familyId, p, createdAt.minusSeconds(60), createdAt.plusSeconds(60));

        assertThat(candidates).extracting(Photo::getId).contains(photo.getId());
    }

    // ---- architecture/63 P1: DIARY 행의 sort_instant = 붙은 사진 중 제일 이른 시각 ----

    private Long diaryFixture(Long familyId, Instant recordedAt, LocalDate recordedOn) {
        return diaryRepository.saveAndFlush(
                new com.familyos.diary.entity.Diary(familyId, "기록", "내용", Visibility.FAMILY, recordedAt, recordedOn, null)).getId();
    }

    private TimelineRow diaryRow(Long familyId, Long p, Long diaryId, LocalDate fromDate, LocalDate toDate) {
        List<TimelineRow> rows = timelineMapper.timeline(familyId, p, true, List.of(), List.of(), List.of(),
                fromDate, toDate, "+09:00", null);
        return rows.stream().filter(r -> "DIARY".equals(r.type()) && r.id().equals(diaryId)).findFirst().orElseThrow();
    }

    @Test
    void 사진있는_일기의_sort_instant는_그_사진의_촬영시각이다() {
        Long familyId = familyRepository.saveAndFlush(new Family("가족63a")).getId();
        Long p = personRepository.saveAndFlush(new Person("사람", null, null)).getId();
        FamilyContext.set(new AuthUser(p, 1L, familyId, FamilyRole.PARENT));

        Instant recordedAt = Instant.parse("2026-06-19T09:00:00Z"); // 등록 시각(= 보통 더 늦음)
        Instant takenAt = Instant.parse("2026-06-19T02:00:00Z"); // 촬영 시각(더 이름)
        Long diaryId = diaryFixture(familyId, recordedAt, LocalDate.parse("2026-06-19"));
        photoRepository.saveAndFlush(new Photo(familyId, diaryId, "k-63a", "o1.jpg", "h-63a", takenAt, null, null));

        TimelineRow row = diaryRow(familyId, p, diaryId, LocalDate.parse("2026-06-18"), LocalDate.parse("2026-06-20"));

        assertThat(row.sortInstant()).isEqualTo(takenAt); // recorded_at(09:00)이 아니라 촬영 시각(02:00)
    }

    @Test
    void 사진_여러장_섞이면_촬영시각없는것은_올린시각으로_환산해_최솟값을_고른다() {
        Long familyId = familyRepository.saveAndFlush(new Family("가족63b")).getId();
        Long p = personRepository.saveAndFlush(new Person("사람", null, null)).getId();
        FamilyContext.set(new AuthUser(p, 1L, familyId, FamilyRole.PARENT));

        Instant recordedAt = Instant.parse("2026-06-19T09:00:00Z");
        Long diaryId = diaryFixture(familyId, recordedAt, LocalDate.parse("2026-06-19"));
        // 촬영 시각 있는 두 장(05:00, 03:00) + 촬영 시각 없는 한 장(created_at으로 대체됨).
        photoRepository.saveAndFlush(new Photo(familyId, diaryId, "k-63b-1", "o1.jpg", "h-63b-1",
                Instant.parse("2026-06-19T05:00:00Z"), null, null));
        Photo earliest = photoRepository.saveAndFlush(new Photo(familyId, diaryId, "k-63b-2", "o2.jpg", "h-63b-2",
                Instant.parse("2026-06-19T03:00:00Z"), null, null));
        Photo noTakenAt = photoRepository.saveAndFlush(
                new Photo(familyId, diaryId, "k-63b-3", "o3.jpg", "h-63b-3", null, null, null));

        TimelineRow row = diaryRow(familyId, p, diaryId, LocalDate.parse("2026-06-18"), LocalDate.parse("2026-06-20"));

        // 셋 중 min(coalesce(taken_at, created_at)) — 촬영시각 있는 것들(03:00)이 보통 created_at(지금)보다
        // 훨씬 이르므로 03:00이 선택된다(05:00보다도 이름).
        assertThat(row.sortInstant()).isEqualTo(earliest.getTakenAt());
        assertThat(row.sortInstant()).isBefore(noTakenAt.getCreatedAt());
    }

    @Test
    void 사진없는_일기는_기존처럼_recordedAt_그대로다() {
        Long familyId = familyRepository.saveAndFlush(new Family("가족63c")).getId();
        Long p = personRepository.saveAndFlush(new Person("사람", null, null)).getId();
        FamilyContext.set(new AuthUser(p, 1L, familyId, FamilyRole.PARENT));

        Instant recordedAt = Instant.parse("2026-06-19T09:00:00Z");
        Long diaryId = diaryFixture(familyId, recordedAt, LocalDate.parse("2026-06-19"));

        TimelineRow row = diaryRow(familyId, p, diaryId, LocalDate.parse("2026-06-18"), LocalDate.parse("2026-06-20"));

        assertThat(row.sortInstant()).isEqualTo(recordedAt); // 회귀 없음 — 사진 없으면 등록 시각 그대로
    }

    @Test
    void 소프트삭제된_사진은_sort_instant_계산에서_제외된다() {
        Long familyId = familyRepository.saveAndFlush(new Family("가족63d")).getId();
        Long p = personRepository.saveAndFlush(new Person("사람", null, null)).getId();
        FamilyContext.set(new AuthUser(p, 1L, familyId, FamilyRole.PARENT));

        Instant recordedAt = Instant.parse("2026-06-19T09:00:00Z");
        Long diaryId = diaryFixture(familyId, recordedAt, LocalDate.parse("2026-06-19"));
        Photo deleted = photoRepository.saveAndFlush(new Photo(familyId, diaryId, "k-63d", "o1.jpg", "h-63d",
                Instant.parse("2026-06-19T01:00:00Z"), null, null)); // 살아있으면 이게 최솟값일 시각
        photoRepository.delete(deleted); // @SoftDelete — 물리삭제 아니라 deleted_at만 채움
        photoRepository.flush();

        TimelineRow row = diaryRow(familyId, p, diaryId, LocalDate.parse("2026-06-18"), LocalDate.parse("2026-06-20"));

        assertThat(row.sortInstant()).isEqualTo(recordedAt); // 삭제된 사진은 안 보이므로 등록 시각으로 되돌아감
    }

    /** [architecture/63 P4] 사진 시각이 recorded_on과 다른 로컬 날짜로 떨어져도 group_date는 그대로 recorded_on. */
    @Test
    void 사진시각이_recordedOn과_다른_날짜여도_group_date는_recordedOn_그대로다() {
        Long familyId = familyRepository.saveAndFlush(new Family("가족63e")).getId();
        Long p = personRepository.saveAndFlush(new Person("사람", null, null)).getId();
        FamilyContext.set(new AuthUser(p, 1L, familyId, FamilyRole.PARENT));

        LocalDate recordedOn = LocalDate.parse("2026-06-19");
        Instant recordedAt = Instant.parse("2026-06-19T09:00:00Z");
        Long diaryId = diaryFixture(familyId, recordedAt, recordedOn);
        // KST 기준 전날 자정 근처 — group_date 계산에 쓰이지 않음을 확인하는 용도.
        Instant takenAt = Instant.parse("2026-06-17T15:30:00Z"); // KST 2026-06-18 00:30
        photoRepository.saveAndFlush(new Photo(familyId, diaryId, "k-63e", "o1.jpg", "h-63e", takenAt, null, null));

        TimelineRow row = diaryRow(familyId, p, diaryId, LocalDate.parse("2026-06-17"), LocalDate.parse("2026-06-20"));

        assertThat(row.sortInstant()).isEqualTo(takenAt); // 시각은 사진 기준
        assertThat(row.groupDate()).isEqualTo(recordedOn); // 날짜 그룹은 그대로 recordedOn(안 바뀜)
    }
}
