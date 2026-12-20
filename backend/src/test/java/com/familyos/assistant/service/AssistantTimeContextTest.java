package com.familyos.assistant.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** HF-2 D1(architecture/49): prefix 형식·자정 경계·요일 한글 표기. */
class AssistantTimeContextTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    @Test
    void 기본_형식() {
        ZonedDateTime now = ZonedDateTime.of(2026, 12, 20, 15, 3, 0, 0, KST);

        assertThat(AssistantTimeContext.prefix(now)).isEqualTo("[지금: 2026-12-20(일) 15:03 한국 시간]\n");
    }

    @Test
    void 자정_직전() {
        ZonedDateTime now = ZonedDateTime.of(2026, 12, 20, 23, 59, 0, 0, KST);

        assertThat(AssistantTimeContext.prefix(now)).isEqualTo("[지금: 2026-12-20(일) 23:59 한국 시간]\n");
    }

    @Test
    void 자정_직후() {
        ZonedDateTime now = ZonedDateTime.of(2026, 12, 21, 0, 0, 0, 0, KST);

        assertThat(AssistantTimeContext.prefix(now)).isEqualTo("[지금: 2026-12-21(월) 00:00 한국 시간]\n");
    }

    @ParameterizedTest
    @CsvSource({
            "2026-12-14,월",
            "2026-12-15,화",
            "2026-12-16,수",
            "2026-12-17,목",
            "2026-12-18,금",
            "2026-12-19,토",
            "2026-12-20,일",
    })
    void 요일_7개_한글_표기(String date, String expectedWeekday) {
        ZonedDateTime now = ZonedDateTime.of(
                java.time.LocalDate.parse(date).atTime(9, 0), KST);

        assertThat(AssistantTimeContext.prefix(now)).isEqualTo("[지금: " + date + "(" + expectedWeekday + ") 09:00 한국 시간]\n");
    }
}
