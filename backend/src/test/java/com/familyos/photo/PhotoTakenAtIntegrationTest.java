package com.familyos.photo;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.error.NotFoundException;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.FamilyRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.photo.dto.PresignRequest;
import com.familyos.photo.dto.PresignResponse;
import com.familyos.photo.dto.UpdateTakenAtRequest;
import com.familyos.photo.entity.Photo;
import com.familyos.photo.repository.PhotoRepository;
import com.familyos.photo.service.PhotoService;
import com.familyos.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * architecture/55 P4 — PATCH /photos/{id}(촬영일 수동 수정) + 기존 EXIF 업로드 경로 회귀 확인.
 * 실 DB(Testcontainers) + 실제로 와이어링된 {@code PhotoMetaExtractor} 빈을 쓴다(순수 단위테스트인
 * {@code PhotoServiceTest}와 달리 와이어링 자체를 검증). {@code @Transactional}로 각 테스트 자동 롤백.
 */
@Transactional
@SpringBootTest
class PhotoTakenAtIntegrationTest extends AbstractIntegrationTest {

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired PhotoRepository photoRepository;
    @Autowired PhotoService photoService;

    private Long familyId;
    private Long owner;
    private Long other;

    @BeforeEach
    void setUp() {
        familyId = familyRepository.saveAndFlush(new Family("사진날짜가족")).getId();
        owner = personRepository.saveAndFlush(new Person("본인", null, "Asia/Seoul")).getId();
        other = personRepository.saveAndFlush(new Person("타인", null, "Asia/Seoul")).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(owner).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(other).orElseThrow(), FamilyRole.PARENT, Instant.now()));
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private void actAs(Long personId) {
        FamilyContext.set(new AuthUser(personId, 1L, familyId, FamilyRole.PARENT));
    }

    private Long uploadPlainPhoto(byte[] content, @org.jspecify.annotations.Nullable Instant clientTakenAt) {
        String hash = sha256(content);
        PresignResponse presign = photoService.presign(
                new PresignRequest("a.jpg", "image/jpeg", (long) content.length, hash, null, clientTakenAt));
        photoService.uploadBinary(presign.photoId(), content);
        return presign.photoId();
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] plainJpegWithoutExif() throws Exception {
        BufferedImage img = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", out);
        return out.toByteArray();
    }

    // ---- 1. 본인 소유 → 200, takenAt 갱신 ----

    @Test
    void PATCH는_본인_소유_사진의_촬영일을_갱신한다() {
        actAs(owner);
        Long photoId = uploadPlainPhoto("fake-bytes-1".getBytes(), null);
        Instant newTakenAt = Instant.parse("2025-07-07T00:00:00Z");

        var response = photoService.updateTakenAt(photoId, new UpdateTakenAtRequest(newTakenAt));

        assertThat(response.takenAt()).isEqualTo(newTakenAt);
        Photo reloaded = photoRepository.findByIdAndFamilyId(photoId, familyId).orElseThrow();
        assertThat(reloaded.getTakenAt()).isEqualTo(newTakenAt);
    }

    // ---- 2. 타인 소유/미존재 → 404 ----

    @Test
    void PATCH는_타인_소유_사진과_존재하지_않는_사진에_404다() {
        actAs(owner);
        Long photoId = uploadPlainPhoto("fake-bytes-2".getBytes(), null);
        Instant newTakenAt = Instant.parse("2025-08-08T00:00:00Z");

        actAs(other);
        assertThatThrownBy(() -> photoService.updateTakenAt(photoId, new UpdateTakenAtRequest(newTakenAt)))
                .isInstanceOf(NotFoundException.class);

        actAs(owner);
        assertThatThrownBy(() -> photoService.updateTakenAt(999_999L, new UpdateTakenAtRequest(newTakenAt)))
                .isInstanceOf(NotFoundException.class);

        // 타인 시도로 값이 바뀌지 않았어야 한다.
        Photo reloaded = photoRepository.findByIdAndFamilyId(photoId, familyId).orElseThrow();
        assertThat(reloaded.getTakenAt()).isNull();
    }

    // ---- 3. 기존 EXIF 전용 업로드 경로 회귀 없음(클라이언트 takenAt 미전송) ----

    @Test
    void 클라이언트가_takenAt을_안_보내는_기존_업로드_경로는_PATCH_추가_후에도_그대로_동작한다() throws Exception {
        actAs(owner);
        byte[] content = plainJpegWithoutExif(); // 실제 JPEG지만 EXIF 세그먼트는 없음

        Long photoId = uploadPlainPhoto(content, null); // presign에 takenAt 미전송(기존 동작 그대로)

        Photo reloaded = photoRepository.findByIdAndFamilyId(photoId, familyId).orElseThrow();
        // 예외 없이 완료되고(실 PhotoMetaExtractor 빈 와이어링 정상), EXIF가 없으니 takenAt은 null로 남는다
        // (서버가 추측값을 채우지 않는다는 HF-3/architecture/55 P7 원칙 그대로).
        assertThat(reloaded.getTakenAt()).isNull();

        // 이제 PATCH로 수동 지정하면 그 값이 들어간다 — 두 경로가 서로 간섭하지 않는다.
        Instant manual = Instant.parse("2025-09-09T00:00:00Z");
        photoService.updateTakenAt(photoId, new UpdateTakenAtRequest(manual));
        assertThat(photoRepository.findByIdAndFamilyId(photoId, familyId).orElseThrow().getTakenAt()).isEqualTo(manual);
    }
}
