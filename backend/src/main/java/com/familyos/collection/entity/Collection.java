package com.familyos.collection.entity;

import com.familyos.common.entity.FamilyScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

/**
 * 이벤트 묶음(앨범/여행 등). 가족 전체 공유(visibility 없음).
 *
 * <p>[UX-D C1, architecture/51] cover_photo_id 는 {@code PUT /collections/{id}/cover}로 지정/해제한다
 * (검증은 {@code CollectionService}). 저장된 지정값일 뿐 — 실제 노출 여부는 보는 사람 기준으로 서비스가
 * 매번 다시 계산한다(C3, 응답의 {@code coverUrl}).
 */
@Entity
@Table(name = "collection")
public class Collection extends FamilyScopedEntity {

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private @Nullable String description;

    @Column(name = "cover_photo_id")
    private @Nullable Long coverPhotoId;

    @Column(name = "started_at")
    private @Nullable Instant startedAt;

    @Column(name = "ended_at")
    private @Nullable Instant endedAt;

    protected Collection() {
    }

    public Collection(Long familyId, String name, @Nullable String description,
                      @Nullable Instant startedAt, @Nullable Instant endedAt) {
        setFamilyId(familyId);
        this.name = name;
        this.description = description;
        this.startedAt = startedAt;
        this.endedAt = endedAt;
    }

    public String getName() {
        return name;
    }

    public @Nullable String getDescription() {
        return description;
    }

    public @Nullable Long getCoverPhotoId() {
        return coverPhotoId;
    }

    public @Nullable Instant getStartedAt() {
        return startedAt;
    }

    public @Nullable Instant getEndedAt() {
        return endedAt;
    }

    public void update(String name, @Nullable String description,
                       @Nullable Instant startedAt, @Nullable Instant endedAt) {
        this.name = name;
        this.description = description;
        this.startedAt = startedAt;
        this.endedAt = endedAt;
    }

    /** [UX-D C1] 전체 수정 PUT과 별개 — 이 메서드로만 바뀐다(실수로 지워지지 않게). */
    public void changeCoverPhoto(@Nullable Long photoId) {
        this.coverPhotoId = photoId;
    }
}
