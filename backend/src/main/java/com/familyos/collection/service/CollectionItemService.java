package com.familyos.collection.service;

import com.familyos.collection.dto.CollectionCandidatesResponse;
import com.familyos.collection.dto.CollectionCandidatesResponse.CandidateDiary;
import com.familyos.collection.dto.CollectionCandidatesResponse.CandidatePhoto;
import com.familyos.collection.dto.CollectionCandidatesResponse.CandidateTransaction;
import com.familyos.collection.dto.CollectionCandidatesResponse.Totals;
import com.familyos.collection.dto.CollectionItemsResponse;
import com.familyos.collection.repository.CollectionRepository;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.entity.VisibleResource;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.common.security.VisibilityGuard;
import com.familyos.diary.entity.Diary;
import com.familyos.diary.entity.DiarySubject;
import com.familyos.diary.repository.DiaryRepository;
import com.familyos.diary.repository.DiarySubjectRepository;
import com.familyos.ledger.entity.Category;
import com.familyos.ledger.entity.Transaction;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.history.ChangedVia;
import com.familyos.ledger.history.HistoryAction;
import com.familyos.ledger.history.TransactionHistoryService;
import com.familyos.ledger.history.dto.TransactionSnapshot;
import com.familyos.ledger.repository.CategoryRepository;
import com.familyos.ledger.repository.TransactionRepository;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.PersonRepository;
import com.familyos.photo.entity.Photo;
import com.familyos.photo.repository.PhotoRepository;
import com.familyos.storage.UrlSigner;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 이벤트 가져오기 후보(§2.4)·일괄 연결(§2.5). 후보·연결 대상은 모두 "내가 쓴 것만"(V6) —
 * 거래(TRANSFER 제외)·기록·사진(기록에 속하지 않은 것). 일괄 연결은 하나라도 권한이 없거나 없는
 * id면 전체 실패한다(V7, 하나의 트랜잭션 — 메서드 전체가 {@code @Transactional}이라 예외 시 자동 롤백).
 */
@Service
@Transactional(readOnly = true)
public class CollectionItemService {

    private static final String DEFAULT_ZONE = "Asia/Seoul";
    private static final int MAX_CANDIDATE_ITEMS = 500;
    private static final long MAX_CANDIDATE_DAYS = 92;

    private final CollectionRepository collectionRepository;
    private final TransactionRepository transactionRepository;
    private final DiaryRepository diaryRepository;
    private final DiarySubjectRepository diarySubjectRepository;
    private final PhotoRepository photoRepository;
    private final CategoryRepository categoryRepository;
    private final PersonRepository personRepository;
    private final VisibilityGuard visibilityGuard;
    private final UrlSigner urlSigner;
    private final TransactionHistoryService historyService;

    public CollectionItemService(CollectionRepository collectionRepository,
                                 TransactionRepository transactionRepository,
                                 DiaryRepository diaryRepository,
                                 DiarySubjectRepository diarySubjectRepository,
                                 PhotoRepository photoRepository,
                                 CategoryRepository categoryRepository,
                                 PersonRepository personRepository,
                                 VisibilityGuard visibilityGuard,
                                 UrlSigner urlSigner,
                                 TransactionHistoryService historyService) {
        this.collectionRepository = collectionRepository;
        this.transactionRepository = transactionRepository;
        this.diaryRepository = diaryRepository;
        this.diarySubjectRepository = diarySubjectRepository;
        this.photoRepository = photoRepository;
        this.categoryRepository = categoryRepository;
        this.personRepository = personRepository;
        this.visibilityGuard = visibilityGuard;
        this.urlSigner = urlSigner;
        this.historyService = historyService;
    }

    /** [§2.4] 범위는 뷰어 timezone 날짜. 최대 92일, 넘으면 422. 내가 쓴 것 중 아직 연결 안 된 것만. */
    public CollectionCandidatesResponse candidates(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new BusinessException("from 은 to 보다 클 수 없습니다.");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_CANDIDATE_DAYS) {
            throw new BusinessException("최대 92일까지 조회할 수 있어요.");
        }

        AuthUser user = FamilyContext.require();
        ZoneId zone = resolveZone(user.personId());
        Instant fromInstant = from.atStartOfDay(zone).toInstant();
        Instant toInstant = to.plusDays(1).atStartOfDay(zone).toInstant();

        List<Transaction> txs = transactionRepository.findCandidates(
                user.familyId(), user.personId(), fromInstant, toInstant);
        List<Diary> diaries = diaryRepository.findCandidates(user.familyId(), user.personId(), from, to);
        List<Photo> photos = photoRepository.findCandidates(user.familyId(), user.personId(), fromInstant, toInstant);

        int transactionCount = txs.size();
        BigDecimal transactionExpense = txs.stream()
                .filter(t -> t.getTransactionType() == TransactionType.EXPENSE)
                .map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        int diaryCount = diaries.size();
        int photoCount = photos.size();

        List<Transaction> txLimited = limit(txs);
        List<Diary> diaryLimited = limit(diaries);
        List<Photo> photoLimited = limit(photos);

        Map<Long, String> categoryNames = resolveCategoryNames(user.familyId(), txLimited);

        List<CandidateTransaction> txDtos = txLimited.stream()
                .map(t -> new CandidateTransaction(t.getId(), t.getOccurredAt(), t.getTransactionType(),
                        t.getAmount(), titleOf(t, categoryNames)))
                .toList();
        List<CandidateDiary> diaryDtos = diaryLimited.stream()
                .map(d -> new CandidateDiary(d.getId(), d.getRecordedOn(), d.getTitle()))
                .toList();
        List<CandidatePhoto> photoDtos = photoLimited.stream()
                .map(p -> new CandidatePhoto(p.getId(), p.getTakenAt(), signedPhotoUrl(p.getId())))
                .toList();

        return new CollectionCandidatesResponse(txDtos, diaryDtos, photoDtos,
                new Totals(transactionCount, transactionExpense, diaryCount, photoCount));
    }

    /**
     * [§2.5] 일괄 연결. 이벤트가 없으면 404. 항목마다 작성자 본인인지 확인(거래·기록은 기존 수정 권한
     * 판정, 사진은 {@code created_by = 나 and diary_id is null}) — 하나라도 위반이면 전체 롤백(V7).
     */
    @Transactional
    public CollectionItemsResponse linkItems(Long collectionId, @Nullable List<Long> transactionIds,
                                             @Nullable List<Long> diaryIds, @Nullable List<Long> photoIds) {
        AuthUser user = FamilyContext.require();
        Long familyId = user.familyId();
        collectionRepository.findByIdAndFamilyId(collectionId, familyId)
                .orElseThrow(() -> NotFoundException.of("이벤트", collectionId));

        List<Long> txIds = transactionIds == null ? List.of() : transactionIds;
        List<Long> dIds = diaryIds == null ? List.of() : diaryIds;
        List<Long> pIds = photoIds == null ? List.of() : photoIds;

        for (Long id : txIds) {
            Transaction tx = transactionRepository.findByIdAndFamilyId(id, familyId)
                    .orElseThrow(() -> NotFoundException.of("거래", id));
            visibilityGuard.assertCanEdit(tx, user); // 작성자 본인만(기존 판정)
            TransactionSnapshot before = historyService.snapshotOf(familyId, tx);
            tx.changeCollection(collectionId);
            TransactionSnapshot after = historyService.snapshotOf(familyId, tx);
            historyService.record(familyId, id, HistoryAction.UPDATE, user.personId(), ChangedVia.APP, before, after);
        }
        for (Long id : dIds) {
            Diary diary = diaryRepository.findByIdAndFamilyId(id, familyId)
                    .orElseThrow(() -> NotFoundException.of("일상기록", id));
            Set<Long> subjects = diarySubjectRepository.findByDiaryIdAndFamilyId(id, familyId).stream()
                    .map(DiarySubject::getPersonId).collect(Collectors.toSet());
            visibilityGuard.assertCanEdit(
                    new VisibleResource(diary.getVisibility(), diary.getCreatedBy(), subjects), user); // 작성자 본인만
            diary.update(diary.getTitle(), diary.getContent(), diary.getVisibility(),
                    diary.getRecordedAt(), diary.getRecordedOn(), collectionId); // 기존 변경 메서드, 다른 필드는 그대로
        }
        for (Long id : pIds) {
            Photo photo = photoRepository.findByIdAndFamilyId(id, familyId)
                    .orElseThrow(() -> NotFoundException.of("사진", id));
            boolean eligible = photo.getDiaryId() == null && user.personId().equals(photo.getCreatedBy());
            if (!eligible) {
                throw NotFoundException.of("사진", id);
            }
            photo.changeCollection(collectionId);
        }

        return new CollectionItemsResponse(txIds.size(), dIds.size(), pIds.size());
    }

    private <T> List<T> limit(List<T> list) {
        return list.size() > MAX_CANDIDATE_ITEMS ? list.subList(0, MAX_CANDIDATE_ITEMS) : list;
    }

    private Map<Long, String> resolveCategoryNames(Long familyId, List<Transaction> txs) {
        Set<Long> categoryIds = txs.stream().map(Transaction::getCategoryId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (categoryIds.isEmpty()) {
            return Map.of();
        }
        return categoryRepository.findByIdInAndFamilyId(categoryIds, familyId).stream()
                .collect(Collectors.toMap(Category::getId, Category::getName));
    }

    /** title = memo → 카테고리 이름(V6). */
    private @Nullable String titleOf(Transaction t, Map<Long, String> categoryNames) {
        if (t.getMemo() != null && !t.getMemo().isBlank()) {
            return t.getMemo();
        }
        return t.getCategoryId() == null ? null : categoryNames.get(t.getCategoryId());
    }

    private String signedPhotoUrl(Long photoId) {
        long exp = urlSigner.expiryEpochSecond();
        return "/api/v1/photos/" + photoId + "/raw?exp=" + exp + "&sig=" + urlSigner.sign(photoId, exp);
    }

    private ZoneId resolveZone(Long personId) {
        return personRepository.findById(personId)
                .map(Person::getTimezone)
                .map(ZoneId::of)
                .orElse(ZoneId.of(DEFAULT_ZONE));
    }
}
