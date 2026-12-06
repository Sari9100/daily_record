package com.familyos.ledger.service;

import com.familyos.common.audit.SoftDeleteSupport;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.error.BusinessException;
import com.familyos.ledger.dto.CategoryRequest;
import com.familyos.ledger.dto.CategoryResponse;
import com.familyos.ledger.dto.CategoryUpdateRequest;
import com.familyos.ledger.entity.Category;
import com.familyos.ledger.entity.CategoryType;
import com.familyos.ledger.repository.CategoryRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * architecture/17 §9-T6: 카테고리 icon 저장·수정. 패턴 검증은 빈 검증(jakarta.validation) 영역이라
 * 서비스 단위테스트에서는 저장/수정 경로만 확인한다.
 */
@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    private static final Long FAMILY_ID = 1L;

    @Mock CategoryRepository categoryRepository;
    @Mock SoftDeleteSupport softDeleteSupport;

    CategoryService service;

    @BeforeEach
    void setUp() {
        service = new CategoryService(categoryRepository, softDeleteSupport);
        FamilyContext.set(new AuthUser(1L, 10L, FAMILY_ID, FamilyRole.PARENT));
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private Category category(Long id, String icon) {
        Category c = new Category(FAMILY_ID, "식비", CategoryType.EXPENSE, null, false, icon);
        ReflectionTestUtils.setField(c, "id", id);
        return c;
    }

    @Test
    void create_icon을_저장한다() {
        when(categoryRepository.save(any(Category.class))).thenAnswer(inv -> {
            Category c = inv.getArgument(0);
            ReflectionTestUtils.setField(c, "id", 1L);
            return c;
        });

        CategoryResponse res = service.create(new CategoryRequest("식비", CategoryType.EXPENSE, null, "fast-food-outline"));

        assertThat(res.icon()).isEqualTo("fast-food-outline");
    }

    @Test
    void create_icon없이도_생성된다() {
        when(categoryRepository.save(any(Category.class))).thenAnswer(inv -> inv.getArgument(0));

        CategoryResponse res = service.create(new CategoryRequest("식비", CategoryType.EXPENSE, null, null));

        assertThat(res.icon()).isNull();
    }

    @Test
    void update_icon을_변경한다() {
        Category existing = category(1L, "fast-food-outline");
        when(categoryRepository.findByIdAndFamilyId(1L, FAMILY_ID)).thenReturn(Optional.of(existing));

        CategoryResponse res = service.update(1L, new CategoryUpdateRequest("외식", null, "cafe-outline"));

        assertThat(res.name()).isEqualTo("외식");
        assertThat(res.icon()).isEqualTo("cafe-outline");
    }

    @Test
    void update_icon을_null로_지우면_기본아이콘으로_되돌아간다() {
        Category existing = category(1L, "fast-food-outline");
        when(categoryRepository.findByIdAndFamilyId(1L, FAMILY_ID)).thenReturn(Optional.of(existing));

        CategoryResponse res = service.update(1L, new CategoryUpdateRequest("식비", null, null));

        assertThat(res.icon()).isNull();
    }

    @Test
    void 시스템카테고리는_삭제할수없다() {
        Category system = new Category(FAMILY_ID, "기본", CategoryType.EXPENSE, null, true, null);
        ReflectionTestUtils.setField(system, "id", 1L);
        when(categoryRepository.findByIdAndFamilyId(1L, FAMILY_ID)).thenReturn(Optional.of(system));

        assertThatThrownBy(() -> service.delete(1L)).isInstanceOf(BusinessException.class);
    }
}
