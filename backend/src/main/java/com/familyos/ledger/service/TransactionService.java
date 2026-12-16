package com.familyos.ledger.service;

import com.familyos.common.audit.SoftDeleteSupport;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.common.security.VisibilityGuard;
import com.familyos.common.web.PageResponse;
import com.familyos.collection.repository.CollectionRepository;
import com.familyos.comment.dto.CommentCountRow;
import com.familyos.comment.entity.CommentTargetType;
import com.familyos.comment.repository.CommentRepository;
import com.familyos.ledger.access.LedgerAccessPolicy;
import com.familyos.ledger.access.LedgerRejectReason;
import com.familyos.ledger.access.ViewerContext;
import com.familyos.ledger.dto.DeletedTransactionRow;
import com.familyos.ledger.dto.LimitWarning;
import com.familyos.ledger.dto.TransactionRequest;
import com.familyos.ledger.dto.TransactionResponse;
import com.familyos.ledger.dto.TransactionRow;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.Category;
import com.familyos.ledger.entity.SettlementStatus;
import com.familyos.ledger.entity.Transaction;
import com.familyos.ledger.entity.TransactionSource;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.history.ChangedVia;
import com.familyos.ledger.history.HistoryAction;
import com.familyos.ledger.history.TransactionHistoryService;
import com.familyos.ledger.history.dto.TransactionSnapshot;
import com.familyos.ledger.mapper.TransactionQueryMapper;
import com.familyos.ledger.mapper.TransactionRestoreMapper;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.ledger.repository.CategoryRepository;
import com.familyos.ledger.repository.TransactionRepository;
import com.familyos.notification.event.TransactionDeletedEvent;
import com.familyos.notification.event.TransactionModifiedByOwnerEvent;
import com.familyos.notification.event.TransactionSavedEvent;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.tag.entity.Tag;
import com.familyos.tag.entity.TransactionTag;
import com.familyos.tag.repository.TagRepository;
import com.familyos.tag.repository.TransactionTagRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 거래 관리 — 가계부 핵심 규칙 집약.
 *
 * <p>검증 순서(골든 패스): ① 거래유형-계좌 규칙·visibility(422) → ①-b 계좌 사용 권한
 * (LedgerAccessPolicy, 422 ACCOUNT_NOT_USABLE) → ② 참조 alive(422) →
 * ③ 수정자 역할(editRole, 404) → ④ 서버 결정값(settlement) → ⑤ 저장/soft-delete.
 *
 * <p>거래 열람(목록·단건)은 S2(architecture/17)부터 {@code TransactionQueryMapper}(MyBatis)로
 * 이관했다 — 권한 규칙은 {@code LedgerAccessFragments} 한 곳. [S3, architecture/25] 마스킹 행은
 * {@code TransactionRow.masked} 로만 식별하고 <b>JPA로 로딩하지 않는다</b>(G4) — 민감 값이 앱
 * 메모리에 올라오지 않는다.
 *
 * <p>[S6, architecture/36] 수정·삭제 권한은 {@code VisibilityGuard.assertCanEdit}(작성자 본인만) 대신
 * {@link LedgerAccessPolicy#editRole}(AUTHOR 또는 OWNER, H2·H3)을 쓴다. {@code linkToCollection}만
 * 예전처럼 작성자 전용(H3)이라 {@code VisibilityGuard}를 그대로 쓴다. 모든 생성·수정·삭제·복원·묶음연결은
 * {@code TransactionHistoryService.record}로 같은 트랜잭션에서 이력을 남긴다(H8) — 이력 기록 실패는
 * 거래 저장도 롤백한다(알림과 달리 AFTER_COMMIT이 아니다).
 */
@Service
@Transactional(readOnly = true)
public class TransactionService {

    private static final int RESTORE_WINDOW_DAYS = 30;

    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final CategoryRepository categoryRepository;
    private final CollectionRepository collectionRepository;
    private final FamilyMembershipRepository membershipRepository;
    private final TagRepository tagRepository;
    private final TransactionTagRepository transactionTagRepository;
    private final VisibilityGuard visibilityGuard;
    private final SoftDeleteSupport softDeleteSupport;
    private final LedgerAccessPolicy policy;
    private final TransactionQueryMapper queryMapper;
    private final TransactionRestoreMapper restoreMapper;
    private final LedgerLimitService limitService;
    private final TransactionHistoryService historyService;
    private final ApplicationEventPublisher eventPublisher;
    private final CommentRepository commentRepository;

    public TransactionService(TransactionRepository transactionRepository,
                              AccountRepository accountRepository,
                              CategoryRepository categoryRepository,
                              CollectionRepository collectionRepository,
                              FamilyMembershipRepository membershipRepository,
                              TagRepository tagRepository,
                              TransactionTagRepository transactionTagRepository,
                              VisibilityGuard visibilityGuard,
                              SoftDeleteSupport softDeleteSupport,
                              LedgerAccessPolicy policy,
                              TransactionQueryMapper queryMapper,
                              TransactionRestoreMapper restoreMapper,
                              LedgerLimitService limitService,
                              TransactionHistoryService historyService,
                              ApplicationEventPublisher eventPublisher,
                              CommentRepository commentRepository) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.categoryRepository = categoryRepository;
        this.collectionRepository = collectionRepository;
        this.membershipRepository = membershipRepository;
        this.tagRepository = tagRepository;
        this.transactionTagRepository = transactionTagRepository;
        this.visibilityGuard = visibilityGuard;
        this.softDeleteSupport = softDeleteSupport;
        this.policy = policy;
        this.queryMapper = queryMapper;
        this.restoreMapper = restoreMapper;
        this.limitService = limitService;
        this.commentRepository = commentRepository;
        this.historyService = historyService;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 거래 목록. 열람 권한(R1·R2·R3·R5·[S3]R4)은 {@code queryMapper.searchRows}(MyBatis)가 WHERE 로
     * 적용한다. {@code view}(ALL/WRITTEN_BY_ME/MY_ACCOUNTS/MEMBER)는 그 권한 범위 내 추가 필터(목업 D1).
     * 마스킹 행은 JPA로 로딩하지 않고 {@code TransactionResponse.masked} 로 바로 만든다(G4).
     */
    public PageResponse<TransactionResponse> list(@Nullable Instant from, @Nullable Instant to,
                                                  @Nullable TransactionType type, @Nullable Long categoryId,
                                                  @Nullable Long collectionId,
                                                  @Nullable String scope, @Nullable String q,
                                                  @Nullable String view, @Nullable Long memberId,
                                                  int page, int size) {
        ViewerContext v = policy.viewer();
        Visibility scopeVisibility = parseScope(scope);
        String viewKey = parseView(view, memberId, v);
        Collection<Long> parents = v.parentPersonIds();
        Collection<Long> open = v.openChildIds();
        Collection<Long> viewAll = v.viewAllAccountIds();
        String typeKey = type == null ? null : type.name();
        String scopeKey = scopeVisibility == null ? null : scopeVisibility.name();

        List<TransactionRow> rows = queryMapper.searchRows(v.familyId(), v.personId(), v.isParent(), parents, open, viewAll,
                from, to, typeKey, categoryId, collectionId, scopeKey, q, viewKey, memberId,
                (long) page * size, size);
        long total = queryMapper.countSearch(v.familyId(), v.personId(), v.isParent(), parents, open, viewAll,
                from, to, typeKey, categoryId, collectionId, scopeKey, q, viewKey, memberId);

        List<Long> visibleIds = rows.stream().filter(r -> !r.masked()).map(TransactionRow::id).toList();
        Map<Long, Transaction> byId = transactionRepository.findAllById(visibleIds).stream()
                .filter(t -> v.familyId().equals(t.getFamilyId()))
                .collect(Collectors.toMap(Transaction::getId, Function.identity()));
        List<Transaction> visibleOrdered = visibleIds.stream().map(byId::get).filter(Objects::nonNull).toList();

        Map<Long, Account> accounts = loadAccounts(v.familyId(), visibleOrdered);
        Map<Long, Category> categories = loadCategories(v.familyId(), visibleOrdered);
        Map<Long, List<String>> tagNames = loadTagNames(v.familyId(), visibleOrdered);
        Map<Long, Integer> commentCounts = loadCommentCounts(v.familyId(), visibleIds);

        List<TransactionResponse> content = new ArrayList<>();
        for (TransactionRow row : rows) {
            if (row.masked()) {
                content.add(TransactionResponse.masked(row.id(), row.occurredAt()));
                continue;
            }
            Transaction t = byId.get(row.id());
            if (t != null) {
                content.add(toResponse(t, v, accounts, categories, tagNames, row.modifiedBy(),
                        commentCounts.getOrDefault(row.id(), 0)));
            }
        }
        return PageResponse.from(new PageImpl<>(content, PageRequest.of(page, size), total));
    }

    /**
     * 단건 조회. 권한 밖이면 존재를 숨긴다(404) — {@code queryMapper.findVisibleRow} 가 같은 조각으로
     * 판정. 마스킹이면 {@code TransactionResponse.masked} 를 돌려준다(JPA 미로딩, G4).
     */
    public TransactionResponse get(Long id) {
        ViewerContext v = policy.viewer();
        TransactionRow row = queryMapper.findVisibleRow(v.familyId(), v.personId(), v.isParent(),
                v.parentPersonIds(), v.openChildIds(), v.viewAllAccountIds(), id);
        if (row == null) {
            throw NotFoundException.of("거래", id);
        }
        if (row.masked()) {
            return TransactionResponse.masked(row.id(), row.occurredAt());
        }
        Transaction tx = transactionRepository.findByIdAndFamilyId(id, v.familyId())
                .orElseThrow(() -> NotFoundException.of("거래", id));
        int commentCount = loadCommentCounts(v.familyId(), List.of(id)).getOrDefault(id, 0);
        return toResponse(tx, v, loadAccounts(v.familyId(), List.of(tx)),
                loadCategories(v.familyId(), List.of(tx)), loadTagNames(v.familyId(), List.of(tx)), row.modifiedBy(),
                commentCount);
    }

    /** view 검증. MEMBER 는 부모만, memberId 는 같은 가족 구성원이어야 한다(위반 422). */
    private @Nullable String parseView(@Nullable String view, @Nullable Long memberId, ViewerContext v) {
        if (view == null || view.isBlank() || view.equalsIgnoreCase("ALL")) {
            return null;
        }
        String key = view.toUpperCase();
        return switch (key) {
            case "WRITTEN_BY_ME", "MY_ACCOUNTS", "FAMILY_ACCOUNTS" -> key;
            case "MEMBER", "MEMBER_ACCOUNTS" -> {
                if (!v.isParent()) {
                    throw new BusinessException("구성원별 보기는 부모만 쓸 수 있어요.");
                }
                if (memberId == null || !(v.isParentPerson(memberId) || v.isChildPerson(memberId))) {
                    throw new BusinessException("가족 구성원을 선택해 주세요.");
                }
                yield key;
            }
            default -> throw new BusinessException(
                    "view 는 ALL/WRITTEN_BY_ME/MY_ACCOUNTS/FAMILY_ACCOUNTS/MEMBER/MEMBER_ACCOUNTS 만 허용됩니다.");
        };
    }

    @Transactional
    public TransactionResponse create(TransactionRequest req) {
        ViewerContext v = policy.viewer();
        Long familyId = v.familyId();

        // ① 입력 규칙
        validateVisibility(req.visibility());
        validateTypeAccounts(req.transactionType(), req.sourceAccountId(), req.targetAccountId());
        // ② 참조 alive
        validateReferencesAlive(familyId, req);
        Set<Long> tagIds = new LinkedHashSet<>(req.tagIdsOrEmpty());
        validateTagsAlive(familyId, tagIds);

        // ①-b 계좌 사용 권한(LedgerAccessPolicy)
        Account src = loadAccountAlive(familyId, req.sourceAccountId());
        Account tgt = loadAccountAlive(familyId, req.targetAccountId());
        if (src != null) policy.assertUsable(src, req.transactionType(), true, v);
        if (tgt != null) policy.assertUsable(tgt, req.transactionType(), false, v);
        policy.assertVisibilityAllowed(req.visibility(), src, tgt, v);

        boolean visibleToGrantees = req.visibleToGranteesOrDefault();
        if (visibleToGrantees) {
            policy.assertCanSetVisibleToGrantees(req.transactionType(), src, v);
        }

        // ④ 서버 결정값
        SettlementStatus settlement = decideSettlement(req.visibility());
        String currency = (req.currency() == null || req.currency().isBlank()) ? "KRW" : req.currency();
        TransactionSource source = req.source() == null ? TransactionSource.MANUAL : req.source();

        Transaction tx = transactionRepository.save(new Transaction(
                familyId, req.transactionType(), req.amount(), currency,
                req.sourceAccountId(), req.targetAccountId(), req.categoryId(), req.subjectPersonId(),
                req.visibility(), settlement, req.occurredAt(), req.memo(), req.collectionId(), source,
                visibleToGrantees));
        tagIds.forEach(tagId -> transactionTagRepository.save(new TransactionTag(familyId, tx.getId(), tagId)));

        // [S7] 한도 판정은 이번 저장분을 포함해야 하므로 flush 뒤에 계산한다. 저장은 절대 막지 않는다.
        transactionRepository.flush();
        List<LimitWarning> warnings = limitService.evaluate(tx, v.personId()).map(List::of).orElse(List.of());

        // [S6 H8·H9] 이력 CREATE. source=TELEGRAM 생성만 HERMES.
        ChangedVia via = tx.getSource() == TransactionSource.TELEGRAM ? ChangedVia.HERMES : ChangedVia.APP;
        TransactionSnapshot after = historyService.snapshotOf(familyId, tx);
        historyService.record(familyId, tx.getId(), HistoryAction.CREATE, v.personId(), via, null, after);

        eventPublisher.publishEvent(new TransactionSavedEvent(familyId, tx.getId(), v.personId(), true, warnings));

        return toResponse(tx, v,
                loadAccounts(familyId, List.of(tx)), loadCategories(familyId, List.of(tx)),
                loadTagNames(familyId, List.of(tx)), null, 0).withWarnings(warnings);
    }

    @Transactional
    public TransactionResponse update(Long id, TransactionRequest req) {
        ViewerContext v = policy.viewer();
        Long familyId = v.familyId();
        Transaction tx = transactionRepository.findByIdAndFamilyId(id, familyId)
                .orElseThrow(() -> NotFoundException.of("거래", id));

        // ③ 수정자 역할(H2·H3) — AUTHOR 또는 OWNER, 아니면 404
        Account existingSrc = accountOrNull(familyId, tx.getSourceAccountId());
        Account existingTgt = accountOrNull(familyId, tx.getTargetAccountId());
        LedgerAccessPolicy.EditRole role = policy.editRole(tx.getCreatedBy(),
                LedgerAccessPolicy.AccountOwnerInfo.of(existingSrc), LedgerAccessPolicy.AccountOwnerInfo.of(existingTgt), v);
        if (role == null) {
            throw NotFoundException.of("거래", id);
        }
        boolean isOwnerEdit = role == LedgerAccessPolicy.EditRole.OWNER;
        if (isOwnerEdit) {
            assertOwnerEditAllowed(tx, req); // [H4] 422 OWNER_EDIT_RESTRICTED
        }

        TransactionSnapshot before = historyService.snapshotOf(familyId, tx);

        // ① 입력 규칙 + ② 참조 alive
        validateVisibility(req.visibility());
        validateTypeAccounts(req.transactionType(), req.sourceAccountId(), req.targetAccountId());
        validateReferencesAlive(familyId, req);
        Set<Long> tagIds = new LinkedHashSet<>(req.tagIdsOrEmpty());
        validateTagsAlive(familyId, tagIds);

        // ①-b 계좌 사용 권한 — [H4] 소유자 수정은 계좌·유형이 잠겨 있으므로(값 불변) 재검증을 건너뛴다.
        Account src = loadAccountAlive(familyId, req.sourceAccountId());
        Account tgt = loadAccountAlive(familyId, req.targetAccountId());
        boolean typeChanged = req.transactionType() != tx.getTransactionType();
        if (!isOwnerEdit) {
            if (src != null && (typeChanged || !Objects.equals(req.sourceAccountId(), tx.getSourceAccountId()))) {
                policy.assertUsable(src, req.transactionType(), true, v);
            }
            if (tgt != null && (typeChanged || !Objects.equals(req.targetAccountId(), tx.getTargetAccountId()))) {
                policy.assertUsable(tgt, req.transactionType(), false, v);
            }
        }
        policy.assertVisibilityAllowed(req.visibility(), src, tgt, v);

        boolean visibleToGrantees = req.visibleToGranteesOrDefault();
        if (!isOwnerEdit && visibleToGrantees) {
            policy.assertCanSetVisibleToGrantees(req.transactionType(), src, v);
        }

        SettlementStatus settlement = decideSettlement(req.visibility());
        String currency = (req.currency() == null || req.currency().isBlank()) ? "KRW" : req.currency();

        tx.update(req.transactionType(), req.amount(), currency,
                req.sourceAccountId(), req.targetAccountId(), req.categoryId(), req.subjectPersonId(),
                req.visibility(), settlement, req.occurredAt(), req.memo(), req.collectionId(), visibleToGrantees);
        syncTags(familyId, id, tagIds);

        // [S7] 행이 이미 새 금액으로 바뀐 뒤 flush 하므로, 합계에 기존 금액이 이중으로 들어가지 않는다.
        transactionRepository.flush();

        // [S6 H8] 이력 UPDATE — 바뀐 게 없으면 record()가 알아서 기록하지 않는다.
        TransactionSnapshot after = historyService.snapshotOf(familyId, tx);
        List<String> changedFields = historyService.record(
                familyId, tx.getId(), HistoryAction.UPDATE, v.personId(), ChangedVia.APP, before, after);

        // [H5] 소유자 수정은 한도 판정 제외.
        List<LimitWarning> warnings = isOwnerEdit
                ? List.of()
                : limitService.evaluate(tx, v.personId()).map(List::of).orElse(List.of());

        eventPublisher.publishEvent(new TransactionSavedEvent(familyId, tx.getId(), v.personId(), false, warnings));

        // [H16·H17] 소유자가 실제로 뭔가 바꿨을 때만 작성자에게 알림.
        if (isOwnerEdit && !changedFields.isEmpty()) {
            eventPublisher.publishEvent(new TransactionModifiedByOwnerEvent(familyId, tx.getId(), v.personId(),
                    tx.getCreatedBy(), TransactionModifiedByOwnerEvent.Kind.EDITED, changedFields, labelOf(after), tx.getAmount(),
                    before.amount()));
        }

        int commentCount = loadCommentCounts(familyId, List.of(id)).getOrDefault(id, 0);
        return toResponse(tx, v,
                loadAccounts(familyId, List.of(tx)), loadCategories(familyId, List.of(tx)),
                loadTagNames(familyId, List.of(tx)), modifiedByOf(tx), commentCount).withWarnings(warnings);
    }

    /**
     * 다중선택한 거래를 한 묶음에 일괄 연결(가계부 다중선택 → 묶음 연결). 각 거래는 작성자 본인만(H3,
     * {@code VisibilityGuard} 그대로). 다른 필드는 건드리지 않음 — 마스킹된 클라 데이터로 되돌려쓰는
     * 위험을 피하기 위해 서버가 로드한 엔티티만 사용. [S6 H8] 항목마다 이력을 남긴다.
     */
    @Transactional
    public int linkToCollection(List<Long> transactionIds, @Nullable Long collectionId) {
        AuthUser user = FamilyContext.require();
        Long familyId = user.familyId();

        if (collectionId != null && collectionRepository.findByIdAndFamilyId(collectionId, familyId).isEmpty()) {
            throw new BusinessException("묶음(collection)이 존재하지 않거나 삭제되었습니다.");
        }

        int updated = 0;
        for (Long id : transactionIds) {
            Transaction tx = transactionRepository.findByIdAndFamilyId(id, familyId)
                    .orElseThrow(() -> NotFoundException.of("거래", id));
            visibilityGuard.assertCanEdit(tx, user);
            TransactionSnapshot before = historyService.snapshotOf(familyId, tx);
            tx.changeCollection(collectionId);
            TransactionSnapshot after = historyService.snapshotOf(familyId, tx);
            historyService.record(familyId, id, HistoryAction.UPDATE, user.personId(), ChangedVia.APP, before, after);
            updated++;
        }
        return updated;
    }

    @Transactional
    public void delete(Long id) {
        ViewerContext v = policy.viewer();
        Long familyId = v.familyId();
        Transaction tx = transactionRepository.findByIdAndFamilyId(id, familyId)
                .orElseThrow(() -> NotFoundException.of("거래", id));

        Account existingSrc = accountOrNull(familyId, tx.getSourceAccountId());
        Account existingTgt = accountOrNull(familyId, tx.getTargetAccountId());
        LedgerAccessPolicy.EditRole role = policy.editRole(tx.getCreatedBy(),
                LedgerAccessPolicy.AccountOwnerInfo.of(existingSrc), LedgerAccessPolicy.AccountOwnerInfo.of(existingTgt), v);
        if (role == null) {
            throw NotFoundException.of("거래", id);
        }

        TransactionSnapshot before = historyService.snapshotOf(familyId, tx);

        // 태그 연결도 함께 soft-delete (Tag 자체는 보존)
        transactionTagRepository.findByTransactionIdAndFamilyId(id, familyId)
                .forEach(tt -> softDeleteSupport.softDelete(tt, transactionTagRepository));
        softDeleteSupport.softDelete(tx, transactionRepository);

        historyService.record(familyId, id, HistoryAction.DELETE, v.personId(), ChangedVia.APP, before, null);

        eventPublisher.publishEvent(new TransactionDeletedEvent(familyId, id));

        if (role == LedgerAccessPolicy.EditRole.OWNER) {
            eventPublisher.publishEvent(new TransactionModifiedByOwnerEvent(familyId, id, v.personId(),
                    tx.getCreatedBy(), TransactionModifiedByOwnerEvent.Kind.DELETED, List.of(), labelOf(before), before.amount(),
                    null));
        }
    }

    /**
     * [S6 H11] 삭제 복원. 삭제된 행은 {@code @SoftDelete}가 가려 MyBatis({@link TransactionRestoreMapper})로
     * 직접 조회한다. 순서는 스펙 ①~⑨ 그대로 — 권한(②) → 30일(③) → 참조 alive(④) → 작성자만 계좌
     * 사용 재검증(⑤) → 복원 UPDATE(⑥) → 태그 복원(⑦) → 이력 RESTORE(⑧) → 단건 GET과 같은 응답(⑨).
     */
    @Transactional
    public TransactionResponse restore(Long id) {
        ViewerContext v = policy.viewer();
        Long familyId = v.familyId();

        // ① 삭제된 행 조회
        DeletedTransactionRow row = restoreMapper.findDeletedTransaction(familyId, id);
        if (row == null) {
            throw NotFoundException.of("거래", id);
        }

        // ② 권한(H2와 같은 규칙, 계좌는 삭제 포함)
        LedgerAccessPolicy.AccountOwnerInfo src = row.sourceOwnerType() == null ? null
                : new LedgerAccessPolicy.AccountOwnerInfo(row.sourceOwnerType(), row.sourceOwnerPersonId());
        LedgerAccessPolicy.AccountOwnerInfo tgt = row.targetOwnerType() == null ? null
                : new LedgerAccessPolicy.AccountOwnerInfo(row.targetOwnerType(), row.targetOwnerPersonId());
        LedgerAccessPolicy.EditRole role = policy.editRole(row.createdBy(), src, tgt, v);
        if (role == null) {
            throw NotFoundException.of("거래", id);
        }

        // ③ 30일 기한
        if (row.deletedAt().isBefore(Instant.now().minus(RESTORE_WINDOW_DAYS, ChronoUnit.DAYS))) {
            throw BusinessException.withReason(LedgerRejectReason.RESTORE_EXPIRED, "삭제한 지 30일이 지나 복원할 수 없어요.");
        }

        // ④ 참조 alive 재검증
        assertReferencesAliveForRestore(familyId, row);

        // ⑤ 복원자가 작성자일 때만 출금 계좌 사용 권한 재검증(소유자 복원은 건너뜀)
        if (role == LedgerAccessPolicy.EditRole.AUTHOR && row.sourceAccountId() != null) {
            Account source = accountRepository.findByIdAndFamilyId(row.sourceAccountId(), familyId)
                    .orElseThrow(() -> NotFoundException.of("거래", id)); // ④에서 이미 alive 확인됨
            policy.assertUsable(source, row.transactionType(), true, v);
        }

        // ⑥ 복원 UPDATE
        restoreMapper.restoreTransaction(familyId, id);
        // ⑦ 태그 연결 복원(H12) — 원래 삭제 시각(now로 바뀌기 전) 기준 10초 창
        restoreMapper.restoreTagLinks(familyId, id, row.deletedAt());

        Transaction restored = transactionRepository.findByIdAndFamilyId(id, familyId)
                .orElseThrow(() -> NotFoundException.of("거래", id));

        // ⑧ 이력 RESTORE(복원은 알림 없음, H16)
        TransactionSnapshot after = historyService.snapshotOf(familyId, restored);
        historyService.record(familyId, id, HistoryAction.RESTORE, v.personId(), ChangedVia.APP, null, after);

        // ⑨ 단건 GET과 같은 응답
        int commentCount = loadCommentCounts(familyId, List.of(id)).getOrDefault(id, 0);
        return toResponse(restored, v, loadAccounts(familyId, List.of(restored)),
                loadCategories(familyId, List.of(restored)), loadTagNames(familyId, List.of(restored)),
                modifiedByOf(restored), commentCount);
    }

    // ---- 규칙 검증 ----

    private void validateVisibility(Visibility visibility) {
        if (visibility == Visibility.SHARED_PERSONAL) {
            throw new BusinessException("가계부 거래는 SHARED_PERSONAL 을 사용할 수 없습니다.");
        }
    }

    /** EXPENSE=source만 / INCOME=target만 / TRANSFER=둘 다(서로 다름). 위반 422. */
    private void validateTypeAccounts(TransactionType type, @Nullable Long source, @Nullable Long target) {
        switch (type) {
            case EXPENSE -> {
                if (source == null) {
                    throw new BusinessException("지출(EXPENSE)은 출금 계좌(sourceAccountId)가 필요합니다.");
                }
                if (target != null) {
                    throw new BusinessException("지출(EXPENSE)은 입금 계좌(targetAccountId)를 가질 수 없습니다.");
                }
            }
            case INCOME -> {
                if (target == null) {
                    throw new BusinessException("수입(INCOME)은 입금 계좌(targetAccountId)가 필요합니다.");
                }
                if (source != null) {
                    throw new BusinessException("수입(INCOME)은 출금 계좌(sourceAccountId)를 가질 수 없습니다.");
                }
            }
            case TRANSFER -> {
                if (source == null || target == null) {
                    throw new BusinessException("이체(TRANSFER)는 출금·입금 계좌가 모두 필요합니다.");
                }
                if (source.equals(target)) {
                    throw new BusinessException("이체(TRANSFER)의 출금·입금 계좌는 서로 달라야 합니다.");
                }
            }
        }
    }

    /** 참조 대상(계좌·카테고리·subject)이 alive(같은 가족)인지 검증. FK 가 못 막는 soft-delete 참조 차단. */
    private void validateReferencesAlive(Long familyId, TransactionRequest req) {
        assertAccountAlive(familyId, req.sourceAccountId());
        assertAccountAlive(familyId, req.targetAccountId());

        if (req.categoryId() != null) {
            Category category = categoryRepository.findByIdAndFamilyId(req.categoryId(), familyId)
                    .orElseThrow(() -> new BusinessException("카테고리가 존재하지 않거나 삭제되었습니다."));
            // INCOME/EXPENSE 는 카테고리 유형이 일치해야 함(통계 일관성)
            boolean typed = req.transactionType() == TransactionType.INCOME
                    || req.transactionType() == TransactionType.EXPENSE;
            if (typed && !category.getType().name().equals(req.transactionType().name())) {
                throw new BusinessException("카테고리 유형이 거래 유형과 일치하지 않습니다.");
            }
        }

        if (req.subjectPersonId() != null
                && !membershipRepository.existsByFamily_IdAndPerson_Id(familyId, req.subjectPersonId())) {
            throw new BusinessException("대상 인물이 현재 가족의 구성원(유효)이 아닙니다.");
        }

        if (req.collectionId() != null
                && collectionRepository.findByIdAndFamilyId(req.collectionId(), familyId).isEmpty()) {
            throw new BusinessException("묶음(collection)이 존재하지 않거나 삭제되었습니다.");
        }
    }

    /** 연결할 태그가 모두 alive(같은 가족)인지 검증. 누락/삭제 시 422 (1-4). */
    private void validateTagsAlive(Long familyId, Set<Long> tagIds) {
        if (tagIds.isEmpty()) {
            return;
        }
        long aliveCount = tagRepository.findByIdInAndFamilyId(tagIds, familyId).size();
        if (aliveCount != tagIds.size()) {
            throw new BusinessException("태그가 존재하지 않거나 삭제되었습니다.");
        }
    }

    /** 거래의 태그 연결을 target 집합으로 동기화(없어진 것 soft-delete, 새 것 insert). */
    private void syncTags(Long familyId, Long transactionId, Set<Long> target) {
        List<TransactionTag> existing = transactionTagRepository.findByTransactionIdAndFamilyId(transactionId, familyId);
        Set<Long> existingTagIds = existing.stream().map(TransactionTag::getTagId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        existing.stream().filter(tt -> !target.contains(tt.getTagId()))
                .forEach(tt -> softDeleteSupport.softDelete(tt, transactionTagRepository));
        target.stream().filter(tagId -> !existingTagIds.contains(tagId))
                .forEach(tagId -> transactionTagRepository.save(new TransactionTag(familyId, transactionId, tagId)));
    }

    private void assertAccountAlive(Long familyId, @Nullable Long accountId) {
        if (accountId != null && accountRepository.findByIdAndFamilyId(accountId, familyId).isEmpty()) {
            throw new BusinessException("계좌가 존재하지 않거나 삭제되었습니다: id=" + accountId);
        }
    }

    /** 계좌 사용 권한 검증용 로딩(alive). alive 자체는 validateReferencesAlive 가 이미 검증했다. */
    private @Nullable Account loadAccountAlive(Long familyId, @Nullable Long accountId) {
        if (accountId == null) return null;
        return accountRepository.findByIdAndFamilyId(accountId, familyId)
                .orElseThrow(() -> new BusinessException("계좌가 존재하지 않거나 삭제되었습니다: id=" + accountId));
    }

    /** [S6] editRole 판정용 — 계좌가 삭제돼 없어졌으면 null(해당 축으로는 OWNER 판정을 못 한다. alive 검증과 무관). */
    private @Nullable Account accountOrNull(Long familyId, @Nullable Long accountId) {
        return accountId == null ? null : accountRepository.findByIdAndFamilyId(accountId, familyId).orElse(null);
    }

    /** [S6 H4] 소유자 수정은 유형·계좌·공개범위·공유설정·대상인물을 바꿀 수 없다. 위반 422. */
    private void assertOwnerEditAllowed(Transaction tx, TransactionRequest req) {
        boolean locked = req.transactionType() != tx.getTransactionType()
                || !Objects.equals(req.sourceAccountId(), tx.getSourceAccountId())
                || !Objects.equals(req.targetAccountId(), tx.getTargetAccountId())
                || req.visibility() != tx.getVisibility()
                || req.visibleToGranteesOrDefault() != tx.isVisibleToGrantees()
                || !Objects.equals(req.subjectPersonId(), tx.getSubjectPersonId());
        if (locked) {
            throw BusinessException.withReason(LedgerRejectReason.OWNER_EDIT_RESTRICTED,
                    "계좌 소유자는 유형·계좌·공개 범위·공유 설정·대상 인물을 바꿀 수 없어요.");
        }
    }

    /** [S6 H11 ④] 복원 대상의 참조(계좌·카테고리·subject·이벤트)가 모두 alive 인지. 하나라도 지워졌으면 422. */
    private void assertReferencesAliveForRestore(Long familyId, DeletedTransactionRow row) {
        boolean dead =
                (row.sourceAccountId() != null && accountRepository.findByIdAndFamilyId(row.sourceAccountId(), familyId).isEmpty())
                || (row.targetAccountId() != null && accountRepository.findByIdAndFamilyId(row.targetAccountId(), familyId).isEmpty())
                || (row.categoryId() != null && categoryRepository.findByIdAndFamilyId(row.categoryId(), familyId).isEmpty())
                || (row.subjectPersonId() != null && !membershipRepository.existsByFamily_IdAndPerson_Id(familyId, row.subjectPersonId()))
                || (row.collectionId() != null && collectionRepository.findByIdAndFamilyId(row.collectionId(), familyId).isEmpty());
        if (dead) {
            throw BusinessException.withReason(LedgerRejectReason.RESTORE_REFERENCE_GONE,
                    "연결된 계좌나 카테고리가 삭제돼 복원할 수 없어요.");
        }
    }

    /** [S6 H16] 소유자 알림 문장의 대상 표기 — 메모가 있으면 메모, 없으면 카테고리명, 둘 다 없으면 "거래". */
    private static String labelOf(TransactionSnapshot s) {
        if (s.memo() != null && !s.memo().isBlank()) {
            return s.memo();
        }
        return s.categoryName() != null ? s.categoryName() : "거래";
    }

    /** [S6 H7] updated_by가 있고 created_by와 다르면 그 값, 아니면 null. */
    private static @Nullable Long modifiedByOf(Transaction t) {
        return t.getUpdatedBy() != null && !t.getUpdatedBy().equals(t.getCreatedBy()) ? t.getUpdatedBy() : null;
    }

    /**
     * settlement_status 서버 결정. MVP(A): 전부 NONE (사용자 결정, docs/02-214).
     * 확장 B 에서 공동(visibility PARENTS/FAMILY)→PENDING 으로 전환할 단일 지점.
     */
    private SettlementStatus decideSettlement(Visibility visibility) {
        return SettlementStatus.NONE;
    }

    private @Nullable Visibility parseScope(@Nullable String scope) {
        if (scope == null || scope.isBlank() || scope.equalsIgnoreCase("ALL")) {
            return null;
        }
        return switch (scope.toUpperCase()) {
            case "PRIVATE" -> Visibility.PRIVATE;
            case "PARENTS" -> Visibility.PARENTS;
            default -> throw new BusinessException("scope 는 ALL/PRIVATE/PARENTS 만 허용됩니다.");
        };
    }

    // ---- 응답 매핑 ----

    private TransactionResponse toResponse(Transaction t, ViewerContext v,
                                           Map<Long, Account> accounts, Map<Long, Category> categories,
                                           Map<Long, List<String>> tagNames, @Nullable Long modifiedBy,
                                           @Nullable Integer commentCount) {
        Account src = account(t.getSourceAccountId(), accounts);
        Account tgt = account(t.getTargetAccountId(), accounts);
        LedgerAccessPolicy.EditRole role = policy.editRole(t.getCreatedBy(),
                LedgerAccessPolicy.AccountOwnerInfo.of(src), LedgerAccessPolicy.AccountOwnerInfo.of(tgt), v);
        return new TransactionResponse(
                t.getId(), t.getTransactionType(), t.getAmount(), t.getCurrency(),
                categoryRef(t.getCategoryId(), categories),
                accountRef(src, v), accountRef(tgt, v),
                t.getSubjectPersonId(), t.getVisibility(), t.getSettlementStatus(),
                t.getOccurredAt(), t.getMemo(), t.getCollectionId(),
                tagNames.getOrDefault(t.getId(), List.of()),
                t.getCreatedBy(),
                role != null,
                false, t.isVisibleToGrantees(), List.of(),
                role == null ? null : role.name(), modifiedBy, commentCount);
    }

    /** [S8, architecture/39 K13] 단일 GROUP BY — N+1 금지. 마스킹 행 id 는 애초에 넘기지 않는다(그 행은 null로 응답). */
    private Map<Long, Integer> loadCommentCounts(Long familyId, Collection<Long> transactionIds) {
        if (transactionIds.isEmpty()) {
            return Map.of();
        }
        return commentRepository.countByTargets(familyId, CommentTargetType.TRANSACTION, transactionIds).stream()
                .collect(Collectors.toMap(CommentCountRow::targetId, row -> row.count().intValue()));
    }

    private @Nullable Account account(@Nullable Long id, Map<Long, Account> accounts) {
        return id == null ? null : accounts.get(id);
    }

    /** 결제계좌 표시: 그 계좌를 볼 수 있는 사람에게만(LedgerAccessPolicy.canSee). 삭제·미참조는 null. */
    private TransactionResponse.@Nullable AccountRef accountRef(@Nullable Account a, ViewerContext v) {
        return (a != null && policy.canSee(a, v)) ? new TransactionResponse.AccountRef(a.getId(), a.getName()) : null;
    }

    private TransactionResponse.@Nullable CategoryRef categoryRef(@Nullable Long id, Map<Long, Category> categories) {
        if (id == null) {
            return null;
        }
        Category c = categories.get(id);
        return c == null ? null : new TransactionResponse.CategoryRef(c.getId(), c.getName(), c.getIcon());
    }

    private Map<Long, Account> loadAccounts(Long familyId, Collection<Transaction> txs) {
        List<Long> ids = new ArrayList<>();
        for (Transaction t : txs) {
            if (t.getSourceAccountId() != null) {
                ids.add(t.getSourceAccountId());
            }
            if (t.getTargetAccountId() != null) {
                ids.add(t.getTargetAccountId());
            }
        }
        if (ids.isEmpty()) {
            return Collections.emptyMap(); // null-key getOrDefault 안전 (immutable Map.of() 는 NPE)
        }
        return accountRepository.findByIdInAndFamilyId(ids, familyId).stream()
                .collect(Collectors.toMap(Account::getId, Function.identity()));
    }

    private Map<Long, Category> loadCategories(Long familyId, Collection<Transaction> txs) {
        List<Long> ids = txs.stream().map(Transaction::getCategoryId).filter(java.util.Objects::nonNull).toList();
        if (ids.isEmpty()) {
            return Collections.emptyMap(); // null-key getOrDefault 안전 (immutable Map.of() 는 NPE)
        }
        return categoryRepository.findByIdInAndFamilyId(ids, familyId).stream()
                .collect(Collectors.toMap(Category::getId, Function.identity()));
    }

    /** transactionId → 태그명 목록 (삭제된 태그는 이름 해석 안 됨 → 제외). */
    private Map<Long, List<String>> loadTagNames(Long familyId, Collection<Transaction> txs) {
        List<Long> txIds = txs.stream().map(Transaction::getId).toList();
        if (txIds.isEmpty()) {
            return Collections.emptyMap(); // null-key getOrDefault 안전 (immutable Map.of() 는 NPE)
        }
        List<TransactionTag> links = transactionTagRepository.findByTransactionIdInAndFamilyId(txIds, familyId);
        if (links.isEmpty()) {
            return Collections.emptyMap(); // null-key getOrDefault 안전 (immutable Map.of() 는 NPE)
        }
        Set<Long> tagIds = links.stream().map(TransactionTag::getTagId).collect(Collectors.toSet());
        Map<Long, String> nameByTagId = tagRepository.findByIdInAndFamilyId(tagIds, familyId).stream()
                .collect(Collectors.toMap(Tag::getId, Tag::getName));
        return links.stream()
                .filter(tt -> nameByTagId.containsKey(tt.getTagId()))
                .collect(Collectors.groupingBy(TransactionTag::getTransactionId,
                        Collectors.mapping(tt -> nameByTagId.get(tt.getTagId()), Collectors.toList())));
    }
}
