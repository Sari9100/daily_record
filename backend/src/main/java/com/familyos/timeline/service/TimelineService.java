package com.familyos.timeline.service;

import com.familyos.collection.repository.CollectionRepository;
import com.familyos.comment.entity.CommentTargetType;
import com.familyos.comment.repository.CommentRepository;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.ledger.access.LedgerAccessPolicy;
import com.familyos.ledger.access.ViewerContext;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.PersonRepository;
import com.familyos.photo.entity.Photo;
import com.familyos.photo.repository.PhotoRepository;
import com.familyos.storage.UrlSigner;
import com.familyos.timeline.dto.TimelineResponse;
import com.familyos.timeline.dto.TimelineResponse.PhotoThumb;
import com.familyos.timeline.dto.TimelineResponse.TimelineDay;
import com.familyos.timeline.dto.TimelineResponse.TimelineItem;
import com.familyos.timeline.dto.TimelineRow;
import com.familyos.timeline.mapper.TimelineMapper;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 통합 타임라인(MyBatis). 4개 도메인을 날짜축으로 병합, visibility+family 는 매퍼 WHERE 에서 처리.
 * 시각 포맷·그룹핑·사진 썸네일(서명 URL)은 서비스에서 조립.
 */
@Service
@Transactional(readOnly = true)
public class TimelineService {

    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");

    private final TimelineMapper timelineMapper;
    private final PersonRepository personRepository;
    private final UrlSigner urlSigner;
    private final LedgerAccessPolicy policy;
    private final PhotoRepository photoRepository;
    private final CollectionRepository collectionRepository;
    private final CommentRepository commentRepository;

    public TimelineService(TimelineMapper timelineMapper, PersonRepository personRepository, UrlSigner urlSigner,
                           LedgerAccessPolicy policy, PhotoRepository photoRepository,
                           CollectionRepository collectionRepository, CommentRepository commentRepository) {
        this.timelineMapper = timelineMapper;
        this.personRepository = personRepository;
        this.urlSigner = urlSigner;
        this.policy = policy;
        this.photoRepository = photoRepository;
        this.collectionRepository = collectionRepository;
        this.commentRepository = commentRepository;
    }

    /**
     * date(단일) 또는 from~to(기간). date 가 있으면 우선. N-4c(architecture/47)로 텔레그램은
     * 은퇴했지만, {@code AgentApiService.timeline}(에이전트 경로)·{@code DailyBriefJob}이 쓰는
     * 3인자 경로 — 시그니처를 유지하고 collectionId=null 로 4인자 메서드에 위임한다(§3.3).
     */
    public TimelineResponse timeline(@Nullable LocalDate date, @Nullable LocalDate from, @Nullable LocalDate to) {
        return timeline(date, from, to, null);
    }

    /** [R-b §3.1] collectionId 가 있으면 date·from·to 는 없어도 된다(그 이벤트에 연결된 전부). */
    public TimelineResponse timeline(@Nullable LocalDate date, @Nullable LocalDate from, @Nullable LocalDate to,
                                     @Nullable Long collectionId) {
        ViewerContext v = policy.viewer();
        LocalDate fromDate = date != null ? date : from;
        LocalDate toDate = date != null ? date : to;
        if (collectionId == null) {
            if (fromDate == null || toDate == null) {
                throw new BusinessException("date 또는 from/to 를 지정해야 합니다.");
            }
        } else {
            collectionRepository.findByIdAndFamilyId(collectionId, v.familyId())
                    .orElseThrow(() -> NotFoundException.of("이벤트", collectionId));
        }
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BusinessException("from 은 to 보다 클 수 없습니다.");
        }

        ZoneId zone = viewerZone(v.personId());
        String zoneOffset = offsetOf(zone);

        List<TimelineRow> rows = timelineMapper.timeline(
                v.familyId(), v.personId(), v.isParent(), v.parentPersonIds(), v.openChildIds(), v.viewAllAccountIds(),
                fromDate, toDate, zoneOffset, collectionId);

        // DIARY 행에 붙은 사진을 일괄 로딩(N+1 금지) — 매퍼가 이미 visibility+family 로 걸러준 기록만
        // 대상이므로(권한은 기록을 따름), 추가 권한 검사 없이 그대로 쓴다.
        List<Long> diaryIds = rows.stream()
                .filter(row -> "DIARY".equals(row.type()))
                .map(TimelineRow::id)
                .toList();
        Map<Long, List<Photo>> photosByDiaryId = diaryIds.isEmpty()
                ? Map.of()
                : photoRepository.findByDiaryIdInAndFamilyId(diaryIds, v.familyId()).stream()
                        .collect(Collectors.groupingBy(Photo::getDiaryId));

        // [S8, K13·K14] 코멘트 수 — 대상 종류별 id 묶음으로 GROUP BY 최대 3번(거래·일정·기록, N+1 금지).
        Map<String, Integer> commentCounts = commentCountsByRow(v.familyId(), rows);

        // 매퍼가 (group_date, 시각없음 우선, 시각, type) 순으로 정렬해 반환 → 순서 유지하며 날짜로 그룹핑
        Map<LocalDate, List<TimelineItem>> byDate = new LinkedHashMap<>();
        for (TimelineRow row : rows) {
            byDate.computeIfAbsent(row.groupDate(), d -> new ArrayList<>())
                    .add(toItem(row, zone, photosByDiaryId, commentCounts));
        }

        List<TimelineDay> days = byDate.entrySet().stream()
                .map(e -> new TimelineDay(e.getKey(), e.getValue()))
                .toList();
        return new TimelineResponse(days);
    }

    private TimelineItem toItem(TimelineRow row, ZoneId zone, Map<Long, List<Photo>> photosByDiaryId,
                                Map<String, Integer> commentCounts) {
        String time = row.sortInstant() == null ? null : row.sortInstant().atZone(zone).format(HHMM);
        String thumbnailUrl = "PHOTO".equals(row.type()) ? signedPhotoUrl(row.id()) : null;
        // [HF-3 P2] sortInstant 는 표시·정렬용 coalesce(taken_at, created_at) — 응답 takenAt 은
        // 실제 촬영 시각만 담는다(모르면 null, 올린 시각을 촬영 시각인 척 채우지 않는다).
        Instant takenAt = "PHOTO".equals(row.type()) ? row.photoTakenAt() : null;
        // [architecture/61 P1~P2] PHOTO 전용 — 연결 일기 id("기록 없음" 묶음 판정용). DIARY 자신의 id(row.id())와 혼동 주의.
        Long diaryId = "PHOTO".equals(row.type()) ? row.photoDiaryId() : null;

        Integer photoCount = null;
        List<PhotoThumb> photos = null;
        if ("DIARY".equals(row.type())) {
            List<Photo> diaryPhotos = photosByDiaryId.getOrDefault(row.id(), List.of());
            photoCount = diaryPhotos.size();
            photos = diaryPhotos.stream()
                    .sorted(Comparator.comparing(Photo::getTakenAt, Comparator.nullsLast(Comparator.naturalOrder()))
                            .thenComparing(Photo::getId))
                    .limit(4)
                    .map(photo -> new PhotoThumb(photo.getId(), signedPhotoUrl(photo.getId()), photo.getTakenAt()))
                    .toList();
        }
        // [K13] PHOTO 는 코멘트 대상이 아니다 — 항상 null. 그 외 3종은 맵에 없으면(코멘트 0건) 0.
        Integer commentCount = "PHOTO".equals(row.type())
                ? null : commentCounts.getOrDefault(commentCountKey(row.type(), row.id()), 0);

        return new TimelineItem(row.type(), row.id(), time, row.title(), row.amount(), thumbnailUrl,
                takenAt, photoCount, photos, row.createdBy(), commentCount, diaryId);
    }

    /**
     * [K13·K14] TRANSACTION·SCHEDULE·DIARY 각각 id 묶음으로 단일 GROUP BY(최대 3번, N+1 금지). 세 종류의
     * id 공간이 겹칠 수 있어(같은 숫자 id가 거래에도 일정에도 있을 수 있다) type을 섞은 키로 보관한다.
     */
    private Map<String, Integer> commentCountsByRow(Long familyId, List<TimelineRow> rows) {
        Map<String, Integer> result = new LinkedHashMap<>();
        for (CommentTargetType type : List.of(CommentTargetType.TRANSACTION, CommentTargetType.SCHEDULE, CommentTargetType.DIARY)) {
            List<Long> ids = rows.stream()
                    .filter(r -> type.name().equals(r.type()))
                    .map(TimelineRow::id)
                    .toList();
            if (ids.isEmpty()) {
                continue;
            }
            commentRepository.countByTargets(familyId, type, ids)
                    .forEach(row -> result.put(commentCountKey(type.name(), row.targetId()), row.count().intValue()));
        }
        return result;
    }

    private String commentCountKey(String type, Long id) {
        return type + ":" + id;
    }

    private String signedPhotoUrl(Long photoId) {
        long exp = urlSigner.expiryEpochSecond();
        return "/api/v1/photos/" + photoId + "/raw?exp=" + exp + "&sig=" + urlSigner.sign(photoId, exp);
    }

    private ZoneId viewerZone(Long personId) {
        return personRepository.findById(personId)
                .map(Person::getTimezone)
                .map(ZoneId::of)
                .orElseThrow(() -> NotFoundException.of("사용자", personId));
    }

    /** MySQL CONVERT_TZ 용 offset("+09:00"). UTC 는 "Z" 대신 "+00:00". */
    private String offsetOf(ZoneId zone) {
        ZoneOffset offset = zone.getRules().getOffset(Instant.now());
        String id = offset.getId();
        return "Z".equals(id) ? "+00:00" : id;
    }
}
