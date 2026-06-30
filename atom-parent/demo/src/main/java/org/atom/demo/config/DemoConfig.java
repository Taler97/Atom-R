package org.atom.demo.config;

import org.atom.demo.interceptor.AuditInterceptor;
import org.atom.demo.tool.WeatherService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Demo 配置——注册 ChatClient Bean 和自定义拦截器。
 * <p>
 * ChatClient 通过 Spring AI 的自动配置创建（基于 application.yaml 中的 DeepSeek 配置）。
 * 同时注册 WeatherService 工具和 AuditInterceptor 审计拦截器。
 */
@Configuration
public class DemoConfig {

    private static final Logger log = LoggerFactory.getLogger(DemoConfig.class);

    /**
     * 创建 ChatClient Bean（由 Spring AI 自动配置注入 Builder）。
     * 通过 application.yaml 中 spring.ai.openai.* 配置连接到 DeepSeek API。
     */
    @Bean
    public ChatClient chatClient(ChatClient.Builder builder) {
        log.info("Demo: ChatClient created (connected to DeepSeek via OpenAI adapter)");
        return builder.build();
    }

    /**
     * 注册 WeatherService 模拟工具，演示工具调用经过治理链路。
     */
    @Bean
    public WeatherService weatherService() {
        return new WeatherService();
    }

    /**
     * 注册审计拦截器（仅 atom.audit.enabled=true 时激活），
     * 记录所有治理事件到日志。
     */
    @Bean
    @ConditionalOnProperty(prefix = "atom.audit", name = "enabled", havingValue = "true", matchIfMissing = false)
    public AuditInterceptor auditInterceptor() {
        log.info("Demo: AuditInterceptor created");
        return new AuditInterceptor();
    }
}
