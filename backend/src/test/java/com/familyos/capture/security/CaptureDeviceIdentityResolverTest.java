package com.familyos.capture.security;

import com.familyos.capture.entity.CaptureDevice;
import com.familyos.capture.entity.CapturePlatform;
import com.familyos.capture.repository.CaptureDeviceRepository;
import com.familyos.common.error.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** architecture/53 §1.4 — 기기 토큰 해석: 조회→revoked/not-found 판정→last_seen_at 갱신. */
@ExtendWith(MockitoExtension.class)
class CaptureDeviceIdentityResolverTest {

    @Mock CaptureDeviceRepository deviceRepository;

    CaptureDeviceIdentityResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new CaptureDeviceIdentityResolver(deviceRepository);
    }

    private CaptureDevice activeDevice() {
        CaptureDevice device = new CaptureDevice(1L, 5L, "내 폰", CapturePlatform.ANDROID, "irrelevant-hash");
        ReflectionTestUtils.setField(device, "id", 10L);
        return device;
    }

    @Test
    void 유효한_토큰은_신원을_반환하고_last_seen_at을_갱신한다() {
        CaptureDevice device = activeDevice();
        when(deviceRepository.findByTokenHash(org.mockito.ArgumentMatchers.anyString())).thenReturn(Optional.of(device));

        CaptureDeviceIdentity identity = resolver.resolve("raw-token");

        assertThat(identity.deviceId()).isEqualTo(10L);
        assertThat(identity.familyId()).isEqualTo(1L);
        assertThat(identity.personId()).isEqualTo(5L);
        assertThat(device.getLastSeenAt()).isNotNull();
        verify(deviceRepository).save(device);
    }

    @Test
    void 못_찾으면_401_TOKEN_INVALID() {
        when(deviceRepository.findByTokenHash(org.mockito.ArgumentMatchers.anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> resolver.resolve("forged"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo("TOKEN_INVALID");
    }

    @Test
    void 폐기된_토큰은_401_TOKEN_REVOKED() {
        CaptureDevice device = activeDevice();
        device.revoke(Instant.now());
        when(deviceRepository.findByTokenHash(org.mockito.ArgumentMatchers.anyString())).thenReturn(Optional.of(device));

        assertThatThrownBy(() -> resolver.resolve("revoked-token"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo("TOKEN_REVOKED");
    }
}
