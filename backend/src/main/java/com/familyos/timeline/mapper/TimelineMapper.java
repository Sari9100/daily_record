package com.familyos.timeline.mapper;

import com.familyos.timeline.dto.TimelineRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

/**
 * 통합 타임라인 — MyBatis (다중 테이블 날짜축 병합은 JPA 금지 영역).
 *
 * <p><b>★ 함정</b>: Hibernate @Filter·@SoftDelete 미적용 → 모든 서브쿼리 WHERE 에 family_id·deleted_at 직접 명시.
 * 일정·기록·사진 분기는 도메인별 visibility 권한 조건을 직접 WHERE 에 적용한다. 거래 분기는
 * {@code LedgerAccessFragments.txVisible} 한 곳(S2, architecture/17)을 따른다.
 *
 * @param zoneOffset 뷰어 timezone offset("+09:00") — Instant 컬럼을 로컬 날짜로 그룹화
 * @param parentIds R5(FAMILY) 형제 간 비공개 판정용 부모 id 집합(거래 분기).
 * @param openChildIds R3(부모 자동 열람) 공개한 자녀 id 집합(거래 분기).
 * @param viewAllAccountIds [S3] R4 전체 열람 공유 계좌 id 집합(architecture/25) — txVisible 이 내부에서
 *                           참조하므로 넘겨야 한다. 타임라인은 마스킹 행을 포함하지 않는다(txVisible 만
 *                           쓰므로 자동으로 제외됨).
 * @param fromDate [R-b §3.1] collectionId 가 있으면 null 일 수 있다(기간 조건 생략).
 * @param toDate [R-b §3.1] collectionId 가 있으면 null 일 수 있다(기간 조건 생략).
 * @param collectionId [R-b §3.1] 있으면 그 이벤트에 연결된 항목만(기간과 함께 걸 수 있다).
 */
@Mapper
public interface TimelineMapper {

    List<TimelineRow> timeline(@Param("familyId") Long familyId,
                               @Param("personId") Long personId,
                               @Param("isParent") boolean isParent,
                               @Param("parentIds") Collection<Long> parentIds,
                               @Param("openChildIds") Collection<Long> openChildIds,
                               @Param("viewAllAccountIds") Collection<Long> viewAllAccountIds,
                               @Param("fromDate") @Nullable LocalDate fromDate,
                               @Param("toDate") @Nullable LocalDate toDate,
                               @Param("zoneOffset") String zoneOffset,
                               @Param("collectionId") @Nullable Long collectionId);
}
