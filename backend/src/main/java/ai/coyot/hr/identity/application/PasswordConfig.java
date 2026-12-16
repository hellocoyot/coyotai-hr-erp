package ai.coyot.hr.identity.application;

import ai.coyot.hr.config.AppProperties;
import ai.coyot.hr.identity.domain.PasswordPolicy;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

@Configuration
class PasswordConfig {

    @Bean
    PasswordPolicy passwordPolicy(AppProperties app) throws IOException {
        var list = new ClassPathResource("identity/common-passwords.txt");
        try (var reader = new BufferedReader(new InputStreamReader(list.getInputStream(), StandardCharsets.UTF_8))) {
            return new PasswordPolicy(reader.lines().collect(Collectors.toUnmodifiableSet()), app.name());
        }
    }
}
