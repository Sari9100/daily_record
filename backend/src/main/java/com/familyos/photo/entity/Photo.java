package com.familyos.photo.entity;

import com.familyos.common.entity.FamilyScopedEntity;
import com.familyos.photo.meta.PhotoMeta;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

/**
 * 사진. diary 에 연결되거나(diaryId) 독립일 수 있다.
 *
 * <p>2단계 업로드: presign 시 행 생성(storageKey 발급), 바이너리 업로드 후 complete 에서 width/height 확정.
 * photo_hash(SHA-256) 중복 시 기존 행 재사용(중복 업로드 방지). 권한은 연결된 diary 의 visibility 를 따른다.
 */
@Entity
@Table(name = "photo")
public class Photo extends FamilyScopedEntity {

    @Column(name = "diary_id")
    private @Nullable Long diaryId;

    @Column(name = "storage_key", nullable = false, updatable = false)
    private String storageKey;

    @Column(name = "original_filename", nullable = false)
    private String originalFilename;

    @Column(name = "photo_hash", nullable = false, updatable = false)
    private String photoHash;

    @Column(name = "width")
    private @Nullable Integer width;

    @Column(name = "height")
    private @Nullable Integer height;

    @Column(name = "taken_at")
    private @Nullable Instant takenAt;

    @Column(name = "file_size")
    private @Nullable Long fileSize;

    @Column(name = "mime_type")
    private @Nullable String mimeType;

    @Column(name = "collection_id")
    private @Nullable Long collectionId;

    protected Photo() {
    }

    public Photo(Long familyId, @Nullable Long diaryId, String storageKey, String originalFilename,
                 String photoHash, @Nullable Instant takenAt, @Nullable Long fileSize, @Nullable String mimeType) {
        setFamilyId(familyId);
        this.diaryId = diaryId;
        this.storageKey = storageKey;
        this.originalFilename = originalFilename;
        this.photoHash = photoHash;
        this.takenAt = takenAt;
        this.fileSize = fileSize;
        this.mimeType = mimeType;
    }

    public @Nullable Long getDiaryId() {
        return diaryId;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public String getPhotoHash() {
        return photoHash;
    }

    public @Nullable Integer getWidth() {
        return width;
    }

    public @Nullable Integer getHeight() {
        return height;
    }

    public @Nullable Instant getTakenAt() {
        return takenAt;
    }

    public @Nullable Long getFileSize() {
        return fileSize;
    }

    public @Nullable String getMimeType() {
        return mimeType;
    }

    public @Nullable Long getCollectionId() {
        return collectionId;
    }

    /**
     * complete 단계: 메타 확정. 요청 값이 null 이 아닐 때만 덮어쓴다(F6) — null 로 기존(서버가 미리
     * 채운) 값을 지우지 않는다.
     */
    public void completeMeta(@Nullable Integer width, @Nullable Integer height) {
        if (width != null) {
            this.width = width;
        }
        if (height != null) {
            this.height = height;
        }
    }

    /**
     * 서버(EXIF) 추출 메타로 <b>비어있는 필드만</b> 채운다. 클라이언트가 이미 값을 보냈으면(1.1 우선순위
     * 규칙) 덮어쓰지 않는다 — {@code takenAt}·{@code width}·{@code height} 각각 독립적으로 판단.
     */
    public void fillMissingMeta(PhotoMeta meta) {
        if (this.takenAt == null && meta.takenAt() != null) {
            this.takenAt = meta.takenAt();
        }
        if (this.width == null && meta.width() != null) {
            this.width = meta.width();
        }
        if (this.height == null && meta.height() != null) {
            this.height = meta.height();
        }
    }

    /** 사용자가 직접 촬영일을 수정(architecture/55 P4) — EXIF/기존 값과 무관하게 무조건 덮어쓴다. */
    public void updateTakenAt(Instant takenAt) {
        this.takenAt = takenAt;
    }

    public void linkDiary(@Nullable Long diaryId) {
        this.diaryId = diaryId;
    }

    /** [R-b §2.5] 이벤트 일괄 연결. */
    public void changeCollection(@Nullable Long collectionId) {
        this.collectionId = collectionId;
    }
}
