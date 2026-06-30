package org.atom.agent.springai.boot;

import java.util.List;

import org.atom.agent.springai.config.AtomAgentProperties;
import org.atom.agent.springai.protocol.McpToolDiscoveryProtocol;
import org.atom.agent.springai.protocol.SpringAIOrchestrator;
import org.atom.api.protocol.Orchestrator;
import org.atom.api.spi.GovernanceMetrics;
import org.atom.api.spi.MemoryProvider;
import org.atom.core.agent.AtomAgent;
import org.atom.core.harness.AgentHarness;
import org.atom.core.memory.InMemoryMapMemoryProvider;
import org.atom.core.memory.SlidingWindowMemoryProtocol;
import org.atom.core.pipeline.Pipeline;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Atom Agent Spring AI Spring Boot 自动配置。
 * <p>
 * Atom Agent Spring AI Spring Boot auto-configuration.
 */
@AutoConfiguration
@ConditionalOnClass({ChatClient.class, AgentHarness.class})
@ConditionalOnProperty(prefix = "atom.agent", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(AtomAgentProperties.class)
public class AtomAgentSpringAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(AtomAgentSpringAutoConfiguration.class);

    @Bean
    @ConditionalOnMissingBean
    public SlidingWindowMemoryProtocol slidingWindowMemoryProtocol(AtomAgentProperties properties) {
        int windowSize = properties.getMemory().getWindowSize();
        log.info("Atom Agent: SlidingWindowMemoryProtocol created (windowSize={})", windowSize);
        return new SlidingWindowMemoryProtocol(windowSize);
    }

    @Bean
    @ConditionalOnMissingBean(MemoryProvider.class)
    @ConditionalOnProperty(prefix = "atom.agent.tx", name = "enabled", havingValue = "true", matchIfMissing = true)
    public InMemoryMapMemoryProvider inMemoryMapMemoryProvider() {
        log.info("Atom Agent: InMemoryMapMemoryProvider created (default)");
        return new InMemoryMapMemoryProvider("default");
    }

    @Bean
    @ConditionalOnMissingBean
    public McpToolDiscoveryProtocol mcpToolDiscoveryProtocol(
            @Autowired(required = false) List<ToolCallback> toolCallbacks) {
        log.info("Atom Agent: McpToolDiscoveryProtocol created with {} tool callback(s)",
                toolCallbacks != null ? toolCallbacks.size() : 0);
        return new McpToolDiscoveryProtocol(toolCallbacks);
    }

    @Bean
    @ConditionalOnMissingBean(Orchestrator.class)
    public SpringAIOrchestrator springAIOrchestrator(ChatClient chatClient,
                                                     McpToolDiscoveryProtocol toolDiscovery) {
        log.info("Atom Agent: SpringAIOrchestrator created");
        return new SpringAIOrchestrator(chatClient, toolDiscovery);
    }

    @Bean
    @ConditionalOnMissingBean
    public AgentHarness agentHarness(SlidingWindowMemoryProtocol memory,
                                     Pipeline pipeline,
                                     List<MemoryProvider<?>> memoryProviders,
                                     @Autowired(required = false) GovernanceMetrics metrics) {
        log.info("Atom Agent: AgentHarness created with {} memory provider(s)", memoryProviders.size());
        return new AgentHarness(memory, pipeline, null, memoryProviders, metrics);
    }

    @Bean
    @ConditionalOnMissingBean
    public AtomAgent atomAgent(Orchestrator orchestrator,
                               AgentHarness harness,
                               SlidingWindowMemoryProtocol memory) {
        log.info("Atom Agent: AtomAgent created");
        return new AtomAgent(orchestrator, harness, memory);
    }
}
