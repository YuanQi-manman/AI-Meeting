package cn.aimeeting.common;

import cn.aimeeting.AppProperties;
import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RuntimeConfig {
    @Bean Clock clock(AppProperties properties) { return Clock.system(ZoneId.of(properties.zone())); }
}
