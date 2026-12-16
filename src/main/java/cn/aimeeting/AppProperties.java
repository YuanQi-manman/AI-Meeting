package cn.aimeeting;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app")
public record AppProperties(String zone, int dailyQuota, int maxActiveSessions, long jobPollMs, Ai ai) {
    public record Ai(String mode, String baseUrl, String model, String apiKey, int timeoutSeconds,
                     boolean scoringSchema) {}
}
