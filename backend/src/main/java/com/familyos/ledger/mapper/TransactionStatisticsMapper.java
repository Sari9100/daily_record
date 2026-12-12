package com.familyos.ledger.mapper;

import com.familyos.ledger.dto.AccountSpending;
import com.familyos.ledger.dto.ActorStat;
import com.familyos.ledger.dto.CategoryStat;
import com.familyos.ledger.dto.DayExpense;
import com.familyos.ledger.dto.MonthStat;
import com.familyos.ledger.dto.StatTotals;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * 가계부 통계 — MyBatis (집계는 JPA 금지 영역).
 *
 * <p><b>★ 멀티테넌트/soft-delete 함정</b>: Hibernate @Filter·@SoftDelete 가 적용되지 않으므로
 * 모든 쿼리 WHERE 에 {@code family_id = #{familyId}} 와 {@code deleted_at IS NULL} 을 직접 명시한다.
 * 또한 통계에서 <b>TRANSFER 는 제외</b>하고, 거래 열람 조건은 {@code LedgerAccessFragments.txVisible}
 * 한 곳(S2, architecture/17)을 include 한다.
 *
 * @param scope    보기 필터 visibility (null=ALL). 권한 범위 내 추가 제한.
 * @param zoneOffset 뷰어 timezone offset("+09:00" 등) — 월 그룹을 로컬 기준으로.
 * @param parentIds R5(FAMILY) 형제 간 비공개 판정용 부모 id 집합.
 * @param openChildIds R3(부모 자동 열람) 공개한 자녀 id 집합.
 * @param viewAllAccountIds [S3] R4 전체 열람 공유 계좌 id 집합(architecture/25) — txVisible 이 내부에서
 *                           참조하므로 모든 메서드에 넘겨야 한다. 통계는 마스킹 행을 포함하지 않는다
 *                           (txVisible 만 쓰므로 자동으로 제외됨).
 * @param basis    [S4] "ACCOUNT_OWNER"|"ACTOR"|null(레거시, 조건 미적용).
 * @param subjectId [S4] basis 기준 집계 대상 person id. basis 가 null 이어도 바인딩은 필요하므로 뷰어 id 등
 *                   널 아닌 값을 넘긴다(서비스가 응답에서 버림).
 */
@Mapper
public interface TransactionStatisticsMapper {

    StatTotals selectTotals(@Param("familyId") Long familyId,
                            @Param("personId") Long personId,
                            @Param("isParent") boolean isParent,
                            @Param("parentIds") Collection<Long> parentIds,
                            @Param("openChildIds") Collection<Long> openChildIds,
                            @Param("viewAllAccountIds") Collection<Long> viewAllAccountIds,
                            @Param("from") @Nullable Instant from,
                            @Param("to") @Nullable Instant to,
                            @Param("scope") @Nullable String scope,
                            @Param("basis") @Nullable String basis,
                            @Param("subjectId") Long subjectId);

    List<CategoryStat> selectByCategory(@Param("familyId") Long familyId,
                                        @Param("personId") Long personId,
                                        @Param("isParent") boolean isParent,
                                        @Param("parentIds") Collection<Long> parentIds,
                                        @Param("openChildIds") Collection<Long> openChildIds,
                                        @Param("viewAllAccountIds") Collection<Long> viewAllAccountIds,
                                        @Param("from") @Nullable Instant from,
                                        @Param("to") @Nullable Instant to,
                                        @Param("scope") @Nullable String scope,
                                        @Param("basis") @Nullable String basis,
                                        @Param("subjectId") Long subjectId);

    List<MonthStat> selectByMonth(@Param("familyId") Long familyId,
                                  @Param("personId") Long personId,
                                  @Param("isParent") boolean isParent,
                                  @Param("parentIds") Collection<Long> parentIds,
                                  @Param("openChildIds") Collection<Long> openChildIds,
                                  @Param("viewAllAccountIds") Collection<Long> viewAllAccountIds,
                                  @Param("from") @Nullable Instant from,
                                  @Param("to") @Nullable Instant to,
                                  @Param("scope") @Nullable String scope,
                                  @Param("zoneOffset") String zoneOffset,
                                  @Param("basis") @Nullable String basis,
                                  @Param("subjectId") Long subjectId);

    /** [S4] EXPENSE·출금 계좌 FAMILY 합계. basis·subject 와 무관(기간·scope·열람 규칙만). */
    BigDecimal selectFamilyAccountSpending(@Param("familyId") Long familyId,
                                           @Param("personId") Long personId,
                                           @Param("isParent") boolean isParent,
                                           @Param("parentIds") Collection<Long> parentIds,
                                           @Param("openChildIds") Collection<Long> openChildIds,
                                           @Param("viewAllAccountIds") Collection<Long> viewAllAccountIds,
                                           @Param("from") @Nullable Instant from,
                                           @Param("to") @Nullable Instant to,
                                           @Param("scope") @Nullable String scope);

    /** [S4] "누가 썼나" — basis 집합의 EXPENSE 를 작성자로 묶음. basis 가 null 이면 서비스가 호출하지 않는다. */
    List<ActorStat> selectByActor(@Param("familyId") Long familyId,
                                  @Param("personId") Long personId,
                                  @Param("isParent") boolean isParent,
                                  @Param("parentIds") Collection<Long> parentIds,
                                  @Param("openChildIds") Collection<Long> openChildIds,
                                  @Param("viewAllAccountIds") Collection<Long> viewAllAccountIds,
                                  @Param("from") @Nullable Instant from,
                                  @Param("to") @Nullable Instant to,
                                  @Param("scope") @Nullable String scope,
                                  @Param("basis") @Nullable String basis,
                                  @Param("subjectId") Long subjectId);

    /** [UX-4] 계좌별 이번 달 지출(W2) — basis·scope 무관, 열람 규칙(txVisible)만 적용. */
    List<AccountSpending> selectSpendingByAccount(@Param("familyId") Long familyId,
                                                   @Param("personId") Long personId,
                                                   @Param("isParent") boolean isParent,
                                                   @Param("parentIds") Collection<Long> parentIds,
                                                   @Param("openChildIds") Collection<Long> openChildIds,
                                                   @Param("viewAllAccountIds") Collection<Long> viewAllAccountIds,
                                                   @Param("from") Instant from,
                                                   @Param("to") Instant to);

    /** [R-b V8] 날짜별 지출 — baseFilter(열람+TRANSFER 제외+basis) 재사용. 지출이 있는 날만. */
    List<DayExpense> selectExpenseByDay(@Param("familyId") Long familyId,
                                        @Param("personId") Long personId,
                                        @Param("isParent") boolean isParent,
                                        @Param("parentIds") Collection<Long> parentIds,
                                        @Param("openChildIds") Collection<Long> openChildIds,
                                        @Param("viewAllAccountIds") Collection<Long> viewAllAccountIds,
                                        @Param("from") Instant from,
                                        @Param("to") Instant to,
                                        @Param("scope") @Nullable String scope,
                                        @Param("zoneOffset") String zoneOffset,
                                        @Param("basis") @Nullable String basis,
                                        @Param("subjectId") Long subjectId);
}
