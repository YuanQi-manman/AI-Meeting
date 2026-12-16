package cn.aimeeting;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Runs the same platform tests against an isolated PostgreSQL schema. */
@EnabledIfSystemProperty(named = "postgres.it", matches = "true")
class PostgresPlatformIT extends PlatformIntegrationTest {
    private static final String SCHEMA = "it_" + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void usePostgres(DynamicPropertyRegistry properties) {
        String url = required("PG_IT_URL");
        if (!url.startsWith("jdbc:postgresql:")) throw new IllegalArgumentException("PG_IT_URL must use PostgreSQL");
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> required("PG_IT_USER"));
        properties.add("spring.datasource.password", () -> System.getenv().getOrDefault("PG_IT_PASSWORD", ""));
        properties.add("spring.datasource.hikari.connection-init-sql", () -> "SET search_path TO " + SCHEMA);
        properties.add("spring.flyway.schemas", () -> SCHEMA);
        properties.add("spring.flyway.default-schema", () -> SCHEMA);
        properties.add("spring.flyway.create-schemas", () -> true);
    }

    @Test
    void appliedMigrationsOnPostgres() {
        assertThat(jdbc.queryForObject("SELECT version()", String.class)).startsWith("PostgreSQL ");
        assertThat(jdbc.queryForObject("SELECT current_schema()", String.class)).isEqualTo(SCHEMA);
        assertThat(jdbc.queryForList("""
                SELECT version FROM flyway_schema_history
                WHERE success AND version IS NOT NULL ORDER BY installed_rank
                """, String.class)).contains("1", "2", "3", "4", "5");
    }

    @Test
    void v5KeepsExistingInterviewsForTheSameUser() {
        String legacy = SCHEMA + "_legacy";
        var flyway = Flyway.configure()
                .dataSource(required("PG_IT_URL"), required("PG_IT_USER"), System.getenv().getOrDefault("PG_IT_PASSWORD", ""))
                .schemas(legacy).defaultSchema(legacy);
        flyway.target("4").load().migrate();
        jdbc.update("INSERT INTO " + legacy + ".app_user VALUES ('old-user','legacy_user','Legacy','test',now())");
        jdbc.update("INSERT INTO " + legacy + ".interview_session "
                + "(id,user_id,title,tags_json,difficulty,resume_text,question_count,follow_ups,status,ai_mode,"
                + "created_at,updated_at,overall_score) VALUES "
                + "('s1','old-user','First','[]','MID','',3,false,'COMPLETED','demo',now(),now(),75),"
                + "('s2','old-user','Second','[]','MID','',3,false,'COMPLETED','demo',now(),now(),80)");

        assertThat(flyway.target("latest").load().migrate().migrationsExecuted).isOne();
        assertThat(jdbc.queryForList("SELECT overall_score FROM " + legacy + ".interview_session "
                + "WHERE creation_request_id IS NULL ORDER BY id", Integer.class)).containsExactly(75, 80);
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Set " + name);
        return value;
    }
}
