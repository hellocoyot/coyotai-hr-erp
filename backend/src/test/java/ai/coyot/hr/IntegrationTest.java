package ai.coyot.hr;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/** Base class: a real PostgreSQL with the same two database users as local development. */
@SpringBootTest
@AutoConfigureMockMvc
abstract class IntegrationTest {

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18")
            .withDatabaseName("hr")
            .withEnv("HR_OWNER_PASSWORD", "test_owner")
            .withEnv("HR_APP_PASSWORD", "test_app")
            .withCopyFileToContainer(
                    MountableFile.forHostPath("../docker/postgres/init/01-roles.sh", 0755),
                    "/docker-entrypoint-initdb.d/01-roles.sh");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "hr_app");
        registry.add("spring.datasource.password", () -> "test_app");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "4"); // many cached test contexts share one database
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
        registry.add("app.storage.type", () -> "memory"); // no file service needed
        registry.add("app.jobs.enabled", () -> "false"); // tests run jobs by hand
        registry.add("app.data-key", () -> "dGVzdC1rZXktMzItYnl0ZXMtZm9yLXRlc3RzLW9ubHk="); // made-up key
        registry.add("spring.flyway.user", () -> "hr_owner");
        registry.add("spring.flyway.password", () -> "test_owner");
    }
}
