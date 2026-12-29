package com.familyos.capture.service;

import com.familyos.capture.dto.CaptureIngestAckResponse;
import com.familyos.capture.entity.CaptureAppCode;
import com.familyos.capture.entity.CaptureNotification;
import com.familyos.capture.entity.CaptureStatus;
import com.familyos.capture.repository.CaptureNotificationRepository;
import com.familyos.capture.security.CaptureDeviceIdentity;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.text.Normalizer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * architecture/53 §1.3·§1.6, §4-2 완료 기준: JSON/일반 텍스트 저장, NFC 정규화, 인증번호 필터링,
 * 재수신 판별, 413/400 판정 — {@link CaptureIngestService} 단위 테스트(리포지토리는 mock).
 */
@ExtendWith(MockitoExtension.class)
class CaptureIngestServiceTest {

    private static final CaptureDeviceIdentity IDENTITY = new CaptureDeviceIdentity(10L, 1L, 5L);

    @Mock CaptureNotificationRepository notificationRepository;

    CaptureIngestService service;

    @BeforeEach
    void setUp() {
        service = new CaptureIngestService(notificationRepository, new ObjectMapper());
    }

    private void stubSaveEcho() {
        when(notificationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private void stubNotDuplicate() {
        when(notificationRepository.existsByFamilyIdAndDeviceIdAndAppCodeAndContentHashAndReceivedAtGreaterThanEqual(
                anyLong(), anyLong(), any(), any(), any())).thenReturn(false);
    }

    @Test
    void JSON_본문이_저장된다() {
        stubNotDuplicate();
        stubSaveEcho();

        CaptureIngestAckResponse ack = service.ingest(IDENTITY, "KAKAOBANK", "application/json",
                "{\"title\":\"카카오뱅크\",\"subtitle\":\"승인\",\"body\":\"5,000원 결제\"}");

        ArgumentCaptor<CaptureNotification> captor = ArgumentCaptor.forClass(CaptureNotification.class);
        verify(notificationRepository).save(captor.capture());
        CaptureNotification saved = captor.getValue();
        assertThat(saved.getTitle()).isEqualTo("카카오뱅크");
        assertThat(saved.getSubtitle()).isEqualTo("승인");
        assertThat(saved.getBody()).isEqualTo("5,000원 결제");
        assertThat(saved.getAppCode()).isEqualTo(CaptureAppCode.KAKAOBANK);
        assertThat(saved.getAppCodeRaw()).isNull();
        assertThat(saved.getStatus()).isEqualTo(CaptureStatus.RECEIVED);
        assertThat(ack).isNotNull();
    }

    @Test
    void 일반_텍스트_본문은_첫_줄이_title_나머지가_body로_저장된다() {
        stubNotDuplicate();
        stubSaveEcho();

        service.ingest(IDENTITY, "SHINHANCARD", "text/plain", "신한카드 승인\n  5,000원 스타벅스\n감사합니다");

        ArgumentCaptor<CaptureNotification> captor = ArgumentCaptor.forClass(CaptureNotification.class);
        verify(notificationRepository).save(captor.capture());
        CaptureNotification saved = captor.getValue();
        assertThat(saved.getTitle()).isEqualTo("신한카드 승인");
        // 본문 앞쪽 공백을 트림하지 않는다(원안 §3.1 주의사항)
        assertThat(saved.getBody()).isEqualTo("  5,000원 스타벅스\n감사합니다");
        assertThat(saved.getSubtitle()).isNull();
    }

    @Test
    void 따옴표_줄바꿈_이모지_빈제목이_있어도_저장된다() {
        stubNotDuplicate();
        stubSaveEcho();

        String body = "\"출금\" 완료 😀\n둘째 줄";
        service.ingest(IDENTITY, null, "text/plain", "\n" + body);

        ArgumentCaptor<CaptureNotification> captor = ArgumentCaptor.forClass(CaptureNotification.class);
        verify(notificationRepository).save(captor.capture());
        CaptureNotification saved = captor.getValue();
        assertThat(saved.getTitle()).isEmpty();
        assertThat(saved.getBody()).isEqualTo(body);
    }

    @Test
    void 자모가_분리된_한글이_NFC로_정규화되어_저장된다() {
        stubNotDuplicate();
        stubSaveEcho();
        String nfc = "한글 테스트";
        String nfd = Normalizer.normalize(nfc, Normalizer.Form.NFD);
        assertThat(nfd).isNotEqualTo(nfc); // 전제 확인 — 실제로 분리된 형태인지

        service.ingest(IDENTITY, null, "text/plain", nfd);

        ArgumentCaptor<CaptureNotification> captor = ArgumentCaptor.forClass(CaptureNotification.class);
        verify(notificationRepository).save(captor.capture());
        assertThat(captor.getValue().getTitle()).isEqualTo(nfc);
    }

    @Test
    void 인증번호_알림은_저장하지_않고_202에_해당하는_ack만_반환한다() {
        CaptureIngestAckResponse ack = service.ingest(IDENTITY, "KAKAOBANK", "text/plain", "인증번호는 123456입니다");

        assertThat(ack.id()).isNull();
        verify(notificationRepository, never()).save(any());
        verify(notificationRepository, never())
                .existsByFamilyIdAndDeviceIdAndAppCodeAndContentHashAndReceivedAtGreaterThanEqual(
                        anyLong(), anyLong(), any(), any(), any());
    }

    @Test
    void 비밀번호_키워드도_인증번호와_같이_걸러진다() {
        CaptureIngestAckResponse ack = service.ingest(IDENTITY, null, "text/plain", "임시 비밀번호 안내\nabc123");

        assertThat(ack.id()).isNull();
        verify(notificationRepository, never()).save(any());
    }

    @Test
    void 제목_본문이_모두_공백이면_400에_해당하는_예외() {
        assertThatThrownBy(() -> service.ingest(IDENTITY, null, "text/plain", "   \n   "))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
        verify(notificationRepository, never()).save(any());
    }

    @Test
    void 본문이_8KB를_넘으면_413에_해당하는_예외() {
        String big = "x".repeat(8 * 1024 + 1);
        assertThatThrownBy(() -> service.ingest(IDENTITY, null, "text/plain", big))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.PAYLOAD_TOO_LARGE);
        verify(notificationRepository, never()).save(any());
    }

    @Test
    void 화이트리스트_밖_앱코드는_UNKNOWN으로_저장되고_원래_값이_보존된다() {
        stubNotDuplicate();
        stubSaveEcho();

        service.ingest(IDENTITY, "SOME_NEW_BANK_APP", "text/plain", "제목\n본문");

        ArgumentCaptor<CaptureNotification> captor = ArgumentCaptor.forClass(CaptureNotification.class);
        verify(notificationRepository).save(captor.capture());
        CaptureNotification saved = captor.getValue();
        assertThat(saved.getAppCode()).isEqualTo(CaptureAppCode.UNKNOWN);
        assertThat(saved.getAppCodeRaw()).isEqualTo("SOME_NEW_BANK_APP");
    }

    @Test
    void 같은_기기_앱_내용이_60초_이내_재수신되면_DUPLICATE로_저장된다() {
        when(notificationRepository.existsByFamilyIdAndDeviceIdAndAppCodeAndContentHashAndReceivedAtGreaterThanEqual(
                eq(1L), eq(10L), eq(CaptureAppCode.KAKAOBANK), any(), any())).thenReturn(true);
        stubSaveEcho();

        service.ingest(IDENTITY, "KAKAOBANK", "text/plain", "제목\n본문");

        ArgumentCaptor<CaptureNotification> captor = ArgumentCaptor.forClass(CaptureNotification.class);
        verify(notificationRepository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(CaptureStatus.DUPLICATE);
    }
}
