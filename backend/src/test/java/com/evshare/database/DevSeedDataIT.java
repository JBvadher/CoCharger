package com.evshare.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * Starts the application with the {@code dev} profile on a clean MySQL 8 database and
 * checks the development seed data (db/dev-seed/R__dev_seed_data.sql): accounts with the
 * documented temporary passwords, hosts, vehicles, chargers and that re-running the
 * script changes nothing. Skipped without Docker.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Testcontainers(disabledWithoutDocker = true)
class DevSeedDataIT {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    static final List<String> SEEDED_TABLES = List.of("users", "user_profiles", "user_roles", "host_profiles",
            "host_verifications", "addresses", "chargers", "charger_connectors", "charger_amenities",
            "charger_pricing", "availability_rules", "vehicles", "vehicle_connectors");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @Autowired
    MockMvc mvc;

    @Test
    void seedRunsAsRepeatableMigrationAfterTheSchema() {
        List<Map<String, Object>> history = jdbc.queryForList(
                "SELECT version, script, success FROM flyway_schema_history ORDER BY installed_rank");
        Map<String, Object> last = history.getLast();
        assertThat(last.get("version")).isNull();
        assertThat(last.get("script")).isEqualTo("R__dev_seed_data.sql");
        assertThat(history).allSatisfy(row -> assertThat(row.get("success")).isEqualTo(Boolean.TRUE));
    }

    @Test
    void accountsUseTheDocumentedTemporaryPasswords() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        Map<String, String> passwords = Map.of(
                "admin@evshare.test", "EvShareDev-Admin-2026!",
                "driver1@evshare.test", "EvShareDev-Driver-2026!",
                "driver2@evshare.test", "EvShareDev-Driver-2026!",
                "host1@evshare.test", "EvShareDev-Host-2026!",
                "host2@evshare.test", "EvShareDev-Host-2026!");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isEqualTo(5);
        passwords.forEach((email, password) -> {
            Map<String, Object> user = jdbc.queryForMap(
                    "SELECT password_hash, status, email_verified_at FROM users WHERE email = ?", email);
            assertThat(encoder.matches(password, (String) user.get("password_hash"))).as(email).isTrue();
            assertThat(user.get("status")).isEqualTo("ACTIVE");
            assertThat(user.get("email_verified_at")).isNotNull();
        });
    }

    @Test
    void seededAccountsCanLogInWithTheirRolesAndWeakHashesAreUpgraded() throws Exception {
        Map<String, String[]> accounts = Map.of(
                "admin@evshare.test", new String[] {"EvShareDev-Admin-2026!", "ADMIN", "DRIVER"},
                "driver1@evshare.test", new String[] {"EvShareDev-Driver-2026!", "DRIVER"},
                "host1@evshare.test", new String[] {"EvShareDev-Host-2026!", "DRIVER", "HOST"});
        for (Map.Entry<String, String[]> account : accounts.entrySet()) {
            String[] expected = account.getValue();
            var result = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + account.getKey() + "\",\"password\":\"" + expected[0] + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.user.roles.length()").value(expected.length - 1))
                    .andReturn();
            for (int i = 1; i < expected.length; i++) {
                assertThat(result.getResponse().getContentAsString()).contains("\"" + expected[i] + "\"");
            }
            assertThat(jdbc.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class,
                    account.getKey())).as("BCrypt cost upgraded from 10 to 12").startsWith("$2a$12$");
        }
    }

    @Test
    void rolesMatchTheAccountTypes() {
        assertThat(rolesOf("admin@evshare.test")).containsExactlyInAnyOrder("ADMIN", "DRIVER");
        assertThat(rolesOf("driver1@evshare.test")).containsExactly("DRIVER");
        assertThat(rolesOf("driver2@evshare.test")).containsExactly("DRIVER");
        assertThat(rolesOf("host1@evshare.test")).containsExactlyInAnyOrder("DRIVER", "HOST");
        assertThat(rolesOf("host2@evshare.test")).containsExactlyInAnyOrder("DRIVER", "HOST");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM host_profiles WHERE status = 'VERIFIED'", Integer.class))
                .isEqualTo(2);
    }

    @Test
    void driversHaveVehiclesWithConnectors() {
        assertThat(vehicleCount("driver1@evshare.test")).isEqualTo(1);
        assertThat(vehicleCount("driver2@evshare.test")).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM vehicles v
                 WHERE NOT EXISTS (SELECT 1 FROM vehicle_connectors c WHERE c.vehicle_id = v.id)""", Integer.class))
                .isZero();
    }

    @Test
    void chargerListingsCoverTheWorkflowAndApprovedOnesAreComplete() {
        assertThat(jdbc.queryForList("SELECT status FROM chargers ORDER BY id", String.class))
                .containsExactly("APPROVED", "PENDING_APPROVAL", "APPROVED", "DRAFT");
        // Discoverable (BR-CHG-07) and bookable: approved, published, verified host, price, availability, connector.
        List<Map<String, Object>> discoverable = jdbc.queryForList("""
                SELECT c.id, p.hourly_rate FROM chargers c
                  JOIN host_profiles h ON h.id = c.host_profile_id AND h.status = 'VERIFIED'
                  JOIN users u ON u.id = h.user_id AND u.status = 'ACTIVE'
                  JOIN charger_pricing p ON p.charger_id = c.id AND p.effective_to IS NULL
                 WHERE c.status = 'APPROVED' AND c.published = TRUE AND c.deleted_at IS NULL
                   AND EXISTS (SELECT 1 FROM availability_rules r WHERE r.charger_id = c.id)
                   AND EXISTS (SELECT 1 FROM charger_connectors k WHERE k.charger_id = c.id)
                 ORDER BY c.id""");
        assertThat(discoverable).hasSize(2);
        assertThat((BigDecimal) discoverable.getFirst().get("hourly_rate")).isEqualByComparingTo("80.00");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM availability_rules", Integer.class)).isEqualTo(26);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM charger_amenities", Integer.class)).isEqualTo(8);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM charger_connectors", Integer.class)).isEqualTo(5);
    }

    @Test
    void reRunningTheSeedScriptChangesNothing() throws Exception {
        Map<String, Integer> before = counts();
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/dev-seed/R__dev_seed_data.sql"));
        }
        assertThat(counts()).isEqualTo(before);
    }

    private Map<String, Integer> counts() {
        return SEEDED_TABLES.stream().collect(java.util.stream.Collectors.toMap(t -> t,
                t -> jdbc.queryForObject("SELECT COUNT(*) FROM " + t, Integer.class)));
    }

    private List<String> rolesOf(String email) {
        return jdbc.queryForList("""
                SELECT r.code FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                  JOIN users u ON u.id = ur.user_id WHERE u.email = ?""", String.class, email);
    }

    private int vehicleCount(String email) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM vehicles v JOIN users u ON u.id = v.user_id WHERE u.email = ?",
                Integer.class, email);
    }
}
