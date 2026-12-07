package com.familyos.photo.service;

import com.familyos.common.audit.SoftDeleteSupport;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.NotFoundException;
import com.familyos.common.security.VisibilityGuard;
import com.familyos.diary.entity.Diary;
import com.familyos.diary.repository.DiaryRepository;
import com.familyos.diary.repository.DiarySubjectRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.photo.dto.CompleteRequest;
import com.familyos.photo.dto.PresignRequest;
import com.familyos.photo.dto.PresignResponse;
import com.familyos.photo.entity.Photo;
import com.familyos.photo.meta.PhotoMeta;
import com.familyos.photo.meta.PhotoMetaExtractor;
import com.familyos.photo.repository.PhotoRepository;
import com.familyos.storage.StorageService;
import com.familyos.storage.UrlSigner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PhotoService 핵심 규칙: photo_hash 중복 제거(F5 재정의, (i)/(ii)/(iii) 세 분기) + EXIF 서버 추출이
 * 클라이언트 값을 덮어쓰지 않는지 + completeMeta 의 null 비덮어쓰기(F6). 빌드/실행은 이 환경에서 미검증.
 *
 * <p>업로드 해시 검증(uploadBinary)·서명 URL 권한은 createdBy(auditing) 의존이라 순수 단위테스트가 어려워
 * {@link ReflectionTestUtils} 로 직접 세팅한다(기존 {@code TransactionServiceTest} 와 동일한 패턴).
 */
@ExtendWith(MockitoExtension.class)
class PhotoServiceTest {

    private static final Long FAMILY_ID = 1L;
    private static final Long PERSON_ID = 1L; // FamilyContext 의 personId 와 일치

    @Mock PhotoRepository photoRepository;
    @Mock DiaryRepository diaryRepository;
    @Mock DiarySubjectRepository diarySubjectRepository;
    @Mock StorageService storageService;
    @Mock UrlSigner urlSigner;
    @Mock VisibilityGuard visibilityGuard;
    @Mock SoftDeleteSupport softDeleteSupport;
    @Mock PhotoMetaExtractor metaExtractor;
    @Mock PersonRepository personRepository;

    PhotoService service;

    @BeforeEach
    void setUp() {
        service = new PhotoService(photoRepository, diaryRepository, diarySubjectRepository,
                storageService, urlSigner, visibilityGuard, softDeleteSupport, metaExtractor, personRepository);
        FamilyContext.set(new AuthUser(PERSON_ID, 10L, FAMILY_ID, FamilyRole.PARENT));
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private Diary diaryStub() {
        return new Diary(FAMILY_ID, "제목", "내용", Visibility.FAMILY,
                Instant.parse("2026-06-19T00:00:00Z"), LocalDate.of(2026, 6, 19), null);
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- 중복 제거 (i): 같은 diary + 같은 작성자 → 기존 행 ----

    @Test
    void photoHash_같은_기록_같은_작성자_재업로드면_기존_사진을_반환하고_새로_저장하지_않는다() {
        Photo existing = new Photo(FAMILY_ID, null, "family_1/2026/06/x.jpg", "a.jpg",
                "hash123", null, 100L, "image/jpeg");
        ReflectionTestUtils.setField(existing, "id", 55L);
        when(photoRepository.findByFamilyIdAndPhotoHashAndDiaryIdAndCreatedBy(FAMILY_ID, "hash123", null, PERSON_ID))
                .thenReturn(Optional.of(existing));
        when(storageService.exists(existing.getStorageKey())).thenReturn(true);

        PresignResponse res = service.presign(new PresignRequest("a.jpg", "image/jpeg", 100L, "hash123", null, null));

        assertThat(res.duplicated()).isTrue();
        assertThat(res.uploadUrl()).isNull();
        assertThat(res.photoId()).isEqualTo(55L);
        verify(photoRepository, never()).save(any());
    }

    // ---- O1: (i) 매칭된 행의 파일이 없으면 그대로 재업로드를 받는다 ----

    @Test
    void 중복i_매칭행의_파일이_없으면_같은_행에_업로드URL을_주고_duplicated_false로_돌려준다() {
        Photo existing = new Photo(FAMILY_ID, null, "family_1/2026/06/x.jpg", "a.jpg",
                "hash123", null, 100L, "image/jpeg");
        ReflectionTestUtils.setField(existing, "id", 55L);
        when(photoRepository.findByFamilyIdAndPhotoHashAndDiaryIdAndCreatedBy(FAMILY_ID, "hash123", null, PERSON_ID))
                .thenReturn(Optional.of(existing));
        when(storageService.exists(existing.getStorageKey())).thenReturn(false);

        PresignResponse res = service.presign(new PresignRequest("a.jpg", "image/jpeg", 100L, "hash123", null, null));

        assertThat(res.duplicated()).isFalse();
        assertThat(res.photoId()).isEqualTo(55L);
        assertThat(res.uploadUrl()).isEqualTo("/api/v1/photos/55/binary");
        verify(photoRepository, never()).save(any());
    }

    // ---- 중복 제거 (ii-a): 다른 diary → 새 행, storageKey·메타 복사 ----

    @Test
    void photoHash_다른_기록이면_새_행을_만들고_storageKey와_메타를_복사한다() {
        Instant matchedTakenAt = Instant.parse("2026-03-03T00:00:00Z");
        Photo matched = new Photo(FAMILY_ID, 7L, "family_1/2026/06/x.jpg", "orig.jpg",
                "hash123", matchedTakenAt, 100L, "image/jpeg");
        ReflectionTestUtils.setField(matched, "id", 1L);
        ReflectionTestUtils.setField(matched, "width", 800);
        ReflectionTestUtils.setField(matched, "height", 600);

        when(photoRepository.findByFamilyIdAndPhotoHashAndDiaryIdAndCreatedBy(FAMILY_ID, "hash123", 8L, PERSON_ID))
                .thenReturn(Optional.empty());
        when(diaryRepository.findByIdAndFamilyId(8L, FAMILY_ID)).thenReturn(Optional.of(diaryStub()));
        when(diarySubjectRepository.findByDiaryIdAndFamilyId(8L, FAMILY_ID)).thenReturn(List.of());
        when(photoRepository.findFirstByFamilyIdAndPhotoHash(FAMILY_ID, "hash123")).thenReturn(Optional.of(matched));
        when(storageService.exists(matched.getStorageKey())).thenReturn(true);

        PresignResponse res = service.presign(new PresignRequest("orig.jpg", "image/jpeg", 100L, "hash123", 8L, null));

        assertThat(res.duplicated()).isTrue();
        assertThat(res.uploadUrl()).isNull();

        ArgumentCaptor<Photo> captor = ArgumentCaptor.forClass(Photo.class);
        verify(photoRepository).save(captor.capture());
        Photo saved = captor.getValue();
        assertThat(saved.getStorageKey()).isEqualTo(matched.getStorageKey());
        assertThat(saved.getDiaryId()).isEqualTo(8L);
        assertThat(saved.getTakenAt()).isEqualTo(matchedTakenAt);
        assertThat(saved.getWidth()).isEqualTo(800);
        assertThat(saved.getHeight()).isEqualTo(600);
        verify(visibilityGuard).assertCanEdit(any(), any());
        verify(storageService, never()).generateKey(any(), any(), any());
    }

    // ---- O1: (ii) matched 행의 파일이 없으면 (ii)를 건너뛰고 (iii)으로 간다 ----

    @Test
    void 중복ii_matched의_파일이_없으면_새_storageKey로_iii처럼_새로_등록한다() {
        Photo matched = new Photo(FAMILY_ID, 7L, "family_1/2026/06/x.jpg", "orig.jpg",
                "hash123", Instant.parse("2026-03-03T00:00:00Z"), 100L, "image/jpeg");
        ReflectionTestUtils.setField(matched, "id", 1L);

        when(photoRepository.findByFamilyIdAndPhotoHashAndDiaryIdAndCreatedBy(FAMILY_ID, "hash123", 8L, PERSON_ID))
                .thenReturn(Optional.empty());
        when(diaryRepository.findByIdAndFamilyId(8L, FAMILY_ID)).thenReturn(Optional.of(diaryStub()));
        when(diarySubjectRepository.findByDiaryIdAndFamilyId(8L, FAMILY_ID)).thenReturn(List.of());
        when(photoRepository.findFirstByFamilyIdAndPhotoHash(FAMILY_ID, "hash123")).thenReturn(Optional.of(matched));
        when(storageService.exists(matched.getStorageKey())).thenReturn(false);
        when(storageService.generateKey(eq(FAMILY_ID), any(), any())).thenReturn("family_1/2026/06/new.jpg");
        ArgumentCaptor<Photo> captor = ArgumentCaptor.forClass(Photo.class);
        when(photoRepository.save(captor.capture())).thenAnswer(inv -> {
            Photo saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 123L);
            return saved;
        });

        PresignResponse res = service.presign(new PresignRequest("orig.jpg", "image/jpeg", 100L, "hash123", 8L, null));

        assertThat(res.duplicated()).isFalse();
        assertThat(res.uploadUrl()).isNotNull();
        assertThat(res.storageKey()).isEqualTo("family_1/2026/06/new.jpg");
        assertThat(captor.getValue().getStorageKey()).isNotEqualTo(matched.getStorageKey());
        verify(storageService).generateKey(eq(FAMILY_ID), any(), any());
    }

    // ---- 중복 제거 (ii-b): 다른 작성자 → 새 행, complete 는 새 행(작성자=본인)으로 통과 ----

    @Test
    void photoHash_다른_작성자면_새_행을_만들고_complete는_새_행에_대해_통과한다() {
        Photo matched = new Photo(FAMILY_ID, null, "family_1/2026/06/y.jpg", "orig.jpg",
                "hash999", null, 50L, "image/jpeg");
        ReflectionTestUtils.setField(matched, "id", 2L);
        ReflectionTestUtils.setField(matched, "createdBy", 2L); // 배우자가 올린 사진

        when(photoRepository.findByFamilyIdAndPhotoHashAndDiaryIdAndCreatedBy(FAMILY_ID, "hash999", null, PERSON_ID))
                .thenReturn(Optional.empty());
        when(photoRepository.findFirstByFamilyIdAndPhotoHash(FAMILY_ID, "hash999")).thenReturn(Optional.of(matched));
        when(storageService.exists(matched.getStorageKey())).thenReturn(true);

        ArgumentCaptor<Photo> captor = ArgumentCaptor.forClass(Photo.class);
        when(photoRepository.save(captor.capture())).thenAnswer(inv -> {
            Photo saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 77L);
            ReflectionTestUtils.setField(saved, "createdBy", PERSON_ID); // 현재 사용자(auditing 흉내)
            return saved;
        });

        PresignResponse res = service.presign(new PresignRequest("orig.jpg", "image/jpeg", 50L, "hash999", null, null));

        assertThat(res.duplicated()).isTrue();
        assertThat(res.photoId()).isEqualTo(77L);

        // complete() 가 새 행(작성자=본인)에 대해 404 없이 통과하는지 확인
        when(photoRepository.findByIdAndFamilyId(77L, FAMILY_ID)).thenReturn(Optional.of(captor.getValue()));
        when(storageService.exists(any())).thenReturn(true);

        service.complete(77L, new CompleteRequest(null, null));
        // 예외 없이 통과하면 성공(loadOwned 의 작성자 검증을 새 행이 만족)
    }

    // ---- 중복 제거 (ii) 거부: 대상 diary 편집 권한 없음 → 새 행 생성 안 됨 ----

    @Test
    void 대상_diary에_편집권한이_없으면_새_행을_만들지_않는다() {
        when(photoRepository.findByFamilyIdAndPhotoHashAndDiaryIdAndCreatedBy(FAMILY_ID, "hash1", 9L, PERSON_ID))
                .thenReturn(Optional.empty());
        when(diaryRepository.findByIdAndFamilyId(9L, FAMILY_ID)).thenReturn(Optional.of(diaryStub()));
        when(diarySubjectRepository.findByDiaryIdAndFamilyId(9L, FAMILY_ID)).thenReturn(List.of());
        doThrow(new NotFoundException("권한 없음")).when(visibilityGuard).assertCanEdit(any(), any());

        assertThatThrownBy(() ->
                service.presign(new PresignRequest("a.jpg", "image/jpeg", 100L, "hash1", 9L, null)))
                .isInstanceOf(NotFoundException.class);

        verify(photoRepository, never()).save(any());
        verify(photoRepository, never()).findFirstByFamilyIdAndPhotoHash(any(), any());
    }

    // ---- EXIF 서버 추출 ----

    @Test
    void uploadBinary는_서버_추출_메타로_빈_필드만_채운다() {
        byte[] content = "fake-bytes".getBytes();
        String hash = sha256(content);
        Photo photo = new Photo(FAMILY_ID, null, "family_1/key.jpg", "a.jpg", hash, null, 100L, "image/jpeg");
        ReflectionTestUtils.setField(photo, "createdBy", PERSON_ID);
        when(photoRepository.findByIdAndFamilyId(10L, FAMILY_ID)).thenReturn(Optional.of(photo));
        when(personRepository.findById(PERSON_ID)).thenReturn(Optional.empty());
        Instant takenAt = Instant.parse("2026-01-01T00:00:00Z");
        when(metaExtractor.extract(any(), any(), any())).thenReturn(new PhotoMeta(takenAt, 100, 200));

        service.uploadBinary(10L, content);

        assertThat(photo.getTakenAt()).isEqualTo(takenAt);
        assertThat(photo.getWidth()).isEqualTo(100);
        assertThat(photo.getHeight()).isEqualTo(200);
        verify(storageService).store(photo.getStorageKey(), content);
    }

    @Test
    void fillMissingMeta는_클라이언트가_이미_보낸_값을_덮어쓰지_않는다() {
        Instant clientTakenAt = Instant.parse("2025-05-05T00:00:00Z");
        Photo photo = new Photo(FAMILY_ID, null, "key", "a.jpg", "hash", clientTakenAt, 100L, "image/jpeg");

        photo.fillMissingMeta(new PhotoMeta(Instant.parse("2099-01-01T00:00:00Z"), 10, 20));

        assertThat(photo.getTakenAt()).isEqualTo(clientTakenAt); // 안 덮어씀
        assertThat(photo.getWidth()).isEqualTo(10); // 비어있던 필드는 채움
        assertThat(photo.getHeight()).isEqualTo(20);
    }

    @Test
    void completeMeta는_null_파라미터로_기존에_채워진_값을_지우지_않는다() {
        Photo photo = new Photo(FAMILY_ID, null, "key", "a.jpg", "hash", null, 100L, "image/jpeg");
        photo.completeMeta(800, 600);

        photo.completeMeta(null, null);

        assertThat(photo.getWidth()).isEqualTo(800);
        assertThat(photo.getHeight()).isEqualTo(600);
    }

    // ---- presign에서 받은 클라이언트 takenAt이 실제 서비스 경로(uploadBinary)를 통과해도 안 덮어써지는지 ----

    @Test
    void presign에서_보낸_takenAt은_이후_uploadBinary의_서버_추출로_덮어쓰지_않는다() {
        Instant clientTakenAt = Instant.parse("2025-05-05T00:00:00Z");
        byte[] content = "fake-bytes".getBytes();
        String hash = sha256(content);

        when(storageService.generateKey(eq(FAMILY_ID), any(), any())).thenReturn("family_1/2026/06/z.jpg");
        ArgumentCaptor<Photo> saveCaptor = ArgumentCaptor.forClass(Photo.class);
        when(photoRepository.save(saveCaptor.capture())).thenAnswer(inv -> {
            Photo saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 99L);
            return saved;
        });

        PresignResponse res = service.presign(
                new PresignRequest("a.jpg", "image/jpeg", (long) content.length, hash, null, clientTakenAt));
        assertThat(res.duplicated()).isFalse();
        Photo created = saveCaptor.getValue();
        assertThat(created.getTakenAt()).isEqualTo(clientTakenAt);

        // 같은 행으로 uploadBinary — 서버가 다른 시각을 추출해도 이미 채워진 클라이언트 값은 유지돼야 한다.
        ReflectionTestUtils.setField(created, "createdBy", PERSON_ID);
        when(photoRepository.findByIdAndFamilyId(99L, FAMILY_ID)).thenReturn(Optional.of(created));
        when(personRepository.findById(PERSON_ID)).thenReturn(Optional.empty());
        when(metaExtractor.extract(any(), any(), any()))
                .thenReturn(new PhotoMeta(Instant.parse("2099-01-01T00:00:00Z"), 100, 200));

        service.uploadBinary(99L, content);

        assertThat(created.getTakenAt()).isEqualTo(clientTakenAt); // 안 덮어씀
        assertThat(created.getWidth()).isEqualTo(100); // 비어있던 필드는 채움
        assertThat(created.getHeight()).isEqualTo(200);
    }

    // ---- service.complete(id, null, null)가 실제 서비스 경로로 기존 서버 값을 지우지 않는지 ----

    @Test
    void service_complete를_null_파라미터로_호출해도_기존_width_height를_지우지_않는다() {
        Photo photo = new Photo(FAMILY_ID, null, "family_1/key.jpg", "a.jpg", "hashABC", null, 100L, "image/jpeg");
        ReflectionTestUtils.setField(photo, "id", 44L);
        ReflectionTestUtils.setField(photo, "createdBy", PERSON_ID);
        photo.completeMeta(800, 600); // 이전에 이미 확정된 값(예: 첫 complete 호출)

        when(photoRepository.findByIdAndFamilyId(44L, FAMILY_ID)).thenReturn(Optional.of(photo));
        when(storageService.exists(photo.getStorageKey())).thenReturn(true);

        service.complete(44L, new CompleteRequest(null, null));

        assertThat(photo.getWidth()).isEqualTo(800);
        assertThat(photo.getHeight()).isEqualTo(600);
    }
}
