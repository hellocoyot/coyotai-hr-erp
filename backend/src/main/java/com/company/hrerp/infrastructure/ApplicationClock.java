package com.company.hrerp.infrastructure;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
@Configuration
public class ApplicationClock {
    @Bean public Clock systemUtcClock(){return Clock.systemUTC();}
}
