package com.familyos.timeline.service;

import com.familyos.collection.repository.CollectionRepository;
import com.familyos.comment.repository.CommentRepository;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.ledger.access.LedgerAccessPolicy;
import com.familyos.ledger.access.ViewerContext;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.PersonRepository;
import com.familyos.photo.entity.Photo;
import com.familyos.photo.repository.PhotoRepository;
import com.familyos.storage.UrlSigner;
import com.familyos.timeline.dto.TimelineResponse;
import com.familyos.timeline.dto.TimelineRow;
import com.familyos.timeline.mapper.TimelineMapper;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * TimelineService 조립 로직(필수 외 보강): 날짜 그룹핑, 로컬 시각 포맷, 시각없는 항목 처리, 사진 썸네일.
 * SQL(UNION/visibility/family) 자체는 실DB 통합테스트 영역. 빌드/실행은 이 환경에서 미검증.
 */
@ExtendWith(MockitoExtension.class)
class TimelineServiceTest {

    @Mock TimelineMapper timelineMapper;
    @Mock PersonRepository personRepository;
    @Mock UrlSigner urlSigner;
    @Mock LedgerAccessPolicy policy;
    @Mock PhotoRepository photoRepository;
    @Mock CollectionRepository collectionRepository;
    @Mock CommentRepository commentRepository;

    TimelineService service;

    @BeforeEach
    void setUp() {
        service = new TimelineService(timelineMapper, personRepository, urlSigner, policy, photoRepository,
                collectionRepository, commentRepository);
        FamilyContext.set(new AuthUser(1L, 10L, 1L, FamilyRole.PARENT));
        lenient().when(policy.viewer()).thenReturn(
                new ViewerContext(1L, 1L, true, Set.of(1L), Set.of(), Set.of(), java.util.Map.of()));
    }

    private static Photo photoFixture(Long id, Long diaryId, @Nullable Instant takenAt) {
        Photo photo = new Photo(1L, diaryId, "key-" + id, "orig.jpg", "hash-" + id, takenAt, null, null);
        ReflectionTestUtils.setField(photo, "id", id);
        return photo;
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    @Test
    void 날짜로_그룹핑하고_로컬시각_포맷_및_사진썸네일을_만든다() {
        LocalDate day = LocalDate.parse("2026-06-19");
        when(personRepository.findById(1L)).thenReturn(Optional.of(new Person("나", null, "Asia/Seoul")));
        lenient().when(urlSigner.expiryEpochSecond()).thenReturn(1_000L);
        lenient().when(urlSigner.sign(anyLong(), anyLong())).thenReturn("sig");

        // 매퍼가 정렬해 반환한다고 가정: 종일 일정(시각없음) → 시각순(거래 11:30, 사진 13:00)
        List<TimelineRow> rows = List.of(
                new TimelineRow("SCHEDULE", 3L, day, null, "종일행사", null, 1L, null, null),
                new TimelineRow("TRANSACTION", 10L, day, Instant.parse("2026-06-19T02:30:00Z"), "마트", new BigDecimal("35000"), 1L, null, null),
                // [HF-3] photoTakenAt 이 sortInstant 와 같다 — "촬영 시각을 아는" 경우의 회귀 확인.
                new TimelineRow("PHOTO", 55L, day, Instant.parse("2026-06-19T04:00:00Z"), null, null, 1L,
                        Instant.parse("2026-06-19T04:00:00Z"), null));
        when(timelineMapper.timeline(any(), any(), anyBoolean(), any(), any(), any(), any(), any(), any(), any())).thenReturn(rows);

        TimelineResponse res = service.timeline(day, null, null);

        assertThat(res.days()).hasSize(1);
        TimelineResponse.TimelineDay d = res.days().getFirst();
        assertThat(d.date()).isEqualTo(day);
        assertThat(d.items()).hasSize(3);

        // 종일 일정: 시각 null, 맨 위, DIARY 가 아니므로 photoCount/photos 는 null
        assertThat(d.items().get(0).type()).isEqualTo("SCHEDULE");
        assertThat(d.items().get(0).time()).isNull();
        assertThat(d.items().get(0).photoCount()).isNull();
        assertThat(d.items().get(0).photos()).isNull();
        // 거래: 02:30Z → KST 11:30
        assertThat(d.items().get(1).type()).isEqualTo("TRANSACTION");
        assertThat(d.items().get(1).time()).isEqualTo("11:30");
        assertThat(d.items().get(1).amount()).isEqualByComparingTo("35000");
        // 사진: 04:00Z → 13:00, 서명 썸네일 URL, takenAt = sortInstant
        assertThat(d.items().get(2).type()).isEqualTo("PHOTO");
        assertThat(d.items().get(2).time()).isEqualTo("13:00");
        assertThat(d.items().get(2).thumbnailUrl()).contains("/api/v1/photos/55/raw?exp=");
        assertThat(d.items().get(2).takenAt()).isEqualTo(Instant.parse("2026-06-19T04:00:00Z"));
        assertThat(d.items().get(2).photoCount()).isNull();
        assertThat(d.items().get(2).photos()).isNull();
    }

    /** [HF-3 P2] 표시 시각(time)은 coalesce 결과(올린 시각)를 그대로 쓰지만, takenAt 은 photoTakenAt 한 곳만 본다. */
    @Test
    void PHOTO의_촬영시각을_모르면_takenAt은_null이고_표시시각은_올린시각이다() {
        LocalDate day = LocalDate.parse("2026-06-19");
        when(personRepository.findById(1L)).thenReturn(Optional.of(new Person("나", null, "Asia/Seoul")));
        lenient().when(urlSigner.expiryEpochSecond()).thenReturn(1_000L);
        lenient().when(urlSigner.sign(anyLong(), anyLong())).thenReturn("sig");

        // sortInstant(=coalesce(taken_at, created_at), 표시·정렬용)는 있지만 photoTakenAt(실제 촬영 시각)은 모른다.
        List<TimelineRow> rows = List.of(
                new TimelineRow("PHOTO", 77L, day, Instant.parse("2026-06-19T06:00:00Z"), null, null, 1L, null, null));
        when(timelineMapper.timeline(any(), any(), anyBoolean(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(rows);

        TimelineResponse res = service.timeline(day, null, null);

        TimelineResponse.TimelineItem item = res.days().getFirst().items().getFirst();
        assertThat(item.time()).isEqualTo("15:00"); // 06:00Z → KST 15:00(올린 시각)
        assertThat(item.takenAt()).isNull();          // 촬영 시각을 모르므로 거짓으로 채우지 않는다
    }

    @Test
    void DIARY_행에_붙은_사진을_일괄로딩해_최대4장_정렬해_채운다() {
        LocalDate day = LocalDate.parse("2026-06-19");
        when(personRepository.findById(1L)).thenReturn(Optional.of(new Person("나", null, "Asia/Seoul")));
        lenient().when(urlSigner.expiryEpochSecond()).thenReturn(1_000L);
        lenient().when(urlSigner.sign(anyLong(), anyLong())).thenReturn("sig");

        List<TimelineRow> rows = List.of(
                new TimelineRow("DIARY", 100L, day, Instant.parse("2026-06-19T01:00:00Z"), "오늘 기록", null, 1L, null, null),
                new TimelineRow("DIARY", 101L, day, Instant.parse("2026-06-19T05:00:00Z"), "사진 없는 기록", null, 1L, null, null));

        // 100번 기록에 사진 6장: takenAt null 2장(id 7, 9) + 서로 다른/같은 takenAt 조합으로 정렬 규칙을 모두 건드린다.
        List<Photo> photos100 = List.of(
                photoFixture(9L, 100L, null),
                photoFixture(7L, 100L, null),
                photoFixture(3L, 100L, Instant.parse("2026-01-01T00:00:00Z")),
                photoFixture(1L, 100L, Instant.parse("2026-01-01T00:00:00Z")), // 3번과 동일 takenAt → id 오름차순
                photoFixture(5L, 100L, Instant.parse("2026-02-01T00:00:00Z")),
                photoFixture(2L, 100L, Instant.parse("2026-03-01T00:00:00Z")));
        when(photoRepository.findByDiaryIdInAndFamilyId(any(), any())).thenReturn(photos100);

        when(timelineMapper.timeline(any(), any(), anyBoolean(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(rows);

        TimelineResponse res = service.timeline(day, null, null);

        TimelineResponse.TimelineDay d = res.days().getFirst();
        TimelineResponse.TimelineItem diaryWithPhotos = d.items().stream()
                .filter(i -> i.id().equals(100L)).findFirst().orElseThrow();
        TimelineResponse.TimelineItem diaryWithoutPhotos = d.items().stream()
                .filter(i -> i.id().equals(101L)).findFirst().orElseThrow();

        // 6장 중 4장만, photoCount 는 전체 6
        assertThat(diaryWithPhotos.photoCount()).isEqualTo(6);
        assertThat(diaryWithPhotos.photos()).hasSize(4);
        // 정렬: takenAt 오름차순(null 뒤), 동일 takenAt/둘다 null 이면 id 오름차순
        assertThat(diaryWithPhotos.photos().stream().map(TimelineResponse.PhotoThumb::id).toList())
                .containsExactly(1L, 3L, 5L, 2L);

        // 사진 없는 기록: photoCount 0, photos 빈 리스트(null 아님)
        assertThat(diaryWithoutPhotos.photoCount()).isEqualTo(0);
        assertThat(diaryWithoutPhotos.photos()).isNotNull().isEmpty();

        // 일괄 로딩은 DIARY 가 2건이어도 정확히 1회
        verify(photoRepository, times(1)).findByDiaryIdInAndFamilyId(any(), any());
    }

    /** [architecture/61 P1~P2] PHOTO의 diaryId는 row.photoDiaryId()에서 그대로 오고, 그 외 타입은 항상 null. */
    @Test
    void PHOTO_항목의_diaryId는_row의_photoDiaryId에서_오고_그_외_타입은_null이다() {
        LocalDate day = LocalDate.parse("2026-06-19");
        when(personRepository.findById(1L)).thenReturn(Optional.of(new Person("나", null, "Asia/Seoul")));
        lenient().when(urlSigner.expiryEpochSecond()).thenReturn(1_000L);
        lenient().when(urlSigner.sign(anyLong(), anyLong())).thenReturn("sig");

        List<TimelineRow> rows = List.of(
                // 일기에 연결된 사진 — photoDiaryId = 200L
                new TimelineRow("PHOTO", 60L, day, Instant.parse("2026-06-19T03:00:00Z"), null, null, 1L, null, 200L),
                // standalone(기록 없음) 사진 — photoDiaryId = null
                new TimelineRow("PHOTO", 61L, day, Instant.parse("2026-06-19T03:30:00Z"), null, null, 1L, null, null),
                // DIARY 자신의 id(200L)와 PHOTO의 diaryId(200L)가 같은 값이어도 서로 다른 필드임을 확인
                new TimelineRow("DIARY", 200L, day, Instant.parse("2026-06-19T01:00:00Z"), "기록", null, 1L, null, null));
        when(timelineMapper.timeline(any(), any(), anyBoolean(), any(), any(), any(), any(), any(), any(), any())).thenReturn(rows);

        TimelineResponse res = service.timeline(day, null, null);

        TimelineResponse.TimelineDay d = res.days().getFirst();
        TimelineResponse.TimelineItem linked = d.items().stream().filter(i -> i.id().equals(60L)).findFirst().orElseThrow();
        TimelineResponse.TimelineItem standalone = d.items().stream().filter(i -> i.id().equals(61L)).findFirst().orElseThrow();
        TimelineResponse.TimelineItem diary = d.items().stream().filter(i -> i.id().equals(200L)).findFirst().orElseThrow();

        assertThat(linked.diaryId()).isEqualTo(200L);
        assertThat(standalone.diaryId()).isNull();
        assertThat(diary.diaryId()).isNull(); // DIARY 타입은 diaryId 개념이 없다 — 항상 null(자신의 id와 혼동 금지)
        assertThat(diary.id()).isEqualTo(200L); // DIARY 자신의 id는 그대로
    }
}
