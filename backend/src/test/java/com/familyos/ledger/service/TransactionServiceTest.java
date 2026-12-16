package com.familyos.ledger.service;

import com.familyos.comment.repository.CommentRepository;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.common.security.VisibilityGuard;
import com.familyos.common.web.PageResponse;
import com.familyos.ledger.access.LedgerAccessPolicy;
import com.familyos.ledger.access.ViewerContext;
import com.familyos.ledger.dto.TransactionRequest;
import com.familyos.ledger.dto.TransactionResponse;
import com.familyos.ledger.dto.TransactionRow;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.AssetType;
import com.familyos.ledger.entity.Category;
import com.familyos.ledger.entity.CategoryType;
import com.familyos.ledger.entity.SettlementStatus;
import com.familyos.ledger.entity.Transaction;
import com.familyos.ledger.entity.TransactionSource;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.history.TransactionHistoryService;
import com.familyos.ledger.history.dto.TransactionSnapshot;
import com.familyos.ledger.mapper.TransactionQueryMapper;
import com.familyos.ledger.mapper.TransactionRestoreMapper;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.ledger.repository.CategoryRepository;
import com.familyos.ledger.repository.TransactionRepository;
import com.familyos.person.repository.FamilyMembershipRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * TransactionService 핵심 규칙: 거래유형-계좌 / visibility / alive 검증 / settlement 서버결정 /
 * S2(architecture/17) 거래 열람 통합 — list/get/toResponse/update(O1) 연동.
 */
@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    private static final Long FAMILY_ID = 1L;
    private static final Long ME = 1L;
    private static final Long OTHER_PARENT = 2L;
    private static final Long CHILD = 3L;

    @Mock TransactionRepository transactionRepository;
    @Mock AccountRepository accountRepository;
    @Mock CategoryRepository categoryRepository;
    @Mock com.familyos.collection.repository.CollectionRepository collectionRepository;
    @Mock FamilyMembershipRepository membershipRepository;
    @Mock com.familyos.tag.repository.TagRepository tagRepository;
    @Mock com.familyos.tag.repository.TransactionTagRepository transactionTagRepository;
    @Mock VisibilityGuard visibilityGuard;
    @Mock com.familyos.common.audit.SoftDeleteSupport softDeleteSupport;
    @Mock LedgerAccessPolicy policy;
    @Mock TransactionQueryMapper queryMapper;
    @Mock TransactionRestoreMapper restoreMapper;
    @Mock LedgerLimitService limitService;
    @Mock TransactionHistoryService historyService;
    @Mock org.springframework.context.ApplicationEventPublisher eventPublisher;
    @Mock CommentRepository commentRepository;

    TransactionService service;

    /** 기본 뷰어: 부모, 자녀 없음. 개별 테스트가 필요시 policy.viewer() 를 다시 stub 한다. */
    private static final ViewerContext DEFAULT_VIEWER =
            new ViewerContext(ME, FAMILY_ID, true, Set.of(ME), Set.of(), Set.of(), Map.of());

    /** editRole·history 는 mock 이라 기본은 null/NPE 유발 — AUTHOR·빈 스냅샷으로 기본값을 깔아준다. */
    private static final TransactionSnapshot DEFAULT_SNAPSHOT = new TransactionSnapshot(
            TransactionType.EXPENSE, new BigDecimal("1000"), "KRW", null, null, null, null, null, null,
            null, Visibility.PRIVATE, Instant.parse("2026-06-19T08:30:00Z"), null, null, List.of(), List.of(), false);

    @BeforeEach
    void setUp() {
        service = new TransactionService(transactionRepository, accountRepository, categoryRepository,
                collectionRepository, membershipRepository, tagRepository, transactionTagRepository,
                visibilityGuard, softDeleteSupport, policy, queryMapper, restoreMapper, limitService,
                historyService, eventPublisher, commentRepository);
        FamilyContext.set(new AuthUser(ME, 10L, FAMILY_ID, FamilyRole.PARENT));
        lenient().when(policy.viewer()).thenReturn(DEFAULT_VIEWER);
        // [S6] 기존(S5 이전) 테스트는 전부 "작성자 본인" 시나리오 — editRole 은 기본 AUTHOR.
        lenient().when(policy.editRole(any(), any(), any(), any())).thenReturn(LedgerAccessPolicy.EditRole.AUTHOR);
        lenient().when(historyService.snapshotOf(any(), any())).thenReturn(DEFAULT_SNAPSHOT);
        lenient().when(historyService.record(any(), any(), any(), any(), any(), any(), any())).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private TransactionRequest req(TransactionType type, Visibility vis,
                                   Long source, Long target, Long categoryId) {
        return new TransactionRequest(type, new BigDecimal("50000"), "KRW",
                source, target, categoryId, null, vis, Instant.parse("2026-06-19T08:30:00Z"), "메모", null, null, null);
    }

    private Account account(AccountOwnerType ownerType, Long ownerPersonId) {
        return new Account(FAMILY_ID, "계좌", AssetType.BANK, ownerType, ownerPersonId, Visibility.PRIVATE);
    }

    private Account accountWithId(Long id, AccountOwnerType ownerType, Long ownerPersonId) {
        Account a = account(ownerType, ownerPersonId);
        ReflectionTestUtils.setField(a, "id", id);
        return a;
    }

    private Transaction txWithId(Long id, TransactionType type, Long source, Long target, Long createdBy) {
        Transaction t = new Transaction(FAMILY_ID, type, new BigDecimal("1000"), "KRW",
                source, target, null, null, Visibility.PRIVATE, SettlementStatus.NONE,
                Instant.parse("2026-06-19T08:30:00Z"), null, null, TransactionSource.MANUAL, false);
        ReflectionTestUtils.setField(t, "id", id);
        ReflectionTestUtils.setField(t, "createdBy", createdBy);
        return t;
    }

    // ---- 거래유형-계좌 / visibility / alive (기존) ----

    @Test
    void EXPENSE_는_출금계좌가_없으면_422() {
        assertThatThrownBy(() -> service.create(req(TransactionType.EXPENSE, Visibility.PRIVATE, null, null, null)))
                .isInstanceOf(BusinessException.class);
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void EXPENSE_에_입금계좌가_있으면_422() {
        lenient().when(accountRepository.findByIdAndFamilyId(any(), any())).thenReturn(Optional.of(account(AccountOwnerType.FAMILY, null)));
        assertThatThrownBy(() -> service.create(req(TransactionType.EXPENSE, Visibility.PRIVATE, 5L, 6L, null)))
                .isInstanceOf(BusinessException.class);
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void INCOME_는_입금계좌가_없으면_422() {
        assertThatThrownBy(() -> service.create(req(TransactionType.INCOME, Visibility.PRIVATE, null, null, null)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void TRANSFER_는_출금입금이_같으면_422() {
        assertThatThrownBy(() -> service.create(req(TransactionType.TRANSFER, Visibility.PRIVATE, 5L, 5L, null)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void 가계부는_SHARED_PERSONAL_금지_422() {
        assertThatThrownBy(() -> service.create(req(TransactionType.EXPENSE, Visibility.SHARED_PERSONAL, 5L, null, null)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void 삭제되었거나_타가족_계좌_참조시_422() {
        when(accountRepository.findByIdAndFamilyId(5L, FAMILY_ID)).thenReturn(Optional.empty()); // alive 아님
        assertThatThrownBy(() -> service.create(req(TransactionType.EXPENSE, Visibility.PRIVATE, 5L, null, null)))
                .isInstanceOf(BusinessException.class);
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void 삭제되었거나_없는_태그_연결시_422() {
        when(accountRepository.findByIdAndFamilyId(5L, FAMILY_ID)).thenReturn(Optional.of(account(AccountOwnerType.PERSON, 1L)));
        when(tagRepository.findByIdInAndFamilyId(any(), any())).thenReturn(List.of()); // 요청 태그 중 alive 0개
        TransactionRequest withTag = new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("1000"), "KRW",
                5L, null, null, null, Visibility.PRIVATE, Instant.parse("2026-06-19T08:30:00Z"), null, null, null, List.of(7L));

        assertThatThrownBy(() -> service.create(withTag)).isInstanceOf(BusinessException.class);
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void 정상_EXPENSE_생성시_settlement_는_항상_NONE() {
        when(accountRepository.findByIdAndFamilyId(5L, FAMILY_ID)).thenReturn(Optional.of(account(AccountOwnerType.PERSON, 1L)));
        when(categoryRepository.findByIdAndFamilyId(3L, FAMILY_ID)).thenReturn(Optional.of(
                new Category(FAMILY_ID, "식비", CategoryType.EXPENSE, null, false)));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        // 공동(PARENTS)이라도 MVP 규칙상 NONE 이어야 한다
        TransactionResponse res = service.create(req(TransactionType.EXPENSE, Visibility.PARENTS, 5L, null, 3L));

        assertThat(res.settlementStatus()).isEqualTo(SettlementStatus.NONE);
        assertThat(res.visibility()).isEqualTo(Visibility.PARENTS);
    }

    // ---- LedgerAccessPolicy 연동 ----

    @Test
    void create_TRANSFER시_source_target_각각_assertUsable_호출() {
        Account src = account(AccountOwnerType.PERSON, 1L);
        Account tgt = account(AccountOwnerType.FAMILY, null);
        when(accountRepository.findByIdAndFamilyId(5L, FAMILY_ID)).thenReturn(Optional.of(src));
        when(accountRepository.findByIdAndFamilyId(6L, FAMILY_ID)).thenReturn(Optional.of(tgt));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        service.create(req(TransactionType.TRANSFER, Visibility.PRIVATE, 5L, 6L, null));

        verify(policy).assertUsable(eq(src), eq(TransactionType.TRANSFER), eq(true), any());
        verify(policy).assertUsable(eq(tgt), eq(TransactionType.TRANSFER), eq(false), any());
    }

    @Test
    void create_ACCOUNT_NOT_USABLE_예외는_그대로_전파된다() {
        Account src = account(AccountOwnerType.PERSON, 99L); // 타인 소유
        when(accountRepository.findByIdAndFamilyId(5L, FAMILY_ID)).thenReturn(Optional.of(src));
        doThrow(com.familyos.common.error.BusinessException.withReason(
                        com.familyos.ledger.access.LedgerRejectReason.ACCOUNT_NOT_USABLE, "이 계좌는 사용할 수 없어요."))
                .when(policy).assertUsable(any(), any(), anyBoolean(), any());

        assertThatThrownBy(() -> service.create(req(TransactionType.EXPENSE, Visibility.PRIVATE, 5L, null, null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(com.familyos.ledger.access.LedgerRejectReason.ACCOUNT_NOT_USABLE);
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void update_계좌_미변경시_assertUsable_미호출_변경시_호출() {
        Transaction existing = new Transaction(FAMILY_ID, TransactionType.EXPENSE, new BigDecimal("1000"), "KRW",
                5L, null, null, null, Visibility.PRIVATE, SettlementStatus.NONE,
                Instant.parse("2026-06-19T08:30:00Z"), null, null, TransactionSource.MANUAL, false);
        when(transactionRepository.findByIdAndFamilyId(1L, FAMILY_ID)).thenReturn(Optional.of(existing));
        Account acc5 = account(AccountOwnerType.PERSON, 1L);
        when(accountRepository.findByIdAndFamilyId(5L, FAMILY_ID)).thenReturn(Optional.of(acc5));

        // 계좌 미변경(동일 sourceAccountId=5L), 유형도 미변경
        service.update(1L, req(TransactionType.EXPENSE, Visibility.PRIVATE, 5L, null, null));
        verify(policy, never()).assertUsable(any(), any(), anyBoolean(), any());

        // 계좌 변경(sourceAccountId 5L → 7L)
        Account acc7 = account(AccountOwnerType.PERSON, 1L);
        when(accountRepository.findByIdAndFamilyId(7L, FAMILY_ID)).thenReturn(Optional.of(acc7));
        service.update(1L, req(TransactionType.EXPENSE, Visibility.PRIVATE, 7L, null, null));

        ArgumentCaptor<Account> captor = ArgumentCaptor.forClass(Account.class);
        verify(policy, times(1)).assertUsable(captor.capture(), eq(TransactionType.EXPENSE), eq(true), any());
        assertThat(captor.getValue()).isSameAs(acc7);
    }

    /** problems/13 O1: 계좌 id는 그대로여도 거래유형이 바뀌면 그 계좌의 사용 권한을 다시 검증해야 한다. */
    @Test
    void update_거래유형만_바뀌어도_대상계좌_사용권한을_재검증한다_O1() {
        // 기존: TRANSFER(부모 소유 source=5L → 자녀 소유 target=6L, 용돈 지급 시나리오)
        Transaction existing = new Transaction(FAMILY_ID, TransactionType.TRANSFER, new BigDecimal("1000"), "KRW",
                5L, 6L, null, null, Visibility.PRIVATE, SettlementStatus.NONE,
                Instant.parse("2026-06-19T08:30:00Z"), null, null, TransactionSource.MANUAL, false);
        when(transactionRepository.findByIdAndFamilyId(1L, FAMILY_ID)).thenReturn(Optional.of(existing));
        Account tgt = account(AccountOwnerType.PERSON, CHILD); // 자녀 소유 계좌, id 는 그대로 6L
        when(accountRepository.findByIdAndFamilyId(6L, FAMILY_ID)).thenReturn(Optional.of(tgt));
        // [S6] editRole 판정용 — 기존 거래의 source(5L) 계좌도 조회된다(이 테스트는 그 결과를 쓰지 않음).
        lenient().when(accountRepository.findByIdAndFamilyId(5L, FAMILY_ID)).thenReturn(Optional.empty());

        // TRANSFER(target=6L) → INCOME(target=6L): 계좌 id는 안 바뀌지만 유형이 바뀜
        TransactionRequest incomeReq = new TransactionRequest(TransactionType.INCOME, new BigDecimal("1000"), "KRW",
                null, 6L, null, null, Visibility.PRIVATE, Instant.parse("2026-06-19T08:30:00Z"),
                null, null, null, null);

        service.update(1L, incomeReq);

        verify(policy).assertUsable(eq(tgt), eq(TransactionType.INCOME), eq(false), any());
    }

    // ---- S2(architecture/17): list() — MyBatis TransactionQueryMapper 연동 ----

    @Test
    void list_queryMapper_결과_순서와_총건수를_그대로_반영한다() {
        Instant occurredAt = Instant.parse("2026-06-19T08:30:00Z");
        when(queryMapper.searchRows(any(), any(), anyBoolean(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), anyLong(), anyInt()))
                .thenReturn(List.of(
                        new TransactionRow(20L, occurredAt, false),
                        new TransactionRow(10L, occurredAt, false))); // 역순 반환
        when(queryMapper.countSearch(any(), any(), anyBoolean(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any()))
                .thenReturn(2L);
        Transaction t20 = txWithId(20L, TransactionType.EXPENSE, 5L, null, ME);
        Transaction t10 = txWithId(10L, TransactionType.EXPENSE, 5L, null, ME);
        // 리포지토리가 다른 순서로 반환해도 ids 순서를 따라야 한다
        when(transactionRepository.findAllById(List.of(20L, 10L))).thenReturn(List.of(t10, t20));

        PageResponse<TransactionResponse> res = service.list(
                null, null, null, null, null, null, null, null, null, 0, 20);

        assertThat(res.content()).extracting(TransactionResponse::id).containsExactly(20L, 10L);
        assertThat(res.totalElements()).isEqualTo(2L);
    }

    @Test
    void list_MEMBER_view는_부모만_허용된다() {
        ViewerContext childViewer = new ViewerContext(CHILD, FAMILY_ID, false,
                Set.of(ME, OTHER_PARENT), Set.of(CHILD), Set.of(CHILD), Map.of());
        when(policy.viewer()).thenReturn(childViewer);

        assertThatThrownBy(() -> service.list(null, null, null, null, null, null, null,
                "MEMBER", OTHER_PARENT, 0, 20))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void list_MEMBER_view의_memberId가_가족구성원이_아니면_422() {
        ViewerContext parentViewer = new ViewerContext(ME, FAMILY_ID, true,
                Set.of(ME, OTHER_PARENT), Set.of(CHILD), Set.of(CHILD), Map.of());
        when(policy.viewer()).thenReturn(parentViewer);

        assertThatThrownBy(() -> service.list(null, null, null, null, null, null, null,
                "MEMBER", 999L, 0, 20))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void list_ALL_view는_null로_정규화된다() {
        when(queryMapper.searchRows(any(), any(), anyBoolean(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), isNull(), any(), anyLong(), anyInt()))
                .thenReturn(List.of());
        when(queryMapper.countSearch(any(), any(), anyBoolean(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), isNull(), any()))
                .thenReturn(0L);
        when(transactionRepository.findAllById(List.of())).thenReturn(List.of());

        PageResponse<TransactionResponse> res = service.list(
                null, null, null, null, null, null, null, "ALL", null, 0, 20);

        assertThat(res.content()).isEmpty();
    }

    // ---- S2: get() — 단건 조회 ----

    @Test
    void get_권한밖이면_404로_숨긴다() {
        when(queryMapper.findVisibleRow(any(), any(), anyBoolean(), any(), any(), any(), eq(1L))).thenReturn(null);

        assertThatThrownBy(() -> service.get(1L)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void get_권한범위면_canEdit과_createdBy를_포함해_반환한다() {
        when(queryMapper.findVisibleRow(any(), any(), anyBoolean(), any(), any(), any(), eq(1L)))
                .thenReturn(new TransactionRow(1L, Instant.parse("2026-06-19T08:30:00Z"), false));
        Transaction tx = txWithId(1L, TransactionType.EXPENSE, 5L, null, OTHER_PARENT); // 내가 아닌 배우자가 작성
        when(transactionRepository.findByIdAndFamilyId(1L, FAMILY_ID)).thenReturn(Optional.of(tx));
        // [S6] 이 테스트는 "작성자도 소유자도 아님"을 검증하므로 기본 AUTHOR stub 을 덮어쓴다.
        when(policy.editRole(eq(OTHER_PARENT), any(), any(), any())).thenReturn(null);

        TransactionResponse res = service.get(1L);

        assertThat(res.id()).isEqualTo(1L);
        assertThat(res.createdBy()).isEqualTo(OTHER_PARENT);
        assertThat(res.canEdit()).isFalse(); // 작성자 본인만 수정 가능
    }

    // ---- S2: 결제계좌 표시는 LedgerAccessPolicy.canSee 기준 ----

    @Test
    void 계좌표시는_canSee가_false면_마스킹된다() {
        Account src = accountWithId(5L, AccountOwnerType.PERSON, 99L);
        when(accountRepository.findByIdAndFamilyId(5L, FAMILY_ID)).thenReturn(Optional.of(src));
        when(accountRepository.findByIdInAndFamilyId(List.of(5L), FAMILY_ID)).thenReturn(List.of(src));
        when(policy.canSee(eq(src), any())).thenReturn(false);
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        TransactionResponse res = service.create(req(TransactionType.EXPENSE, Visibility.PRIVATE, 5L, null, null));

        assertThat(res.sourceAccount()).isNull();
    }

    @Test
    void 계좌표시는_canSee가_true면_노출된다() {
        Account src = accountWithId(5L, AccountOwnerType.PERSON, ME);
        when(accountRepository.findByIdAndFamilyId(5L, FAMILY_ID)).thenReturn(Optional.of(src));
        when(accountRepository.findByIdInAndFamilyId(List.of(5L), FAMILY_ID)).thenReturn(List.of(src));
        when(policy.canSee(eq(src), any())).thenReturn(true);
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        TransactionResponse res = service.create(req(TransactionType.EXPENSE, Visibility.PRIVATE, 5L, null, null));

        assertThat(res.sourceAccount()).isNotNull();
        assertThat(res.sourceAccount().name()).isEqualTo("계좌");
    }

    // ---- [S3, architecture/25 §3.5·§6-4] visibleToGrantees ----

    private TransactionRequest reqWithVisibleToGrantees(Boolean visibleToGrantees) {
        return new TransactionRequest(TransactionType.EXPENSE, new BigDecimal("50000"), "KRW",
                5L, null, null, null, Visibility.PRIVATE, Instant.parse("2026-06-19T08:30:00Z"),
                "메모", null, null, null, visibleToGrantees);
    }

    @Test
    void visibleToGrantees_true면_policy_검증을_호출한다() {
        Account src = account(AccountOwnerType.PERSON, ME);
        when(accountRepository.findByIdAndFamilyId(5L, FAMILY_ID)).thenReturn(Optional.of(src));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        service.create(reqWithVisibleToGrantees(true));

        verify(policy).assertCanSetVisibleToGrantees(eq(TransactionType.EXPENSE), eq(src), any());
    }

    @Test
    void visibleToGrantees_false_또는_없으면_policy_검증을_호출하지_않는다() {
        Account src = account(AccountOwnerType.PERSON, ME);
        when(accountRepository.findByIdAndFamilyId(5L, FAMILY_ID)).thenReturn(Optional.of(src));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        service.create(reqWithVisibleToGrantees(false));
        service.create(reqWithVisibleToGrantees(null));

        verify(policy, never()).assertCanSetVisibleToGrantees(any(), any(), any());
    }

    @Test
    void visibleToGrantees_검증_실패시_예외가_그대로_전파된다() {
        Account src = account(AccountOwnerType.PERSON, ME);
        when(accountRepository.findByIdAndFamilyId(5L, FAMILY_ID)).thenReturn(Optional.of(src));
        doThrow(BusinessException.withReason(
                com.familyos.ledger.access.LedgerRejectReason.VISIBILITY_NOT_ALLOWED, "안 돼요."))
                .when(policy).assertCanSetVisibleToGrantees(any(), any(), any());

        assertThatThrownBy(() -> service.create(reqWithVisibleToGrantees(true)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(com.familyos.ledger.access.LedgerRejectReason.VISIBILITY_NOT_ALLOWED);
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void 저장된_거래의_visibleToGrantees_값이_응답에_반영된다() {
        Account src = account(AccountOwnerType.PERSON, ME);
        when(accountRepository.findByIdAndFamilyId(5L, FAMILY_ID)).thenReturn(Optional.of(src));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        TransactionResponse res = service.create(reqWithVisibleToGrantees(true));

        assertThat(res.visibleToGrantees()).isTrue();
        assertThat(res.masked()).isFalse();
    }
}
