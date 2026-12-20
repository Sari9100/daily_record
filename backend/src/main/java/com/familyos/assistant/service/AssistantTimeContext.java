package com.familyos.assistant.service;

import java.time.DayOfWeek;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * [HF-2 D1, architecture/49] 앱 채팅이 Hermes로 보내는 텍스트 앞에만 붙이는 현재 시각 안내 — 날짜
 * 표현이 없는 요청에도 비서가 "지금"을 기준으로 진행하게 한다(D2). DB 저장 메시지·화면 표시는 원문
 * 그대로 두고 바꾸지 않는다. 전역 Clock 빈은 두지 않는다 — 호출 측이 {@code ZonedDateTime.now(ZoneId.of("Asia/Seoul"))}를
 * 직접 넘긴다(테스트에서 임의 시각을 넣기 쉽도록).
 */
public final class AssistantTimeContext {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private static final Map<DayOfWeek, String> KOREAN_WEEKDAY = Map.of(
            DayOfWeek.MONDAY, "월",
            DayOfWeek.TUESDAY, "화",
            DayOfWeek.WEDNESDAY, "수",
            DayOfWeek.THURSDAY, "목",
            DayOfWeek.FRIDAY, "금",
            DayOfWeek.SATURDAY, "토",
            DayOfWeek.SUNDAY, "일");

    private AssistantTimeContext() {
    }

    /** {@code "[지금: 2026-12-20(일) 15:03 한국 시간]\n"} 형식. {@code nowKst}는 이미 한국 시간이어야 한다(변환하지 않음). */
    public static String prefix(ZonedDateTime nowKst) {
        String weekday = KOREAN_WEEKDAY.get(nowKst.getDayOfWeek());
        return "[지금: " + nowKst.format(DATE) + "(" + weekday + ") " + nowKst.format(TIME) + " 한국 시간]\n";
    }
}
