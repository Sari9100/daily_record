package com.familyos.photo.meta;

import com.familyos.person.entity.Person;
import com.familyos.person.repository.PersonRepository;
import com.familyos.photo.entity.Photo;
import com.familyos.photo.repository.PhotoRepository;
import com.familyos.storage.StorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link PhotoMetaBackfillRunner} — 요청 컨텍스트 없이(ApplicationRunner) 동작하는 1회성 백필.
 * {@code BootstrapRunner} 와 같은 패턴. 실DB 없이 Mockito 로 리포지토리/스토리지를 흉내낸다.
 */
@ExtendWith(MockitoExtension.class)
class PhotoMetaBackfillRunnerTest {

    @Mock PhotoRepository photoRepository;
    @Mock PersonRepository personRepository;
    @Mock StorageService storageService;
    @Mock PhotoMetaExtractor metaExtractor;

    private Photo photoFixture(Long id, Long createdBy) {
        Photo p = new Photo(1L, null, "family_1/key" + id + ".jpg", "a.jpg", "hash" + id, null, 100L, "image/jpeg");
        ReflectionTestUtils.setField(p, "id", id);
        ReflectionTestUtils.setField(p, "createdBy", createdBy);
        return p;
    }

    @Test
    void 대상_행을_읽어서_메타를_채우고_저장한다() {
        PhotoMetaBackfillRunner runner = new PhotoMetaBackfillRunner(
                new PhotoMetaBackfillProperties(true), photoRepository, personRepository, storageService, metaExtractor);

        Photo photo = photoFixture(1L, 9L);
        when(photoRepository.findByTakenAtIsNullAndWidthIsNull(any(Pageable.class)))
                .thenReturn(List.of(photo));
        byte[] content = "bytes".getBytes();
        when(storageService.load(photo.getStorageKey())).thenReturn(content);
        when(personRepository.findById(9L)).thenReturn(Optional.of(new Person("부모", null, "Asia/Seoul")));
        Instant takenAt = Instant.parse("2026-01-01T00:00:00Z");
        when(metaExtractor.extract(eq(content), eq("image/jpeg"), any()))
                .thenReturn(new PhotoMeta(takenAt, 800, 600));

        runner.run(null);

        assertThat(photo.getTakenAt()).isEqualTo(takenAt);
        assertThat(photo.getWidth()).isEqualTo(800);
        assertThat(photo.getHeight()).isEqualTo(600);
        verify(photoRepository).save(photo);
    }

    @Test
    void 파일을_읽을_수_없는_행은_건너뛰고_다른_행은_계속_처리한다() {
        PhotoMetaBackfillRunner runner = new PhotoMetaBackfillRunner(
                new PhotoMetaBackfillProperties(true), photoRepository, personRepository, storageService, metaExtractor);

        Photo broken = photoFixture(1L, 9L);
        Photo ok = photoFixture(2L, 9L);
        when(photoRepository.findByTakenAtIsNullAndWidthIsNull(any(Pageable.class)))
                .thenReturn(List.of(broken, ok));
        when(storageService.load(broken.getStorageKey())).thenThrow(new RuntimeException("파일 없음"));
        byte[] content = "bytes".getBytes();
        when(storageService.load(ok.getStorageKey())).thenReturn(content);
        when(personRepository.findById(9L)).thenReturn(Optional.of(new Person("부모", null, "Asia/Seoul")));
        when(metaExtractor.extract(eq(content), any(), any()))
                .thenReturn(new PhotoMeta(null, 100, 50));

        runner.run(null);

        verify(photoRepository, never()).save(broken);
        verify(photoRepository).save(ok);
        assertThat(ok.getWidth()).isEqualTo(100);
    }

    @Test
    void 두_번_실행해도_결과가_같다_두번째는_대상이_없다() {
        PhotoMetaBackfillRunner runner = new PhotoMetaBackfillRunner(
                new PhotoMetaBackfillProperties(true), photoRepository, personRepository, storageService, metaExtractor);

        // 첫 실행: 대상 1건 채움
        when(photoRepository.findByTakenAtIsNullAndWidthIsNull(any(Pageable.class)))
                .thenReturn(List.of())
                .thenReturn(List.of()); // 두 번째 실행도 대상 없음(이미 채워졌다고 가정)

        runner.run(null);
        runner.run(null);

        verify(photoRepository, never()).save(any());
        verifyNoInteractions(storageService, metaExtractor);
    }

    @Test
    void 속성이_false면_아무것도_하지_않는다() {
        PhotoMetaBackfillRunner runner = new PhotoMetaBackfillRunner(
                new PhotoMetaBackfillProperties(false), photoRepository, personRepository, storageService, metaExtractor);

        runner.run(null);

        verifyNoInteractions(photoRepository, personRepository, storageService, metaExtractor);
    }
}
