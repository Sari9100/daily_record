package com.familyos.photo.meta;

import com.familyos.person.entity.Person;
import com.familyos.person.repository.PersonRepository;
import com.familyos.photo.entity.Photo;
import com.familyos.photo.repository.PhotoRepository;
import com.familyos.storage.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.util.List;

/**
 * 기존 사진(배포 이전 업로드, taken_at/width/height 모두 null) 백필 — 1회성 성격이지만 멱등이라
 * 매 기동마다 실행해도 안전하다. {@code BootstrapRunner} 와 동일한 패턴(요청 컨텍스트 없이 동작하는
 * {@code ApplicationRunner}).
 *
 * <p><b>가족 경계 없이 전 가족을 한 번에 스캔하는 이유</b>: {@code ApplicationRunner} 는 HTTP 요청
 * 밖에서 실행되므로 {@code FamilyContext} 가 없다. {@code FamilyFilterAspect}는 그 경우 Hibernate
 * {@code familyFilter} 를 켜지 않고 그냥 반환하므로(가드 조건 자체가 "필터 끄기"가 아니라 "활성화를
 * 생략"), 이 러너가 {@link PhotoRepository} 를 직접 호출하면 전 가족의 alive 행이 가족 구분 없이
 * 조회된다 — 차단되거나 0건이 되는 게 아니라 "필터링 안 됨" 이다. 따라서 가족별로 나눠 돌 필요가
 * 없고, 단일 쿼리로 전 가족을 커버하는 것이 안전하고 올바르다.
 *
 * <p>{@code created_by}/{@code updated_by} 는 인증 주체가 없어 영향받지 않는다(이 러너는 기존 행의
 * {@code created_by} 를 읽기만 하지 바꾸지 않는다). {@code updated_by} 는 {@code AuditorAwareImpl} 이
 * {@code FamilyContext} 없이 {@code Optional.empty()} 를 돌려주므로 이 러너가 만드는 UPDATE 에서는
 * null 이 된다 — {@code photo} 테이블 DDL 이 {@code updated_by NULL} 을 허용하므로 문제없다.
 * {@code updated_at} 은 시스템 시계 기준이라 컨텍스트와 무관하게 정상적으로 채워진다.
 *
 * <p><b>{@code run()} 전체를 하나의 트랜잭션으로 묶지 않는다</b>(라운드 1 재검증 B1). 조회로 얻은
 * {@link Photo} 는 그 조회 트랜잭션이 끝나는 순간 detached 상태가 되므로, 행마다 호출하는
 * {@link PhotoRepository#save}는 {@code merge}로 동작해 그 자리에서 바로 커밋된다(Photo 는 지연
 * 로딩 연관이 없어 detached 상태에서 접근할 필드가 없다 — merge 시 추가 조회가 필요 없다). 이렇게
 * 해야 한 행의 저장 실패가 그 행의 {@code try/catch}에서 끝나고, 이미 처리된 다른 행이나 앱 기동에
 * 영향을 주지 않는다. {@code run()} 전체(대상 조회 포함)를 바깥 {@code try/catch}로 한 번 더 감싸
 * 어떤 예외도 호출자(Spring Boot 기동 절차)로 새 나가지 않게 한다.
 */
@Component
@EnableConfigurationProperties(PhotoMetaBackfillProperties.class)
public class PhotoMetaBackfillRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PhotoMetaBackfillRunner.class);
    private static final int BATCH_SIZE = 500;
    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Seoul");

    private final PhotoMetaBackfillProperties props;
    private final PhotoRepository photoRepository;
    private final PersonRepository personRepository;
    private final StorageService storageService;
    private final PhotoMetaExtractor metaExtractor;

    public PhotoMetaBackfillRunner(PhotoMetaBackfillProperties props,
                                   PhotoRepository photoRepository,
                                   PersonRepository personRepository,
                                   StorageService storageService,
                                   PhotoMetaExtractor metaExtractor) {
        this.props = props;
        this.photoRepository = photoRepository;
        this.personRepository = personRepository;
        this.storageService = storageService;
        this.metaExtractor = metaExtractor;
    }

    @Override
    public void run(ApplicationArguments args) {
        // run() 본문 전체(대상 조회 포함)를 바깥에서 한 번 더 감싼다 — 조회 자체가 터지는 경우까지
        // 포함해 어떤 예외도 앱 기동(ApplicationRunner 예외는 기동 실패로 전파됨)을 막지 않는다(B1).
        try {
            if (!props.enabled()) {
                log.info("사진 메타 백필 비활성화(familyos.photo.meta-backfill.enabled=false) — 생략");
                return;
            }

            List<Photo> targets = photoRepository.findByTakenAtIsNullAndWidthIsNull(PageRequest.of(0, BATCH_SIZE));
            int scanned = targets.size();
            int takenAtFilled = 0;
            int sizeFilled = 0;
            int skipped = 0;

            for (Photo photo : targets) {
                // 파일 로드뿐 아니라 추출·저장까지 한 행 처리 전체를 감싼다. run() 전체를 트랜잭션으로
                // 묶지 않으므로(클래스 javadoc 참고) save() 는 그 자리에서 바로 커밋되고, 실패해도
                // 이 행만 건너뛰며 이미 처리된 다른 행에는 영향이 없다.
                try {
                    byte[] content = storageService.load(photo.getStorageKey());
                    PhotoMeta meta = metaExtractor.extract(content, photo.getMimeType(), zoneOf(photo));
                    photo.fillMissingMeta(meta);
                    photoRepository.save(photo);

                    if (photo.getTakenAt() != null) {
                        takenAtFilled++;
                    }
                    if (photo.getWidth() != null) {
                        sizeFilled++;
                    }
                } catch (Exception e) {
                    // 파일 없음/IO 오류/저장 실패 등 — 이 행은 건너뛴다. taken_at/width 가 그대로 null 이라
                    // 다음 실행에서 다시 시도되지만(멱등), 건수가 작아 수용한다(1.4). 앱 기동은 절대 막지 않는다.
                    log.warn("사진 메타 백필: 처리 실패 photoId={}, storageKey={}, reason={}",
                            photo.getId(), photo.getStorageKey(), e.toString());
                    skipped++;
                }
            }

            log.info("photo meta backfill: scanned={}, takenAt={}, size={}, skipped={}",
                    scanned, takenAtFilled, sizeFilled, skipped);
        } catch (Exception e) {
            log.warn("사진 메타 백필 실행 중 예외가 발생해 중단했습니다(앱 기동에는 영향 없음): {}", e.toString());
        }
    }

    /** 업로더(작성자) person.timezone — 작성자를 모르면(과거 데이터 등) Asia/Seoul. */
    private ZoneId zoneOf(Photo photo) {
        Long authorId = photo.getCreatedBy();
        if (authorId == null) {
            return DEFAULT_ZONE;
        }
        try {
            return personRepository.findById(authorId)
                    .map(Person::getTimezone)
                    .filter(tz -> tz != null && !tz.isBlank())
                    .map(ZoneId::of)
                    .orElse(DEFAULT_ZONE);
        } catch (Exception e) {
            return DEFAULT_ZONE;
        }
    }
}
