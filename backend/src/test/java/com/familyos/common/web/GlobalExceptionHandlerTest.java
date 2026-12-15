package com.familyos.common.web;

import com.familyos.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * S4-H(H4/O9) — 매핑되지 않은 경로는 500이 아니라 404여야 한다(옛 탭이 지운 경로를 폴링하며 ERROR
 * 로그가 쌓이던 문제, problems/34 §5).
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void 매핑되지_않은_경로는_404다() {
        ResponseEntity<ApiResponse<Void>> response =
                handler.handleNoResourceFound(
                        new NoResourceFoundException(HttpMethod.GET, "/api/v1/없는경로", "No resource found"));

        assertThat(response.getStatusCode().value()).isEqualTo(404);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().success()).isFalse();
        assertThat(response.getBody().error().code()).isEqualTo(ErrorCode.NOT_FOUND.name());
    }
}
