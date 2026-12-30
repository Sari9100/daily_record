package com.familyos.photo.service;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.error.BusinessException;
import com.familyos.person.repository.PersonRepository;
import com.familyos.photo.dto.ImportInboxResponse;
import com.familyos.photo.dto.ImportInboxResponse.ImportError;
import com.familyos.photo.entity.Photo;
import com.familyos.photo.meta.PhotoMeta;
import com.familyos.photo.meta.PhotoMetaExtractor;
import com.familyos.photo.repository.PhotoRepository;
import com.familyos.storage.StorageProperties;
import com.familyos.storage.StorageService;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * SD카드 사진 백필(architecture/64) — 서버 로컬 {@code {storage.local-root}/inbox} 폴더에 미리
 * 복사해둔 사진을 스캔해 "독립 사진"(diaryId/collectionId 모두 null)으로 일괄 등록한다. 앱의 ＋ 사진
 * 선택 업로드(presign→binary→complete)와 달리 파일이 이미 서버 로컬 디스크에 있으므로, 바이너리
 * 전송 없이 해시·EXIF 추출→스토리지 이동만 수행한다 — 많은 장수를 올릴 때의 네트워크 왕복 비용을
 * 없애는 것이 목적(사용자 요청).
 *
 * <p>트리거는 로그인한 사용자가 앱에서 누르는 버튼뿐이다(백그라운드 감시 없음) — family_id는 항상
 * 호출자의 JWT에서만 가져온다(루트 CLAUDE.md 1-2). 가족이 하나뿐인 현재 배포를 전제로 inbox 폴더를
 * 가족별로 나누지 않는다(단순화, MVP 원칙) — 여러 가족이 동시에 가져오기를 누르는 경쟁 상황은
 * 고려하지 않는다.
 */
@Service
public class PhotoImportService {

    private static final Logger log = LoggerFactory.getLogger(PhotoImportService.class);
    private static final int MAX_FILES_PER_RUN = 500;
    private static final Map<String, String> MIME_BY_EXTENSION = Map.of(
            "jpg", "image/jpeg", "jpeg", "image/jpeg", "png", "image/png");

    private final PhotoRepository photoRepository;
    private final StorageService storageService;
    private final StorageProperties storageProperties;
    private final PhotoMetaExtractor metaExtractor;
    private final PersonRepository personRepository;

    public PhotoImportService(PhotoRepository photoRepository,
                              StorageService storageService,
                              StorageProperties storageProperties,
                              PhotoMetaExtractor metaExtractor,
                              PersonRepository personRepository) {
        this.photoRepository = photoRepository;
        this.storageService = storageService;
        this.storageProperties = storageProperties;
        this.metaExtractor = metaExtractor;
        this.personRepository = personRepository;
    }

    @Transactional
    public ImportInboxResponse importInbox() {
        AuthUser user = FamilyContext.require();
        Long familyId = user.familyId();
        Long personId = user.personId();
        ZoneId zone = zoneOf(personId);

        Path inboxDir = Path.of(storageProperties.localRoot()).resolve("inbox").toAbsolutePath().normalize();
        List<Path> files;
        try {
            Files.createDirectories(inboxDir);
            try (var stream = Files.list(inboxDir)) {
                files = stream.filter(Files::isRegularFile).sorted().toList();
            }
        } catch (IOException e) {
            throw new BusinessException("inbox 폴더를 읽을 수 없습니다.");
        }

        int imported = 0;
        int duplicates = 0;
        List<ImportError> errors = new ArrayList<>();

        for (Path file : files.stream().limit(MAX_FILES_PER_RUN).toList()) {
            String filename = file.getFileName().toString();
            try {
                String mimeType = mimeTypeOf(filename);
                if (mimeType == null) {
                    errors.add(new ImportError(filename, "지원하지 않는 형식"));
                    continue;
                }

                byte[] content = Files.readAllBytes(file);
                String hash = sha256Hex(content);

                // 진짜 재백필(같은 파일을 두 번 넣음) — 이미 같은 가족+해시+standalone+본인 행이 있으면 건너뜀.
                var reupload = photoRepository.findByFamilyIdAndPhotoHashAndDiaryIdAndCreatedBy(
                        familyId, hash, null, personId);
                if (reupload.isPresent() && storageService.exists(reupload.get().getStorageKey())) {
                    Files.delete(file);
                    duplicates++;
                    continue;
                }

                // 가족 내 다른 곳(다른 기록 등)에 이미 올라간 같은 사진 — storageKey 공유하는 새 standalone 행만 생성.
                var sameHash = photoRepository.findFirstByFamilyIdAndPhotoHash(familyId, hash);
                if (sameHash.isPresent() && storageService.exists(sameHash.get().getStorageKey())) {
                    Photo matched = sameHash.get();
                    Photo clone = new Photo(familyId, null, matched.getStorageKey(), filename, hash, null,
                            matched.getFileSize(), matched.getMimeType());
                    clone.fillMissingMeta(new PhotoMeta(matched.getTakenAt(), matched.getWidth(), matched.getHeight()));
                    photoRepository.saveAndFlush(clone);
                    Files.delete(file);
                    imported++;
                    continue;
                }

                // 완전히 새 사진 — EXIF 추출 후 정식 스토리지 경로로 이동.
                PhotoMeta meta = metaExtractor.extract(content, mimeType, zone);
                String storageKey = storageService.generateKey(familyId, filename, meta.takenAt());
                storageService.store(storageKey, content);
                Photo photo = new Photo(familyId, null, storageKey, filename, hash,
                        meta.takenAt(), (long) content.length, mimeType);
                photo.completeMeta(meta.width(), meta.height());
                photoRepository.saveAndFlush(photo);
                Files.delete(file);
                imported++;
            } catch (Exception e) {
                log.warn("inbox 사진 가져오기 실패 file={}, reason={}", filename, e.toString());
                errors.add(new ImportError(filename, "처리 실패"));
            }
        }

        return new ImportInboxResponse(imported, duplicates, errors);
    }

    private @Nullable String mimeTypeOf(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return null;
        }
        return MIME_BY_EXTENSION.get(filename.substring(dot + 1).toLowerCase());
    }

    private String sha256Hex(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (Exception e) {
            throw new IllegalStateException("해시 계산 실패", e);
        }
    }

    /** 업로더(현재 사용자) person.timezone — 조회 실패해도 방어적으로 Asia/Seoul. */
    private ZoneId zoneOf(Long personId) {
        try {
            return personRepository.findById(personId)
                    .map(p -> ZoneId.of(p.getTimezone()))
                    .orElse(ZoneId.of("Asia/Seoul"));
        } catch (Exception e) {
            return ZoneId.of("Asia/Seoul");
        }
    }
}
