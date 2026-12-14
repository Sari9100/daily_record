package com.familyos.ledger.history;

import com.familyos.common.error.NotFoundException;
import com.familyos.ledger.access.LedgerAccessPolicy;
import com.familyos.ledger.access.ViewerContext;
import com.familyos.ledger.dto.DeletedTransactionRow;
import com.familyos.ledger.dto.LedgerHistoryRow;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.Category;
import com.familyos.ledger.entity.Transaction;
import com.familyos.ledger.history.dto.LedgerHistoryResponse;
import com.familyos.ledger.history.dto.TransactionHistoryItemResponse;
import com.familyos.ledger.history.dto.TransactionSnapshot;
import com.familyos.ledger.mapper.TransactionRestoreMapper;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.ledger.repository.CategoryRepository;
import com.familyos.ledger.repository.TransactionRepository;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.PersonRepository;
import com.familyos.tag.entity.Tag;
import com.familyos.tag.entity.TransactionTag;
import com.familyos.tag.repository.TagRepository;
import com.familyos.tag.repository.TransactionTagRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 거래 변경 이력(S6, architecture/36 H8·H14·H15). {@code record}는 호출부와 <b>같은 DB 트랜잭션</b>에서
 * 실행된다 — 이력 기록이 실패하면 호출부의 거래 저장도 함께 롤백된다(테스트 §1.4-10, AFTER_COMMIT
 * 알림과는 분리된 별개 메커니즘). 이력 JSON(금액·메모 포함)은 <b>로그에 출력하지 않는다</b>(H10).
 */
@Service
@Transactional(readOnly = true)
public class TransactionHistoryService {

    /** [H8] before_json/after_json의 "이름" 키 — changed_fields 비교에서 제외한다. */
    private static final Set<String> NAME_ONLY_FIELDS =
            Set.of("sourceAccountName", "targetAccountName", "categoryName", "tagNames");

    private final TransactionHistoryRepository historyRepository;
    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final CategoryRepository categoryRepository;
    private final TagRepository tagRepository;
    private final TransactionTagRepository transactionTagRepository;
    private final PersonRepository personRepository;
    private final TransactionRestoreMapper restoreMapper;
    private final LedgerAccessPolicy policy;
    private final ObjectMapper objectMapper;

    public TransactionHistoryService(TransactionHistoryRepository historyRepository,
                                     TransactionRepository transactionRepository,
                                     AccountRepository accountRepository,
                                     CategoryRepository categoryRepository,
                                     TagRepository tagRepository,
                                     TransactionTagRepository transactionTagRepository,
                                     PersonRepository personRepository,
                                     TransactionRestoreMapper restoreMapper,
                                     LedgerAccessPolicy policy,
                                     ObjectMapper objectMapper) {
        this.historyRepository = historyRepository;
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.categoryRepository = categoryRepository;
        this.tagRepository = tagRepository;
        this.transactionTagRepository = transactionTagRepository;
        this.personRepository = personRepository;
        this.restoreMapper = restoreMapper;
        this.policy = policy;
        this.objectMapper = objectMapper;
    }

    // ---- 기록(H8) ----

    /** 현재(alive) 거래 상태의 스냅샷 — 이름(계좌·카테고리·태그)을 지금 시점으로 해석해 담는다. */
    public TransactionSnapshot snapshotOf(Long familyId, Transaction tx) {
        Account source = tx.getSourceAccountId() == null ? null
                : accountRepository.findByIdAndFamilyId(tx.getSourceAccountId(), familyId).orElse(null);
        Account target = tx.getTargetAccountId() == null ? null
                : accountRepository.findByIdAndFamilyId(tx.getTargetAccountId(), familyId).orElse(null);
        Category category = tx.getCategoryId() == null ? null
                : categoryRepository.findByIdAndFamilyId(tx.getCategoryId(), familyId).orElse(null);

        List<TransactionTag> links = tx.getId() == null ? List.of()
                : transactionTagRepository.findByTransactionIdAndFamilyId(tx.getId(), familyId);
        List<Long> tagIds = links.stream().map(TransactionTag::getTagId).toList();
        Map<Long, String> tagNameById = tagIds.isEmpty() ? Map.of()
                : tagRepository.findByIdInAndFamilyId(tagIds, familyId).stream()
                        .collect(Collectors.toMap(Tag::getId, Tag::getName));
        List<String> tagNames = tagIds.stream().map(tagNameById::get).filter(Objects::nonNull).toList();

        return new TransactionSnapshot(
                tx.getTransactionType(), tx.getAmount(), tx.getCurrency(),
                tx.getSourceAccountId(), source == null ? null : source.getName(),
                tx.getTargetAccountId(), target == null ? null : target.getName(),
                tx.getCategoryId(), category == null ? null : category.getName(),
                tx.getSubjectPersonId(), tx.getVisibility(), tx.getOccurredAt(),
                tx.getMemo(), tx.getCollectionId(), tagIds, tagNames, tx.isVisibleToGrantees());
    }

    /**
     * [H8] 이력 1행 기록. CREATE는 before=null, DELETE는 after=null, RESTORE는 before=null(삭제
     * 상태에서 복귀)·after=복원된 스냅샷. UPDATE인데 바뀐 게 없으면(둘 다 null이 아니고 diff가 비면)
     * 기록하지 않는다 — 호출부가 그 경우 changedFields가 비어 있음을 보고 소유자 알림도 건너뛴다.
     *
     * @return 바뀐 값 키 목록(이름 키 제외) — 비어 있으면 UPDATE는 기록되지 않았다는 뜻.
     */
    @Transactional
    public List<String> record(Long familyId, Long transactionId, HistoryAction action,
                               @Nullable Long changedByPersonId, ChangedVia changedVia,
                               @Nullable TransactionSnapshot before, @Nullable TransactionSnapshot after) {
        List<String> changedFields = diff(before, after);
        if (action == HistoryAction.UPDATE && changedFields.isEmpty()) {
            return changedFields;
        }
        String beforeJson = before == null ? null : toJson(before);
        String afterJson = after == null ? null : toJson(after);
        historyRepository.save(new TransactionHistory(familyId, transactionId, action, changedByPersonId,
                changedVia, changedFields.isEmpty() ? null : String.join(",", changedFields), beforeJson, afterJson));
        return changedFields;
    }

    private List<String> diff(@Nullable TransactionSnapshot before, @Nullable TransactionSnapshot after) {
        List<String> changed = new ArrayList<>();
        addIfDiffer(changed, "type", before == null ? null : before.type(), after == null ? null : after.type());
        addIfDiffer(changed, "amount", amountOf(before), amountOf(after));
        addIfDiffer(changed, "currency", before == null ? null : before.currency(), after == null ? null : after.currency());
        addIfDiffer(changed, "sourceAccountId", before == null ? null : before.sourceAccountId(), after == null ? null : after.sourceAccountId());
        addIfDiffer(changed, "targetAccountId", before == null ? null : before.targetAccountId(), after == null ? null : after.targetAccountId());
        addIfDiffer(changed, "categoryId", before == null ? null : before.categoryId(), after == null ? null : after.categoryId());
        addIfDiffer(changed, "subjectPersonId", before == null ? null : before.subjectPersonId(), after == null ? null : after.subjectPersonId());
        addIfDiffer(changed, "visibility", before == null ? null : before.visibility(), after == null ? null : after.visibility());
        addIfDiffer(changed, "occurredAt", before == null ? null : before.occurredAt(), after == null ? null : after.occurredAt());
        addIfDiffer(changed, "memo", before == null ? null : before.memo(), after == null ? null : after.memo());
        addIfDiffer(changed, "collectionId", before == null ? null : before.collectionId(), after == null ? null : after.collectionId());
        addIfDiffer(changed, "tagIds", tagSetOf(before), tagSetOf(after));
        addIfDiffer(changed, "visibleToGrantees", before == null ? null : before.visibleToGrantees(), after == null ? null : after.visibleToGrantees());
        return changed;
    }

    private static @Nullable BigDecimal amountOf(@Nullable TransactionSnapshot s) {
        return s == null ? null : s.amount();
    }

    private static @Nullable Set<Long> tagSetOf(@Nullable TransactionSnapshot s) {
        return s == null ? null : Set.copyOf(s.tagIds());
    }

    /** amount 는 스케일 차이(50000 vs 50000.00)를 "다름"으로 보지 않게 compareTo 로 비교한다. */
    private static void addIfDiffer(List<String> changed, String field, @Nullable Object a, @Nullable Object b) {
        boolean differ;
        if (a instanceof BigDecimal ba && b instanceof BigDecimal bb) {
            differ = ba.compareTo(bb) != 0;
        } else if (a instanceof BigDecimal ba && b == null) {
            differ = true;
        } else if (a == null && b instanceof BigDecimal) {
            differ = true;
        } else {
            differ = !Objects.equals(a, b);
        }
        if (differ) {
            changed.add(field);
        }
    }

    private String toJson(TransactionSnapshot snapshot) {
        return objectMapper.writeValueAsString(snapshot);
    }

    // ---- 조회(H14·H15) ----

    /** [H14] 단건 이력 — 작성자 또는 H2 소유자만, 삭제된 거래도 조회한다. 그 외 404. 시각 오름차순. */
    public List<TransactionHistoryItemResponse> historyFor(Long id) {
        ViewerContext v = policy.viewer();
        Long familyId = v.familyId();

        Long createdBy;
        LedgerAccessPolicy.AccountOwnerInfo src;
        LedgerAccessPolicy.AccountOwnerInfo tgt;

        Transaction alive = transactionRepository.findByIdAndFamilyId(id, familyId).orElse(null);
        if (alive != null) {
            createdBy = alive.getCreatedBy();
            src = LedgerAccessPolicy.AccountOwnerInfo.of(
                    alive.getSourceAccountId() == null ? null : accountRepository.findByIdAndFamilyId(alive.getSourceAccountId(), familyId).orElse(null));
            tgt = LedgerAccessPolicy.AccountOwnerInfo.of(
                    alive.getTargetAccountId() == null ? null : accountRepository.findByIdAndFamilyId(alive.getTargetAccountId(), familyId).orElse(null));
        } else {
            DeletedTransactionRow row = restoreMapper.findDeletedTransaction(familyId, id);
            if (row == null) {
                throw NotFoundException.of("거래", id);
            }
            createdBy = row.createdBy();
            src = row.sourceOwnerType() == null ? null
                    : new LedgerAccessPolicy.AccountOwnerInfo(row.sourceOwnerType(), row.sourceOwnerPersonId());
            tgt = row.targetOwnerType() == null ? null
                    : new LedgerAccessPolicy.AccountOwnerInfo(row.targetOwnerType(), row.targetOwnerPersonId());
        }

        if (policy.editRole(createdBy, src, tgt, v) == null) {
            throw NotFoundException.of("거래", id);
        }

        List<TransactionHistory> rows = historyRepository.findByFamilyIdAndTransactionIdOrderByChangedAtAsc(familyId, id);
        Map<Long, String> names = resolveNames(rows);
        return rows.stream().map(h -> toItemResponse(h, names, familyId, v)).toList();
    }

    private Map<Long, String> resolveNames(List<TransactionHistory> rows) {
        Set<Long> ids = rows.stream().map(TransactionHistory::getChangedByPersonId)
                .filter(Objects::nonNull).collect(Collectors.toCollection(LinkedHashSet::new));
        if (ids.isEmpty()) {
            return Map.of();
        }
        return personRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Person::getId, Person::getName));
    }

    private TransactionHistoryItemResponse toItemResponse(TransactionHistory h, Map<Long, String> names,
                                                           Long familyId, ViewerContext v) {
        Long changedBy = h.getChangedByPersonId();
        TransactionHistoryItemResponse.ChangedByRef ref = changedBy == null ? null
                : new TransactionHistoryItemResponse.ChangedByRef(changedBy, names.getOrDefault(changedBy, "가족"));
        List<String> fields = h.getChangedFields() == null || h.getChangedFields().isBlank()
                ? List.of() : List.of(h.getChangedFields().split(","));
        return new TransactionHistoryItemResponse(h.getAction().name(), ref, h.getChangedVia().name(),
                h.getChangedAt(), fields,
                readJsonMasked(h.getBeforeJson(), familyId, v), readJsonMasked(h.getAfterJson(), familyId, v));
    }

    private @Nullable JsonNode readJson(@Nullable String json) {
        return json == null ? null : objectMapper.readTree(json);
    }

    /**
     * [problems/32 B1] 스냅샷의 sourceAccountName·targetAccountName 은 기록 시점 이름이라 열람 권한을
     * 반영하지 않는다 — 거래 상세(`TransactionService.accountRef`)와 똑같이, 지금 보는 사람이
     * {@code policy.canSee} 못 하거나 그 계좌가 더 이상 alive 가 아니면 이름만 가린다(id는 유지).
     */
    private @Nullable JsonNode readJsonMasked(@Nullable String json, Long familyId, ViewerContext v) {
        JsonNode node = readJson(json);
        if (!(node instanceof ObjectNode obj)) {
            return node;
        }
        maskAccountName(obj, familyId, v, "sourceAccountId", "sourceAccountName");
        maskAccountName(obj, familyId, v, "targetAccountId", "targetAccountName");
        return obj;
    }

    private void maskAccountName(ObjectNode obj, Long familyId, ViewerContext v, String idField, String nameField) {
        JsonNode idNode = obj.get(idField);
        if (idNode == null || idNode.isNull()) {
            return;
        }
        Account account = accountRepository.findByIdAndFamilyId(idNode.asLong(), familyId).orElse(null);
        if (account == null || !policy.canSee(account, v)) {
            obj.putNull(nameField);
        }
    }

    /** [H15] 변경 내역 목록. 기본 30, 최대 50. */
    public List<LedgerHistoryResponse> historyList(@Nullable Long cursor, @Nullable Integer limit) {
        ViewerContext v = policy.viewer();
        int size = (limit == null || limit <= 0) ? 30 : Math.min(limit, 50);
        List<LedgerHistoryRow> rows = restoreMapper.searchHistory(v.familyId(), v.personId(), v.isParent(), cursor, size);
        Map<Long, String> names = rows.stream().map(LedgerHistoryRow::changedByPersonId)
                .filter(Objects::nonNull).distinct()
                .collect(Collectors.toMap(id -> id, id -> personRepository.findById(id).map(Person::getName).orElse("가족")));
        return rows.stream().map(r -> toHistoryResponse(r, names, v)).toList();
    }

    /** [UX-7 U7] before/after는 단건 이력과 같은 {@link #readJsonMasked}로 계좌 이름을 가린 뒤 담는다. */
    private LedgerHistoryResponse toHistoryResponse(LedgerHistoryRow r, Map<Long, String> names, ViewerContext v) {
        LedgerHistoryResponse.ChangedByRef ref = r.changedByPersonId() == null ? null
                : new LedgerHistoryResponse.ChangedByRef(r.changedByPersonId(), names.getOrDefault(r.changedByPersonId(), "가족"));
        List<String> fields = r.changedFields() == null || r.changedFields().isBlank()
                ? List.of() : List.of(r.changedFields().split(","));
        LedgerHistoryResponse.Summary summary = new LedgerHistoryResponse.Summary(r.memo(), r.categoryName(), r.amount(), r.occurredAt());
        return new LedgerHistoryResponse(r.historyId(), r.transactionId(), r.action().name(), ref,
                r.changedAt(), fields, summary, r.canRestore(),
                readJsonMasked(r.beforeJson(), v.familyId(), v), readJsonMasked(r.afterJson(), v.familyId(), v));
    }
}
