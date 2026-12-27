package com.familyos.capture.repository;

import com.familyos.capture.entity.CaptureAppCode;
import com.familyos.capture.entity.CaptureNotification;
import com.familyos.capture.entity.CaptureStatus;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;

/**
 * architecture/53 D6 — 모든 조회 메서드가 {@code familyId}를 명시적 파라미터로 받는다(타 가족 알림이
 * 섞여 나가지 않도록). {@code MyBatisFamilyIdConventionTest}는 MyBatis XML 매퍼만 대상이라 이
 * 리포지토리는 그 테스트의 적용 대상이 아니다(D6 — 알려진 한계, problems/01).
 */
public interface CaptureNotificationRepository extends JpaRepository<CaptureNotification, Long> {

    /** §1.6 재수신 판별 — 같은 가족·기기·앱·content_hash가 cutoff(60초 전) 이후에 이미 있었는지. */
    boolean existsByFamilyIdAndDeviceIdAndAppCodeAndContentHashAndReceivedAtGreaterThanEqual(
            Long familyId, Long deviceId, CaptureAppCode appCode, String contentHash, Instant cutoff);

    /** 받은 알림 목록 화면 — 가족 전체, 최신순. */
    Page<CaptureNotification> findByFamilyIdOrderByReceivedAtDesc(Long familyId, Pageable pageable);

    /** 받은 알림 목록 화면 — 상태 필터. */
    Page<CaptureNotification> findByFamilyIdAndStatusOrderByReceivedAtDesc(
            Long familyId, CaptureStatus status, Pageable pageable);

    /** 테스트 전용 — 단건 조회(가족 격리 포함). */
    @Nullable CaptureNotification findByIdAndFamilyId(Long id, Long familyId);
}
