package com.familyos.push.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * [P4] {@link PushVapidProperties} 바인딩 등록 + 키가 없을 때 기동 시 WARN 1회만. 스케줄링
 * 활성화({@code @EnableScheduling})는 이미 {@code GoogleSchedulingConfig}가 전역으로 켜 두었으므로
 * 여기서 다시 켤 필요는 없다.
 */
@Configuration
@EnableConfigurationProperties(PushVapidProperties.class)
public class PushConfig {

    private static final Logger log = LoggerFactory.getLogger(PushConfig.class);

    private final PushVapidProperties vapidProperties;

    public PushConfig(PushVapidProperties vapidProperties) {
        this.vapidProperties = vapidProperties;
    }

    @PostConstruct
    void warnIfDisabled() {
        if (!vapidProperties.isEnabled()) {
            log.warn("VAPID 키가 설정되지 않아 웹 푸시를 끕니다(PUSH_VAPID_PUBLIC_KEY/PRIVATE_KEY/SUBJECT). "
                    + "그 밖의 기능은 그대로 동작합니다.");
        }
    }
}
