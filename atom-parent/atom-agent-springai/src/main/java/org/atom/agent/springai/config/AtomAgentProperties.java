package org.atom.agent.springai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Atom Agent Spring YAML 配置模型。
 * <p>
 * Atom Agent Spring YAML configuration model.
 */
@ConfigurationProperties(prefix = "atom.agent")
public class AtomAgentProperties {

    private boolean enabled = true;
    private PipelineConfig pipeline = new PipelineConfig();
    private MemoryConfig memory = new MemoryConfig();
    private TxConfig tx = new TxConfig();
    private AgentConfig agent = new AgentConfig();

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public PipelineConfig getPipeline() { return pipeline; }
    public void setPipeline(PipelineConfig pipeline) { this.pipeline = pipeline; }
    public MemoryConfig getMemory() { return memory; }
    public void setMemory(MemoryConfig memory) { this.memory = memory; }
    public TxConfig getTx() { return tx; }
    public void setTx(TxConfig tx) { this.tx = tx; }
    public AgentConfig getAgent() { return agent; }
    public void setAgent(AgentConfig agent) { this.agent = agent; }

    public boolean isEnableQuota() { return pipeline.getQuota().isEnabled(); }
    public boolean isBlockSystemExit() { return pipeline.getSandbox().isEnabled(); }

    public static class PipelineConfig {
        private boolean logging = true;
        private QuotaConfig quota = new QuotaConfig();
        private SandboxConfig sandbox = new SandboxConfig();
        public boolean isLogging() { return logging; }
        public void setLogging(boolean logging) { this.logging = logging; }
        public QuotaConfig getQuota() { return quota; }
        public void setQuota(QuotaConfig quota) { this.quota = quota; }
        public SandboxConfig getSandbox() { return sandbox; }
        public void setSandbox(SandboxConfig sandbox) { this.sandbox = sandbox; }
    }

    public static class QuotaConfig {
        private boolean enabled = false;
        private int maxTokens = 100;
        private int refillRate = 10;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getMaxTokens() { return maxTokens; }
        public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }
        public int getRefillRate() { return refillRate; }
        public void setRefillRate(int refillRate) { this.refillRate = refillRate; }
    }

    public static class SandboxConfig {
        private boolean enabled = false;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }

    public static class MemoryConfig {
        private boolean enabled = false;
        private int windowSize = 10;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getWindowSize() { return windowSize; }
        public void setWindowSize(int windowSize) { this.windowSize = windowSize; }
    }

    public static class TxConfig {
        private boolean enabled = true;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }

    public static class AgentConfig {
        private int maxSteps = 10;
        public int getMaxSteps() { return maxSteps; }
        public void setMaxSteps(int maxSteps) { this.maxSteps = maxSteps; }
    }
}
