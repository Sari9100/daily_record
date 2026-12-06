package com.familyos.person.service;

import com.familyos.person.entity.MemberColor;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 가족 구성원별 실제 색 (problems/15 §3 B1 수정 — 위치 고정 방식).
 *
 * <p>① 본인이 고른 색(explicit)을 먼저 확정(같은 색을 여러 명이 고른 경우 person id 작은 쪽 우선, 나머지는
 * 기본 배정으로 넘김) ② explicit이 없는 구성원은 **person id 오름차순 순서상의 자기 위치**(i번째 →
 * {@code palette[i % 8]})가 기본 색이다 — 다른 사람이 explicit으로 그 색을 쓰고 있을 때만 다음 색으로 넘어간다.
 * 이렇게 하면 "누군가 새로 색을 고른다"는 사실 자체가 나와 무관한 다른 구성원의 기본 색을 밀어내지 않는다
 * (이전 방식: 안 쓰인 색을 모아 순서대로 재배정 — 한 명이 색을 바꾸면 전원의 기본 색이 밀렸다).
 */
public final class MemberColorResolver {

    private MemberColorResolver() {
    }

    public static Map<Long, MemberColor> resolve(List<Long> personIds, Map<Long, MemberColor> explicit) {
        List<Long> sorted = personIds.stream().distinct().sorted().toList();
        MemberColor[] palette = MemberColor.values();
        Map<Long, MemberColor> result = new LinkedHashMap<>();
        Set<MemberColor> explicitUsed = new HashSet<>();

        // ① explicit 확정 — 충돌 시 person id 작은 쪽(= sorted 순회 순서) 우선
        for (Long id : sorted) {
            MemberColor c = explicit.get(id);
            if (c != null && explicitUsed.add(c)) {
                result.put(id, c);
            }
        }

        // ② 위치 고정 기본 색 — 남이 explicit으로 그 색을 쓰면 다음 빈 색으로 넘어간다
        Set<MemberColor> used = new HashSet<>(explicitUsed);
        for (int i = 0; i < sorted.size(); i++) {
            Long id = sorted.get(i);
            if (result.containsKey(id)) {
                continue;
            }
            MemberColor c = palette[i % palette.length];
            for (int k = 1; used.contains(c) && k < palette.length; k++) {
                c = palette[(i + k) % palette.length];
            }
            used.add(c);
            result.put(id, c);
        }
        return result;
    }
}
