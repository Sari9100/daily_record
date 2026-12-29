package com.familyos.capture.service;

import com.familyos.capture.dto.CaptureDeviceCreateRequest;
import com.familyos.capture.dto.CaptureDeviceCreateResponse;
import com.familyos.capture.dto.CaptureDeviceResponse;
import com.familyos.capture.dto.CaptureNotificationResponse;
import com.familyos.capture.entity.CaptureAppCode;
import com.familyos.capture.entity.CaptureDevice;
import com.familyos.capture.entity.CaptureNotification;
import com.familyos.capture.entity.CapturePlatform;
import com.familyos.capture.entity.CaptureStatus;
import com.familyos.capture.repository.CaptureDeviceRepository;
import com.familyos.capture.repository.CaptureNotificationRepository;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.error.NotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** architecture/53 §1.2·§1.4 — 기기 등록(토큰 1회 노출)·목록·폐기(본인 것만, D6). */
@ExtendWith(MockitoExtension.class)
class CaptureDeviceServiceTest {

    private static final Long FAMILY_ID = 1L;
    private static final Long PERSON_ID = 5L;
    private static final AuthUser ME = new AuthUser(PERSON_ID, null, FAMILY_ID, FamilyRole.PARENT);

    @Mock CaptureDeviceRepository deviceRepository;
    @Mock CaptureNotificationRepository notificationRepository;

    CaptureDeviceService service;

    @BeforeEach
    void setUp() {
        service = new CaptureDeviceService(deviceRepository, notificationRepository);
        FamilyContext.set(ME);
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    @Test
    void 기기_등록시_토큰_평문은_응답에만_담기고_DB에는_해시만_저장된다() {
        when(deviceRepository.save(any())).thenAnswer(inv -> {
            CaptureDevice device = inv.getArgument(0);
            ReflectionTestUtils.setField(device, "id", 1L);
            return device;
        });

        CaptureDeviceCreateResponse response = service.create(new CaptureDeviceCreateRequest("내 폰", CapturePlatform.ANDROID));

        assertThat(response.token()).isNotBlank();
        ArgumentCaptor<CaptureDevice> captor = ArgumentCaptor.forClass(CaptureDevice.class);
        verify(deviceRepository).save(captor.capture());
        CaptureDevice saved = captor.getValue();
        assertThat(saved.getFamilyId()).isEqualTo(FAMILY_ID);
        assertThat(saved.getPersonId()).isEqualTo(PERSON_ID);
        // 저장된 해시는 평문 토큰과 달라야 한다(해시만 저장, 역산 불가 전제)
        assertThat(saved.getTokenHash()).isNotEqualTo(response.token());
        assertThat(saved.getTokenHash()).hasSize(64); // SHA-256 hex
    }

    @Test
    void 목록은_본인_가족_본인_기기만_반환한다() {
        CaptureDevice device = new CaptureDevice(FAMILY_ID, PERSON_ID, "내 폰", CapturePlatform.IOS, "hash");
        when(deviceRepository.findByFamilyIdAndPersonId(FAMILY_ID, PERSON_ID)).thenReturn(List.of(device));

        List<CaptureDeviceResponse> result = service.list();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).name()).isEqualTo("내 폰");
        assertThat(result.get(0).isRevoked()).isFalse();
        verify(deviceRepository).findByFamilyIdAndPersonId(FAMILY_ID, PERSON_ID);
    }

    @Test
    void 본인_기기_폐기시_revoked_at이_채워진다() {
        CaptureDevice device = new CaptureDevice(FAMILY_ID, PERSON_ID, "내 폰", CapturePlatform.IOS, "hash");
        when(deviceRepository.findByIdAndFamilyIdAndPersonId(1L, FAMILY_ID, PERSON_ID)).thenReturn(Optional.of(device));

        service.revoke(1L);

        assertThat(device.isRevoked()).isTrue();
    }

    @Test
    void 다른_사람_기기거나_없으면_404로_숨긴다() {
        when(deviceRepository.findByIdAndFamilyIdAndPersonId(99L, FAMILY_ID, PERSON_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.revoke(99L)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void 받은_알림_목록은_본인_가족_familyId로_조회한다() {
        CaptureNotification notification = new CaptureNotification(FAMILY_ID, 1L, CaptureAppCode.KAKAOBANK, null,
                "제목", null, "본문", "hash", java.time.Instant.now(), CaptureStatus.RECEIVED, null);
        org.springframework.data.domain.Page<CaptureNotification> page =
                new org.springframework.data.domain.PageImpl<>(List.of(notification));
        when(notificationRepository.findByFamilyIdOrderByReceivedAtDesc(
                org.mockito.ArgumentMatchers.eq(FAMILY_ID), any())).thenReturn(page);

        com.familyos.common.web.PageResponse<CaptureNotificationResponse> result = service.notifications(null, 0, 20);

        assertThat(result.content()).hasSize(1);
        assertThat(result.content().get(0).title()).isEqualTo("제목");
        verify(notificationRepository).findByFamilyIdOrderByReceivedAtDesc(org.mockito.ArgumentMatchers.eq(FAMILY_ID), any());
        verify(notificationRepository, org.mockito.Mockito.never())
                .findByFamilyIdAndStatusOrderByReceivedAtDesc(any(), any(), any());
    }

    @Test
    void 상태_필터가_있으면_그_조건으로_조회한다() {
        org.springframework.data.domain.Page<CaptureNotification> empty =
                new org.springframework.data.domain.PageImpl<>(List.of());
        when(notificationRepository.findByFamilyIdAndStatusOrderByReceivedAtDesc(
                eq(FAMILY_ID), eq(CaptureStatus.DUPLICATE), any())).thenReturn(empty);

        service.notifications(CaptureStatus.DUPLICATE, 0, 20);

        verify(notificationRepository).findByFamilyIdAndStatusOrderByReceivedAtDesc(eq(FAMILY_ID), eq(CaptureStatus.DUPLICATE), any());
    }
}
