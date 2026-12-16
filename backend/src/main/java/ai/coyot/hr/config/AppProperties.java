package ai.coyot.hr.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Product-wide settings. The product name lives here, never in code identifiers. */
@ConfigurationProperties("app")
public record AppProperties(String name, String version, String baseUrl, String mailFrom, String bootstrapAdminEmail) {
}
