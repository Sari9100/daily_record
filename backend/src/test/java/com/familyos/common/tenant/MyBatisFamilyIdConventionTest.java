package com.familyos.common.tenant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MyBatis 매퍼는 family_id/deleted_at 격리를 인터셉터({@link MyBatisTenantInterceptor})가
 * 강제하지 않고 매퍼 XML의 WHERE 절에 개발자가 직접 명시해야 한다. 이 테스트는 그 컨벤션이
 * 신규 매퍼 추가 시에도 깨지지 않도록 하는 회귀 방지 안전망이다
 * (problems/01_technical_debt_and_risks.md P1-2 참고).
 *
 * <p>정교한 XML/{@code <include>} 해석 대신 파일 전체 텍스트 검사로 단순화했다 — 목적은
 * "가족 격리 필터가 파일에서 통째로 사라지는" 회귀를 잡고, 무엇보다 새 매퍼가 추가되면 이
 * 테스트가 반드시 한 번 실패해(§{@link #knownMapperSetIsUpToDate}) 개발자가 컨벤션을
 * 명시적으로 재확인하게 만드는 것이다.
 */
class MyBatisFamilyIdConventionTest {

    private static final Path MAPPER_DIR = Path.of("src/main/resources/mapper");

    /** 알려진 매퍼 목록 — 새 매퍼가 추가/삭제되면 이 테스트가 실패한다. */
    private static final Set<String> KNOWN_MAPPERS = Set.of(
            "ledger/TransactionStatisticsMapper.xml",
            "collection/CollectionSummaryMapper.xml",
            "timeline/TimelineMapper.xml",
            "ledger/TransactionQueryMapper.xml",
            "ledger/LedgerAccessFragments.xml",
            "ledger/TransactionRestoreMapper.xml"
    );

    @Test
    void knownMapperSetIsUpToDate() throws IOException {
        Set<String> actual;
        try (Stream<Path> paths = Files.walk(MAPPER_DIR)) {
            actual = paths.filter(p -> p.toString().endsWith(".xml"))
                    .map(p -> MAPPER_DIR.relativize(p).toString().replace('\\', '/'))
                    .collect(Collectors.toSet());
        }
        assertThat(actual)
                .as("새 매퍼 파일이 추가/삭제됐습니다. family_id/deleted_at 격리 컨벤션을 "
                        + "확인한 뒤 이 테스트의 KNOWN_MAPPERS 목록을 갱신하세요 "
                        + "(problems/01_technical_debt_and_risks.md P1-2 참고).")
                .isEqualTo(KNOWN_MAPPERS);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ledger/TransactionStatisticsMapper.xml",
            "collection/CollectionSummaryMapper.xml",
            "timeline/TimelineMapper.xml",
            "ledger/TransactionQueryMapper.xml",
            "ledger/LedgerAccessFragments.xml",
            "ledger/TransactionRestoreMapper.xml"
    })
    void mapperEnforcesFamilyIdAndSoftDeleteFilter(String relativePath) throws IOException {
        String content = Files.readString(MAPPER_DIR.resolve(relativePath));
        assertThat(content)
                .as("%s 는 family_id 격리를 WHERE 절에 명시해야 합니다", relativePath)
                .contains("family_id");
        assertThat(content)
                .as("%s 는 deleted_at IS NULL(소프트삭제 필터)을 WHERE 절에 명시해야 합니다", relativePath)
                .contains("deleted_at");
    }
}
