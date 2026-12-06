package com.familyos.ledger.entity;

import com.familyos.common.entity.FamilyScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;

/**
 * 가계부 카테고리 (계층, 기본 시딩 플래그).
 *
 * <p>가족 전체가 공유(visibility 없음). isSystem=true(기본 시딩)는 삭제 불가.
 */
@Entity
@Table(name = "category")
public class Category extends FamilyScopedEntity {

    @Column(name = "name", nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false)
    private CategoryType type;

    @Column(name = "parent_id")
    private @Nullable Long parentId;

    @Column(name = "is_system", nullable = false)
    private boolean isSystem;

    /** 아이콘(@expo/vector-icons Ionicons 이름). null = 유형별 기본 아이콘(클라이언트, S2). */
    @Column(name = "icon")
    private @Nullable String icon;

    protected Category() {
    }

    public Category(Long familyId, String name, CategoryType type, @Nullable Long parentId, boolean isSystem) {
        this(familyId, name, type, parentId, isSystem, null);
    }

    public Category(Long familyId, String name, CategoryType type, @Nullable Long parentId, boolean isSystem,
                    @Nullable String icon) {
        setFamilyId(familyId);
        this.name = name;
        this.type = type;
        this.parentId = parentId;
        this.isSystem = isSystem;
        this.icon = icon;
    }

    public String getName() {
        return name;
    }

    public CategoryType getType() {
        return type;
    }

    public @Nullable Long getParentId() {
        return parentId;
    }

    public boolean isSystem() {
        return isSystem;
    }

    public @Nullable String getIcon() {
        return icon;
    }

    public void update(String name, @Nullable Long parentId, @Nullable String icon) {
        this.name = name;
        this.parentId = parentId;
        this.icon = icon;
    }
}
