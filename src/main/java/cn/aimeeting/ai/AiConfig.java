package cn.aimeeting.ai;

import cn.aimeeting.AppProperties;
import cn.aimeeting.common.Json;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AiConfig {
    @Bean InterviewAi interviewAi(AppProperties p, Json json) {
        if (p.dailyQuota() < 1 || p.maxActiveSessions() < 1) throw new IllegalStateException("Quota settings must be positive");
        if ("demo".equals(p.ai().mode())) return new DemoInterviewAi();
        if (!"live".equals(p.ai().mode())) throw new IllegalStateException("AI_MODE must be demo or live");
        if (p.ai().apiKey().isBlank()) throw new IllegalStateException("AI_MODE=live requires AI_API_KEY");
        if (p.ai().timeoutSeconds() < 5 || p.ai().timeoutSeconds() > 90) throw new IllegalStateException("AI timeout must be 5..90 seconds");
        return new LangChainInterviewAi(p.ai(), json);
    }
}
