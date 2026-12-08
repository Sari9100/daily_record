package com.familyos.ledger.migration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * architecture/25 §6-5: V9(레거시 L1 공유계좌 → account_grant 이행)이 대상/비대상을 정확히 가르는지 검증.
 *
 * <p>{@code AbstractIntegrationTest}는 Spring 컨텍스트 기동 시 Flyway가 V1~V9를 한 번에 적용해 버려
 * "마이그레이션 시점에 이미 데이터가 있던" 시나리오를 재현할 수 없다. 이 테스트는 Spring 없이 Flyway
 * Java API로 V8까지 적용 → fixture 삽입 → V9까지 적용 순서로 직접 제어한다.
 */
@Tag("integration")
class V9MigrationTest {

    private static final MySQLContainer<?> MYSQL =
            new MySQLContainer<>(DockerImageName.parse("mysql:8.0"))
                    .withDatabaseName("family_os")
                    .withUrlParam("serverTimezone", "UTC")
                    .withUrlParam("useSSL", "false")
                    .withUrlParam("allowPublicKeyRetrieval", "true");

    static {
        MYSQL.start();
    }

    @AfterAll
    static void stop() {
        MYSQL.stop();
    }

    @Test
    void L1_대상과_비대상이_섞인_데이터에서_V9는_대상_계좌에만_grant를_만든다() throws Exception {
        flywayTo(MigrationVersion.fromVersion("8"));

        long familyId;
        long parentA;
        long parentB;
        long child;
        long accParentsTarget;
        long accFamilyTarget;
        long accPrivateNonTarget;
        long accChildOwnedNonTarget;
        long accFamilyOwnerTypeNonTarget;
        long accDeletedNonTarget;

        try (Connection c = jdbc()) {
            familyId = insertFamily(c, "V9테스트가족");
            parentA = insertPerson(c, "부모A");
            parentB = insertPerson(c, "부모B");
            child = insertPerson(c, "자녀C");
            insertMembership(c, familyId, parentA, "PARENT");
            insertMembership(c, familyId, parentB, "PARENT");
            insertMembership(c, familyId, child, "CHILD");

            // 대상: PERSON 소유 + 소유자가 PARENT + visibility IN (PARENTS, FAMILY) + alive
            accParentsTarget = insertAccount(c, familyId, "부모A 적금(PARENTS)", "PERSON", parentA, "PARENTS", false);
            accFamilyTarget = insertAccount(c, familyId, "부모A 카드(FAMILY공개)", "PERSON", parentA, "FAMILY", false);

            // 비대상: 각각 한 조건씩 어긋난다
            accPrivateNonTarget = insertAccount(c, familyId, "부모A 비상금(PRIVATE)", "PERSON", parentA, "PRIVATE", false);
            accChildOwnedNonTarget = insertAccount(c, familyId, "자녀C 용돈", "PERSON", child, "PARENTS", false);
            accFamilyOwnerTypeNonTarget = insertAccount(c, familyId, "가족 공용카드", "FAMILY", null, "FAMILY", false);
            accDeletedNonTarget = insertAccount(c, familyId, "부모A 삭제된계좌(PARENTS)", "PERSON", parentA, "PARENTS", true);
        }

        flywayTo(MigrationVersion.LATEST);

        try (Connection c = jdbc();
                PreparedStatement ps = c.prepareStatement(
                        "SELECT account_id, grantee_person_id, can_spend, can_view_all, monthly_limit, family_id "
                                + "FROM account_grant ORDER BY account_id");
                ResultSet rs = ps.executeQuery()) {
            List<long[]> rows = new ArrayList<>();
            List<Long> monthlyLimits = new ArrayList<>();
            while (rs.next()) {
                rows.add(new long[] {
                        rs.getLong("account_id"), rs.getLong("grantee_person_id"),
                        rs.getLong("can_spend"), rs.getLong("can_view_all"), rs.getLong("family_id")
                });
                monthlyLimits.add(rs.getObject("monthly_limit") == null ? null : rs.getLong("monthly_limit"));
            }

            assertThat(rows).hasSize(2);
            assertThat(rows.get(0)).containsExactly(accParentsTarget, parentB, 1, 0, familyId);
            assertThat(rows.get(1)).containsExactly(accFamilyTarget, parentB, 1, 0, familyId);
            assertThat(monthlyLimits).containsExactly(null, null);

            long[] nonTargets = {
                    accPrivateNonTarget, accChildOwnedNonTarget, accFamilyOwnerTypeNonTarget, accDeletedNonTarget
            };
            for (long nonTarget : nonTargets) {
                assertThat(rows).noneMatch(r -> r[0] == nonTarget);
            }
        }
    }

    private void flywayTo(MigrationVersion target) {
        Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration")
                .target(target)
                .load()
                .migrate();
    }

    private Connection jdbc() throws Exception {
        return DriverManager.getConnection(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
    }

    private long insertFamily(Connection c, String name) throws Exception {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO family (name, created_at, updated_at) VALUES (?, NOW(6), NOW(6))",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name);
            ps.executeUpdate();
            return generatedId(ps);
        }
    }

    private long insertPerson(Connection c, String name) throws Exception {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO person (name, created_at, updated_at) VALUES (?, NOW(6), NOW(6))",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name);
            ps.executeUpdate();
            return generatedId(ps);
        }
    }

    private void insertMembership(Connection c, long familyId, long personId, String role) throws Exception {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO family_membership (family_id, person_id, role, joined_at, created_at, updated_at) "
                        + "VALUES (?, ?, ?, NOW(6), NOW(6), NOW(6))")) {
            ps.setLong(1, familyId);
            ps.setLong(2, personId);
            ps.setString(3, role);
            ps.executeUpdate();
        }
    }

    private long insertAccount(Connection c, long familyId, String name, String ownerType, Long ownerPersonId,
            String visibility, boolean deleted) throws Exception {
        String sql = "INSERT INTO account (family_id, name, asset_type, owner_type, owner_person_id, visibility, "
                + "created_at, updated_at, deleted_at) VALUES (?, ?, 'BANK', ?, ?, ?, NOW(6), NOW(6), "
                + (deleted ? "NOW(6))" : "NULL)");
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, familyId);
            ps.setString(2, name);
            ps.setString(3, ownerType);
            if (ownerPersonId == null) {
                ps.setNull(4, Types.BIGINT);
            } else {
                ps.setLong(4, ownerPersonId);
            }
            ps.setString(5, visibility);
            ps.executeUpdate();
            return generatedId(ps);
        }
    }

    private long generatedId(PreparedStatement ps) throws Exception {
        try (ResultSet keys = ps.getGeneratedKeys()) {
            keys.next();
            return keys.getLong(1);
        }
    }
}
