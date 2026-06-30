package org.atom.core.pipeline;

import org.atom.api.context.SkillContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * OpenTelemetry 拦截器，在 Skill 执行前后创建和结束 OpenTelemetry Span 用于链路追踪。
 * <p>
 * OpenTelemetry interceptor that creates and ends OpenTelemetry spans before and after Skill execution for distributed tracing.
 */
public class OpenTelemetryInterceptor implements Interceptor {

    private static final Logger log = LoggerFactory.getLogger(OpenTelemetryInterceptor.class);

    private final boolean otelAvailable;
    private final ThreadLocal<SpanHolder> spanHolder = new ThreadLocal<>();

    /**
     * 构造 {@code OpenTelemetryInterceptor}，自动检测 OpenTelemetry API 是否在类路径上可用。
     * <p>
     * Constructs an {@code OpenTelemetryInterceptor}, auto-detecting whether the OpenTelemetry API is available on the classpath.
     */
    public OpenTelemetryInterceptor() {
        boolean available = false;
        try {
            Class.forName("io.opentelemetry.api.trace.Span");
            available = true;
        } catch (ClassNotFoundException e) {
            log.info("OpenTelemetry API not found on classpath, OpenTelemetryInterceptor will be no-op");
        }
        this.otelAvailable = available;
    }

    /**
     * 以指定的 OpenTelemetry 可用性标志构造 {@code OpenTelemetryInterceptor}（用于测试）。
     * <p>
     * Constructs an {@code OpenTelemetryInterceptor} with a specified OpenTelemetry availability flag (for testing).
     *
     * @param otelAvailable 是否认为 OpenTelemetry API 可用 / whether the OpenTelemetry API is considered available
     */
    OpenTelemetryInterceptor(boolean otelAvailable) {
        this.otelAvailable = otelAvailable;
    }

    /**
     * 在 Skill 执行前创建 OpenTelemetry Span 并设置属性（如果 OTel 可用）。
     * <p>
     * Creates an OpenTelemetry span with attributes before Skill execution (if OTel is available).
     *
     * @param skillName 要执行的 Skill 名称 / the name of the skill to execute
     * @param input     Skill 的输入参数 / the input to the skill
     * @param context   当前的 Skill 上下文 / the current skill context
     * @return 始终返回 {@code true} / always returns {@code true}
     */
    @Override
    public boolean preHandle(String skillName, Object input, SkillContext context) {
        if (!otelAvailable) {
            return true;
        }
        try {
            SpanHolder holder = createSpan(skillName, input);
            if (holder != null) {
                spanHolder.set(holder);
            }
        } catch (Exception e) {
            log.warn("[{}] OpenTelemetry preHandle failed: {}", skillName, e.getMessage());
        }
        return true;
    }

    /**
     * 后处理阶段（当前实现为空操作，Span 在 {@link #afterCompletion} 中结束）。
     * <p>
     * Post-handle phase (currently a no-op; the span is ended in {@link #afterCompletion}).
     *
     * @param skillName 已执行的 Skill 名称 / the name of the skill that was executed
     * @param input     Skill 的原始输入参数 / the original input to the skill
     * @param result    Skill 的执行结果 / the result of the skill execution
     * @param context   当前的 Skill 上下文 / the current skill context
     */
    @Override
    public void postHandle(String skillName, Object input, Object result, SkillContext context) {
    }

    /**
     * 在 Skill 执行完成后结束 OpenTelemetry Span，记录执行状态、异常信息和耗时。
     * <p>
     * Ends the OpenTelemetry span after Skill execution completes, recording execution status, exception details, and elapsed time.
     *
     * @param skillName 已执行的 Skill 名称 / the name of the skill that was executed
     * @param input     Skill 的原始输入参数 / the original input to the skill
     * @param result    Skill 的执行结果（可能为 {@code null}） / the result of the skill execution (may be {@code null})
     * @param exception 执行过程中抛出的异常（无异常时为 {@code null}） / the exception thrown during execution, or {@code null} if none
     * @param context   当前的 Skill 上下文 / the current skill context
     */
    @Override
    public void afterCompletion(String skillName, Object input, Object result, Throwable exception, SkillContext context) {
        if (!otelAvailable) {
            return;
        }
        SpanHolder holder = spanHolder.get();
        if (holder != null) {
            try {
                long elapsed = System.currentTimeMillis() - holder.startTime;
                io.opentelemetry.api.trace.Span span = holder.span;
                if (exception != null) {
                    span.setStatus(io.opentelemetry.api.trace.StatusCode.ERROR, exception.getMessage());
                    span.recordException(exception);
                } else {
                    span.setStatus(io.opentelemetry.api.trace.StatusCode.OK);
                }
                span.setAttribute("skill.elapsed_ms", elapsed);
                span.end();
            } catch (Exception e) {
                log.warn("[{}] OpenTelemetry afterCompletion failed: {}", skillName, e.getMessage());
            }
            spanHolder.remove();
        }
    }

    private SpanHolder createSpan(String skillName, Object input) {
        try {
            io.opentelemetry.api.trace.Tracer tracer = io.opentelemetry.api.GlobalOpenTelemetry.getTracer("atom");
            io.opentelemetry.api.trace.Span span = tracer.spanBuilder("skill.execute")
                    .setAttribute("skill.name", skillName)
                    .setAttribute("skill.input", truncateInput(input))
                    .startSpan();
            return new SpanHolder(span, System.currentTimeMillis());
        } catch (Exception e) {
            log.warn("Failed to create OTel span: {}", e.getMessage());
            return null;
        }
    }

    private static String truncateInput(Object input) {
        if (input == null) {
            return "null";
        }
        String str = input.toString();
        return str.length() > 4096 ? str.substring(0, 4096) + "..." : str;
    }

    private static class SpanHolder {
        final io.opentelemetry.api.trace.Span span;
        final long startTime;

        SpanHolder(io.opentelemetry.api.trace.Span span, long startTime) {
            this.span = span;
            this.startTime = startTime;
        }
    }
}