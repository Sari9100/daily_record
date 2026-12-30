package com.familyos.photo.repository;

import com.familyos.photo.entity.Photo;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PhotoRepository extends JpaRepository<Photo, Long> {

    Optional<Photo> findByIdAndFamilyId(Long id, Long familyId);

    /**
     * 중복 제거 (i) — 진짜 재업로드: 같은 가족+해시+diaryId(둘 다 null 포함 비교)+같은 작성자인
     * alive 행. Spring Data JPA 는 파생 쿼리에서 null 파라미터를 {@code IS NULL} 로 변환하므로
     * diaryId 가 null 인 standalone 업로드도 안전하게 비교된다.
     */
    Optional<Photo> findByFamilyIdAndPhotoHashAndDiaryIdAndCreatedBy(
            Long familyId, String photoHash, @Nullable Long diaryId, Long createdBy);

    /**
     * 중복 제거 (ii)/(iii) 분기용 — 같은 가족+해시의 alive 행이 존재하는지("아무 한 행"이면 충분).
     * (ii) 가 여러 행을 만들 수 있게 되면서 해시당 행이 2개 이상일 수 있어 {@code findFirstBy...} 로
     * 둔다(단건 {@code findBy...} 는 복수 결과 시 예외).
     */
    Optional<Photo> findFirstByFamilyIdAndPhotoHash(Long familyId, String photoHash);

    /** diary 응답의 사진 일괄 로딩. */
    List<Photo> findByDiaryIdInAndFamilyId(Collection<Long> diaryIds, Long familyId);

    List<Photo> findByDiaryIdAndFamilyId(Long diaryId, Long familyId);

    /** 백필 대상 — 한 번도 처리되지 않은(촬영시각·크기 모두 null) alive 사진. 최대 500건/회(Pageable). */
    List<Photo> findByTakenAtIsNullAndWidthIsNull(Pageable pageable);

    /**
     * [R-b §2.4, V6] 이벤트 가져오기 후보 — 내가 쓴 것만, 기록에 속하지 않고(diary_id is null) 아직
     * 이벤트에 안 연결된 것. {@code @SoftDelete}가 삭제된 행을 자동으로 거른다.
     * [HF-3 P6, architecture/50] 기간 조건·정렬을 {@code coalesce(takenAt, createdAt)}로 바꿔
     * 촬영 시각이 없는 사진도 올린 시각 기준으로 후보에 들어오게 한다(타임라인 P1과 같은 원칙).
     */
    @Query("select p from Photo p where p.familyId = :familyId and p.createdBy = :personId "
            + "and p.diaryId is null and p.collectionId is null "
            + "and coalesce(p.takenAt, p.createdAt) >= :from and coalesce(p.takenAt, p.createdAt) < :to "
            + "order by coalesce(p.takenAt, p.createdAt) desc")
    List<Photo> findCandidates(@Param("familyId") Long familyId, @Param("personId") Long personId,
                               @Param("from") Instant from, @Param("to") Instant to);

    /** "미정리 사진" 화면 — 내가 올렸고 기록·이벤트 어디에도 안 속한 사진(기간 제한 없음, 페이지네이션). */
    Page<Photo> findByFamilyIdAndCreatedByAndDiaryIdIsNullAndCollectionIdIsNull(
            Long familyId, Long createdBy, Pageable pageable);
}
