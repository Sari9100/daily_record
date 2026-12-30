package com.familyos.photo.service;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.person.repository.PersonRepository;
import com.familyos.photo.dto.ImportInboxResponse;
import com.familyos.photo.dto.ImportInboxResponse.ImportError;
import com.familyos.photo.dto.InboxFileResponse;
import com.familyos.photo.entity.Photo;
import com.familyos.photo.meta.PhotoMeta;
import com.familyos.photo.meta.PhotoMetaExtractor;
import com.familyos.photo.repository.PhotoRepository;
import com.familyos.storage.StorageProperties;
import com.familyos.storage.StorageService;
import com.familyos.storage.UrlSigner;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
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
    private final UrlSigner urlSigner;

    public PhotoImportService(PhotoRepository photoRepository,
                              StorageService storageService,
                              StorageProperties storageProperties,
                              PhotoMetaExtractor metaExtractor,
                              PersonRepository personRepository,
                              UrlSigner urlSigner) {
        this.photoRepository = photoRepository;
        this.storageService = storageService;
        this.storageProperties = storageProperties;
        this.metaExtractor = metaExtractor;
        this.personRepository = personRepository;
        this.urlSigner = urlSigner;
    }

    /** [architecture/64 후속] 가져오기 전 미리보기 — 아직 등록 안 된 inbox 파일 목록(인증만 필요). */
    public List<InboxFileResponse> listInboxFiles() {
        FamilyContext.require(); // 로그인만 확인 — 목록 자체는 가족 구분 없이 공유 inbox 하나
        return listInboxPaths().stream()
                .map(f -> {
                    String filename = f.getFileName().toString();
                    long size;
                    try {
                        size = Files.size(f);
                    } catch (IOException e) {
                        size = 0;
                    }
                    return new InboxFileResponse(filename, size, mimeTypeOf(filename) != null, signedInboxUrl(filename));
                })
                .toList();
    }

    /** inbox 파일 미리보기 썸네일 — 서명+만료만 검증(capability URL, permitAll). */
    public RawInboxFile loadInboxRaw(String filename, long exp, String sig) {
        if (!urlSigner.isValid(inboxSignKey(filename), exp, sig)) {
            throw new NotFoundException("파일을 찾을 수 없습니다.");
        }
        Path file = resolveInboxFile(filename);
        if (!Files.exists(file)) {
            throw new NotFoundException("파일을 찾을 수 없습니다.");
        }
        try {
            return new RawInboxFile(Files.readAllBytes(file), mimeTypeOf(filename));
        } catch (IOException e) {
            throw new BusinessException("파일을 읽을 수 없습니다.");
        }
    }

    /** 등록하지 않을 파일을 가져오기 전에 inbox에서 바로 삭제(DB 행 생성 없음). */
    public void deleteInboxFile(String filename) {
        FamilyContext.require();
        try {
            Files.deleteIfExists(resolveInboxFile(filename));
        } catch (IOException e) {
            throw new BusinessException("파일 삭제에 실패했습니다.");
        }
    }

    @Transactional
    public ImportInboxResponse importInbox() {
        AuthUser user = FamilyContext.require();
        Long familyId = user.familyId();
        Long personId = user.personId();
        ZoneId zone = zoneOf(personId);
        List<Path> files = listInboxPaths();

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

    private Path inboxDir() {
        Path dir = Path.of(storageProperties.localRoot()).resolve("inbox").toAbsolutePath().normalize();
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new BusinessException("inbox 폴더를 만들 수 없습니다.");
        }
        return dir;
    }

    private List<Path> listInboxPaths() {
        Path dir = inboxDir();
        try (var stream = Files.list(dir)) {
            return stream.filter(Files::isRegularFile).sorted().toList();
        } catch (IOException e) {
            throw new BusinessException("inbox 폴더를 읽을 수 없습니다.");
        }
    }

    /** 경로 탈출 차단(파일명에 "/"·".." 금지) + inbox 하위 강제. */
    private Path resolveInboxFile(String filename) {
        if (filename == null || filename.isBlank() || filename.contains("/") || filename.contains("\\")
                || filename.contains("..")) {
            throw new BusinessException("잘못된 파일명입니다.");
        }
        Path dir = inboxDir();
        Path resolved = dir.resolve(filename).normalize();
        if (!resolved.startsWith(dir)) {
            throw new BusinessException("잘못된 파일명입니다.");
        }
        return resolved;
    }

    /** photoId 서명과 섞이지 않도록 네임스페이스를 둔다. */
    private String inboxSignKey(String filename) {
        return "inbox:" + filename;
    }

    private String signedInboxUrl(String filename) {
        long exp = urlSigner.expiryEpochSecond();
        String sig = urlSigner.sign(inboxSignKey(filename), exp);
        String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8);
        return "/api/v1/photos/inbox/raw?filename=" + encoded + "&exp=" + exp + "&sig=" + sig;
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

    /** inbox 미리보기 raw 서빙 결과. */
    public record RawInboxFile(byte[] content, @Nullable String mimeType) {
    }
}
