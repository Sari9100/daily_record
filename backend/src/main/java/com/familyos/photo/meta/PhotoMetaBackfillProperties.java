package com.familyos.photo.meta;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 기존 사진 taken_at/width/height 백필 러너 설정. {@code BootstrapProperties} 와 같은 패턴.
 *
 * @param enabled 백필 시도 여부(기본 true). 테스트 프로필에서는 false.
 */
@ConfigurationProperties(prefix = "familyos.photo.meta-backfill")
public record PhotoMetaBackfillProperties(
        @DefaultValue("true") boolean enabled
) {
}
