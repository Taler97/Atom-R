package org.atom.langchain4j.boot;

import java.util.Map;

import org.atom.api.protocol.Orchestrator;
import org.atom.api.protocol.ToolDiscoveryProtocol;
import org.atom.langchain4j.protocol.LangChain4jOrchestrator;
import org.atom.langchain4j.protocol.LangChain4jToolDiscoveryProtocol;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.tool.ToolExecutor;

/**
 * LangChain4j 适配层 Spring Boot 自动配置。
 * <p>
 * LangChain4j adapter Spring Boot auto-configuration.
 * <p>
 * 当 LangChain4j 的 {@link ChatLanguageModel} 在类路径上且用户未自定义 {@link Orchestrator} 时，
 * 自动装配 {@link LangChain4jOrchestrator} 和 {@link LangChain4jToolDiscoveryProtocol}。
 * <p>
 * When LangChain4j's {@link ChatLanguageModel} is on the classpath and the user has not
 * provided a custom {@link Orchestrator}, auto-configures {@link LangChain4jOrchestrator}
 * and {@link LangChain4jToolDiscoveryProtocol}.
 */
@AutoConfiguration
@ConditionalOnClass({ChatModel.class, Orchestrator.class})
@ConditionalOnProperty(prefix = "atom.langchain4j", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AtomLangChain4jAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(AtomLangChain4jAutoConfiguration.class);

    @Bean
    @ConditionalOnMissingBean(ToolDiscoveryProtocol.class)
    public LangChain4jToolDiscoveryProtocol langchain4jToolDiscoveryProtocol(
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            Map<ToolSpecification, ToolExecutor> tools) {
        log.info("Atom LangChain4j: LangChain4jToolDiscoveryProtocol created with {} tool(s)",
                tools != null ? tools.size() : 0);
        return new LangChain4jToolDiscoveryProtocol(tools);
    }

    @Bean
    @ConditionalOnMissingBean(Orchestrator.class)
    public LangChain4jOrchestrator langchain4jOrchestrator(
            ChatModel chatModel,
            ToolDiscoveryProtocol toolDiscovery) {
        log.info("Atom LangChain4j: LangChain4jOrchestrator created");
        return new LangChain4jOrchestrator(chatModel, toolDiscovery);
    }
}
