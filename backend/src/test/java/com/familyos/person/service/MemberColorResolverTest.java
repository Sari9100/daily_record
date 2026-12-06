package com.familyos.person.service;

import com.familyos.person.entity.MemberColor;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * architecture/17 §9-T5 + problems/15 §3(B1 수정 — 위치 고정 방식): 구성원 색 기본 배정 순서,
 * explicit 충돌, 8명 초과 재사용, 그리고 "다른 사람의 선택이 내 기본 색에 영향을 주지 않는다".
 */
class MemberColorResolverTest {

    @Test
    void explicit이_없으면_person_id_오름차순으로_팔레트_순서대로_배정한다() {
        Map<Long, MemberColor> result = MemberColorResolver.resolve(List.of(3L, 1L, 2L), Map.of());

        assertThat(result.get(1L)).isEqualTo(MemberColor.ORANGE);
        assertThat(result.get(2L)).isEqualTo(MemberColor.AMBER);
        assertThat(result.get(3L)).isEqualTo(MemberColor.VIOLET);
    }

    @Test
    void explicit_색은_그대로_확정된다() {
        Map<Long, MemberColor> explicit = Map.of(2L, MemberColor.TEAL);
        Map<Long, MemberColor> result = MemberColorResolver.resolve(List.of(1L, 2L), explicit);

        assertThat(result.get(2L)).isEqualTo(MemberColor.TEAL);
        // 1L 은 남은 팔레트(TEAL 제외) 첫 색인 ORANGE
        assertThat(result.get(1L)).isEqualTo(MemberColor.ORANGE);
    }

    @Test
    void 같은_색을_여러명이_고르면_person_id_작은_쪽이_우선한다() {
        Map<Long, MemberColor> explicit = new HashMap<>();
        explicit.put(5L, MemberColor.SKY);
        explicit.put(2L, MemberColor.SKY); // 충돌 — person id 작은 2L 이 우선
        Map<Long, MemberColor> result = MemberColorResolver.resolve(List.of(2L, 5L), explicit);

        assertThat(result.get(2L)).isEqualTo(MemberColor.SKY);
        assertThat(result.get(5L)).isNotEqualTo(MemberColor.SKY); // 기본 배정으로 넘어감
        // 위치 고정: 5L 은 정렬순서상 두번째(index1) → 자기 위치 기본색 AMBER(비어있으므로 그대로 배정)
        assertThat(result.get(5L)).isEqualTo(MemberColor.AMBER);
    }

    @Test
    void 팔레트_8색을_넘는_구성원은_재사용하되_결과는_결정적이다() {
        List<Long> ids = List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L);
        Map<Long, MemberColor> result = MemberColorResolver.resolve(ids, Map.of());

        assertThat(result).hasSize(10);
        // 1~8번째는 위치 고정으로 8색을 겹치지 않게 하나씩: ORANGE..BROWN
        List<MemberColor> firstEight = ids.subList(0, 8).stream().map(result::get).toList();
        assertThat(firstEight).doesNotHaveDuplicates();
        assertThat(result.get(1L)).isEqualTo(MemberColor.ORANGE);
        assertThat(result.get(8L)).isEqualTo(MemberColor.BROWN);
        // 9·10번째는 8색이 전부 사용 중이라 필연적으로 겹친다(팔레트 재사용, 스펙 의도) — 그래도 결과는 결정적이어야 한다
        Map<Long, MemberColor> resultAgain = MemberColorResolver.resolve(ids, Map.of());
        assertThat(resultAgain).isEqualTo(result); // 같은 입력 → 같은 결과(결정적)
    }

    @Test
    void 중복_personId는_한_번만_처리된다() {
        Map<Long, MemberColor> result = MemberColorResolver.resolve(List.of(1L, 1L, 2L), Map.of());

        assertThat(result).hasSize(2);
    }

    // ---- problems/15 §3 B1 수정 검증 ----

    @Test
    void 다른_사람이_새로_색을_골라도_내_기본_색은_바뀌지_않는다() {
        Map<Long, MemberColor> before = MemberColorResolver.resolve(List.of(1L, 2L), Map.of());
        assertThat(before.get(2L)).isEqualTo(MemberColor.AMBER); // 2L 의 위치 기본색

        // 1L 이 아무도 안 쓰는 TEAL 을 고름 — 2L 과는 무관해야 한다
        Map<Long, MemberColor> after = MemberColorResolver.resolve(List.of(1L, 2L), Map.of(1L, MemberColor.TEAL));

        assertThat(after.get(1L)).isEqualTo(MemberColor.TEAL);
        assertThat(after.get(2L)).isEqualTo(MemberColor.AMBER); // 그대로 — 밀리지 않는다(수정 전 버그였음)
    }

    @Test
    void 내가_null로_되돌리면_내_색만_바뀐다() {
        Map<Long, MemberColor> withExplicit = MemberColorResolver.resolve(List.of(1L, 2L), Map.of(1L, MemberColor.TEAL));
        assertThat(withExplicit.get(1L)).isEqualTo(MemberColor.TEAL);
        assertThat(withExplicit.get(2L)).isEqualTo(MemberColor.AMBER);

        // 1L 이 explicit 을 지움(null 로 되돌림)
        Map<Long, MemberColor> afterReset = MemberColorResolver.resolve(List.of(1L, 2L), Map.of());

        assertThat(afterReset.get(1L)).isEqualTo(MemberColor.ORANGE); // 자기 위치 기본색으로 복귀
        assertThat(afterReset.get(2L)).isEqualTo(MemberColor.AMBER); // 2L 은 영향 없음
    }

    @Test
    void 구성원이_추가돼도_기존_구성원_색은_유지된다() {
        Map<Long, MemberColor> before = MemberColorResolver.resolve(List.of(1L, 2L), Map.of());
        assertThat(before.get(1L)).isEqualTo(MemberColor.ORANGE);
        assertThat(before.get(2L)).isEqualTo(MemberColor.AMBER);

        // 새 구성원(3L, 가장 큰 id) 추가 — 기존 두 명의 색은 그대로
        Map<Long, MemberColor> after = MemberColorResolver.resolve(List.of(1L, 2L, 3L), Map.of());

        assertThat(after.get(1L)).isEqualTo(MemberColor.ORANGE);
        assertThat(after.get(2L)).isEqualTo(MemberColor.AMBER);
        assertThat(after.get(3L)).isEqualTo(MemberColor.VIOLET);
    }
}
