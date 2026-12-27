package com.familyos.capture.repository;

import com.familyos.capture.entity.CaptureDevice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * architecture/53 D6 — MyBatis를 쓰지 않고, 평범한 Spring Data JPA 리포지토리 +
 * 메서드 시그니처의 명시적 {@code familyId}로 가족 격리를 보장한다({@code notification}/
 * {@code push_subscription}과 같은 관례). {@link #findByTokenHash}만 예외 — 기기 토큰 자체가
 * family를 모른 채 들어오는 신원 해석 입구(architecture/53 §1.4)이고, UNIQUE 해시 1건만 조회해
 * 그 결과로 family를 "알아내는" 자리이므로 familyId를 미리 받을 수 없다.
 */
public interface CaptureDeviceRepository extends JpaRepository<CaptureDevice, Long> {

    /** §1.4 — 기기 토큰 신원 해석. 전역 UNIQUE(token_hash) 1건 조회. */
    Optional<CaptureDevice> findByTokenHash(String tokenHash);

    /** 기기 관리 화면(JWT) — 본인 기기 목록. */
    List<CaptureDevice> findByFamilyIdAndPersonId(Long familyId, Long personId);

    /** 기기 폐기(JWT) — 본인 것만, 다른 가족·다른 사람 기기는 404로 숨긴다. */
    Optional<CaptureDevice> findByIdAndFamilyIdAndPersonId(Long id, Long familyId, Long personId);
}
