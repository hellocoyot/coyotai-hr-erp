package ai.coyot.hr.files;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** File store settings. {@code type} is "s3" or "memory"; all values come from environment variables. */
@ConfigurationProperties("app.storage")
public record StorageProperties(String type, String endpoint, String region, String bucket, String accessKey,
        String secretKey, boolean pathStyle) {
}
