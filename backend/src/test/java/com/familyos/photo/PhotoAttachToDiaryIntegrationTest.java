package com.familyos.photo;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.NotFoundException;
import com.familyos.collection.entity.Collection;
import com.familyos.collection.repository.CollectionRepository;
import com.familyos.diary.entity.Diary;
import com.familyos.diary.repository.DiaryRepository;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.FamilyRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.photo.dto.AttachToDiaryRequest;
import com.familyos.photo.dto.PresignRequest;
import com.familyos.photo.dto.PresignResponse;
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

import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * architecture/60 — POST /photos/{id}/attach-to-diary(같은 이벤트 등 다른 곳의 기존 사진을 이
 * 일기에도 첨부) + {@code cloneForDiary} 추출 후 presign() (ii) 분기 회귀. HF-6(architecture/62) —
 * 원본이 독립 사진(diaryId==null)이면 복제가 아니라 이동(중복 노출 방지). 실 DB(Testcontainers),
 * {@code @Transactional}로 각 테스트 자동 롤백.
 */
@Transactional
@SpringBootTest
class PhotoAttachToDiaryIntegrationTest extends AbstractIntegrationTest {

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired DiaryRepository diaryRepository;
    @Autowired CollectionRepository collectionRepository;
    @Autowired PhotoRepository photoRepository;
    @Autowired PhotoService photoService;

    private Long familyId;
    private Long p1;
    private Long p2;

    @BeforeEach
    void setUp() {
        familyId = familyRepository.saveAndFlush(new Family("사진첨부가족")).getId();
        p1 = personRepository.saveAndFlush(new Person("본인", null, "Asia/Seoul")).getId();
        p2 = personRepository.saveAndFlush(new Person("타인", null, "Asia/Seoul")).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(p1).orElseThrow(), FamilyRole.PARENT, Instant.now()));
        membershipRepository.saveAndFlush(new FamilyMembership(family, personRepository.findById(p2).orElseThrow(), FamilyRole.PARENT, Instant.now()));
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private void actAs(Long personId) {
        FamilyContext.set(new AuthUser(personId, 1L, familyId, FamilyRole.PARENT));
    }

    private Long diary(Long authorId, Visibility visibility) {
        actAs(authorId);
        return diaryRepository.saveAndFlush(
                new Diary(familyId, "제목", "내용", visibility, Instant.now(), LocalDate.now(), null)).getId();
    }

    /** presign+uploadBinary로 실제 Photo 행을 하나 만든다(현재 FamilyContext의 사용자가 작성자). */
    private Long uploadPhoto(byte[] content, Long diaryId) {
        String hash = sha256(content);
        PresignResponse presign = photoService.presign(
                new PresignRequest("a.jpg", "image/jpeg", (long) content.length, hash, diaryId, null));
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

    // ---- 1. 정상 첨부(이미 다른 기록에 쓰인 사진, diaryId != null): 새 행 생성, createdBy = 첨부한 사람(HF-6 P3 회귀 없음) ----

    @Test
    void 이벤트_사진을_다른_일기에_첨부하면_같은_storageKey의_새_행이_생기고_작성자는_첨부한_사람이다() {
        Long diaryA = diary(p1, Visibility.FAMILY);
        Long diaryB = diary(p1, Visibility.FAMILY);
        actAs(p1);
        Long sourceId = uploadPhoto("photo-content-1".getBytes(), diaryA);
        Photo source = photoRepository.findByIdAndFamilyId(sourceId, familyId).orElseThrow();
        long totalBefore = photoRepository.count();

        var response = photoService.attachToDiary(sourceId, new AttachToDiaryRequest(diaryB));

        assertThat(response.id()).isNotEqualTo(sourceId);
        assertThat(response.diaryId()).isEqualTo(diaryB);
        Photo attached = photoRepository.findByIdAndFamilyId(response.id(), familyId).orElseThrow();
        assertThat(attached.getStorageKey()).isEqualTo(source.getStorageKey());
        assertThat(attached.getCreatedBy()).isEqualTo(p1);
        // 원본은 그대로 diaryA에 남아있다(복제 모델 — 삭제/수정이 서로 독립).
        assertThat(photoRepository.findByIdAndFamilyId(sourceId, familyId).orElseThrow().getDiaryId()).isEqualTo(diaryA);
        // HF-6과 대조: 이미 기록에 쓰인 사진은 "이동"이 아니라 "복제" — 행이 하나 늘어난다.
        assertThat(photoRepository.count()).isEqualTo(totalBefore + 1);
    }

    // ---- 2. 같은 사진을 같은 일기에 두 번 첨부 → 멱등 ----

    @Test
    void 같은_사진을_같은_일기에_두_번_첨부하면_새_행을_안_만들고_기존_행을_그대로_반환한다() {
        Long diaryA = diary(p1, Visibility.FAMILY);
        Long diaryB = diary(p1, Visibility.FAMILY);
        actAs(p1);
        Long sourceId = uploadPhoto("photo-content-2".getBytes(), diaryA);

        var first = photoService.attachToDiary(sourceId, new AttachToDiaryRequest(diaryB));
        var second = photoService.attachToDiary(sourceId, new AttachToDiaryRequest(diaryB));

        assertThat(second.id()).isEqualTo(first.id());
        List<Photo> inDiaryB = photoRepository.findByDiaryIdAndFamilyId(diaryB, familyId);
        assertThat(inDiaryB).hasSize(1);
    }

    // ---- 3. 편집권한 없는 대상 일기 → 404 ----

    @Test
    void 편집권한_없는_대상_일기에_첨부하면_404다() {
        Long diaryA = diary(p1, Visibility.FAMILY);
        Long othersDiary = diary(p2, Visibility.FAMILY); // FAMILY라도 작성자 본인만 수정 가능(assertCanEdit)
        actAs(p1);
        Long sourceId = uploadPhoto("photo-content-3".getBytes(), diaryA);

        assertThatThrownBy(() -> photoService.attachToDiary(sourceId, new AttachToDiaryRequest(othersDiary)))
                .isInstanceOf(NotFoundException.class);
        assertThat(photoRepository.findByDiaryIdAndFamilyId(othersDiary, familyId)).isEmpty();
    }

    // ---- 4. 볼 권한 없는 원본 사진(다른 사람의 standalone 사진) → 404 ----

    @Test
    void 볼_권한_없는_원본_사진은_첨부_시도해도_404다() {
        actAs(p2);
        Long standalonePhotoId = uploadPhoto("photo-content-4".getBytes(), null); // p2의 standalone(기록 없음) 사진

        Long myDiary = diary(p1, Visibility.FAMILY);
        actAs(p1);
        assertThatThrownBy(() -> photoService.attachToDiary(standalonePhotoId, new AttachToDiaryRequest(myDiary)))
                .isInstanceOf(NotFoundException.class);
        assertThat(photoRepository.findByDiaryIdAndFamilyId(myDiary, familyId)).isEmpty();
    }

    // ---- 5. cloneForDiary 추출 후 presign()의 기존 (ii) 분기 회귀 없음 ----

    @Test
    void cloneForDiary_추출_후에도_presign의_다른_기록_재업로드_분기가_그대로_동작한다() {
        Long diaryA = diary(p1, Visibility.FAMILY);
        Long diaryB = diary(p1, Visibility.FAMILY);
        byte[] content = "photo-content-5".getBytes();
        actAs(p1);
        Long firstId = uploadPhoto(content, diaryA);
        Photo first = photoRepository.findByIdAndFamilyId(firstId, familyId).orElseThrow();

        // 같은 해시, 다른 diaryId로 다시 presign — (ii) 분기: storageKey 공유하는 새 행, 바이너리 재업로드 생략.
        PresignResponse res = photoService.presign(
                new PresignRequest("a.jpg", "image/jpeg", (long) content.length, sha256(content), diaryB, null));

        assertThat(res.duplicated()).isTrue();
        assertThat(res.uploadUrl()).isNull();
        assertThat(res.photoId()).isNotEqualTo(firstId);
        Photo cloned = photoRepository.findByIdAndFamilyId(res.photoId(), familyId).orElseThrow();
        assertThat(cloned.getStorageKey()).isEqualTo(first.getStorageKey());
        assertThat(cloned.getDiaryId()).isEqualTo(diaryB);
    }

    // ---- 6. HF-6(architecture/62) P1~P2: 독립 사진(diaryId==null) 첨부는 "이동" — 새 행이 안 생긴다 ----

    @Test
    void 독립_사진을_첨부하면_새_행이_생기지_않고_그_행이_그대로_이동한다() {
        actAs(p1);
        Long standaloneId = uploadPhoto("photo-content-6".getBytes(), null); // "사진만" 업로드 — diaryId null
        Long eventId = collectionRepository.saveAndFlush(new Collection(familyId, "여행", null, null, null)).getId();
        Photo standalone = photoRepository.findByIdAndFamilyId(standaloneId, familyId).orElseThrow();
        standalone.changeCollection(eventId); // 독립 사진이 이벤트에 태깅돼 있던 상태를 흉내(실제 "사진만" 플로우와 같음)
        photoRepository.saveAndFlush(standalone);
        long totalBefore = photoRepository.count();

        Long target = diary(p1, Visibility.FAMILY);
        actAs(p1);
        var response = photoService.attachToDiary(standaloneId, new AttachToDiaryRequest(target));

        assertThat(response.id()).isEqualTo(standaloneId); // 새 행이 아니라 같은 행이 그대로
        assertThat(photoRepository.count()).isEqualTo(totalBefore); // 행 수 변화 없음 — 복제가 아니라 이동
        Photo moved = photoRepository.findByIdAndFamilyId(standaloneId, familyId).orElseThrow();
        assertThat(moved.getDiaryId()).isEqualTo(target);
        assertThat(moved.getCollectionId()).isNull(); // P2: 독립 사진 태그 정리
    }

    @Test
    void 독립_사진을_이동한_뒤_같은_일기에_다시_첨부하면_멱등하게_같은_행을_반환한다() {
        actAs(p1);
        Long standaloneId = uploadPhoto("photo-content-7".getBytes(), null);
        Long target = diary(p1, Visibility.FAMILY);
        actAs(p1);

        var moved = photoService.attachToDiary(standaloneId, new AttachToDiaryRequest(target));
        long totalAfterMove = photoRepository.count();

        var reattached = photoService.attachToDiary(standaloneId, new AttachToDiaryRequest(target));

        assertThat(reattached.id()).isEqualTo(moved.id());
        assertThat(photoRepository.count()).isEqualTo(totalAfterMove); // 두 번째 호출도 새 행을 안 만든다
    }
}
