package org.atom.core.pipeline;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;

import static org.assertj.core.api.Assertions.assertThat;

class OpenTelemetryInterceptorTest {

    private InMemorySpanExporter spanExporter;
    private OpenTelemetryInterceptor interceptor;

    @BeforeEach
    void setUp() {
        spanExporter = InMemorySpanExporter.create();
        SdkTracerProvider tracerProvider = SdkTracerProvider.builder()
                .addSpanProcessor(SimpleSpanProcessor.create(spanExporter))
                .build();
        GlobalOpenTelemetry.resetForTest();
        io.opentelemetry.sdk.OpenTelemetrySdk.builder()
                .setTracerProvider(tracerProvider)
                .buildAndRegisterGlobal();

        interceptor = new OpenTelemetryInterceptor();
    }

    @AfterEach
    void tearDown() {
        GlobalOpenTelemetry.resetForTest();
    }

    @Test
    void shouldBeNoOpWhenOtelUnavailable() {
        OpenTelemetryInterceptor noopInterceptor = new OpenTelemetryInterceptor(false);

        assertThat(noopInterceptor.preHandle("test", "input", null)).isTrue();
        noopInterceptor.afterCompletion("test", "input", "result", null, null);
        noopInterceptor.afterCompletion("test", "input", "result", new RuntimeException("fail"), null);
    }

    @Test
    void shouldCreateSpanOnPreHandle() {
        interceptor.preHandle("test-skill", "test-input", null);

        assertThat(spanExporter.getFinishedSpanItems()).isEmpty();
    }

    @Test
    void shouldCompleteSpanWithOkStatusOnPostHandle() {
        interceptor.preHandle("test-skill", "test-input", null);
        interceptor.postHandle("test-skill", "test-input", "result", null);
        interceptor.afterCompletion("test-skill", "test-input", "result", null, null);

        assertThat(spanExporter.getFinishedSpanItems()).hasSize(1);
        SpanData span = spanExporter.getFinishedSpanItems().get(0);
        assertThat(span.getName()).isEqualTo("skill.execute");
        assertThat(span.getAttributes().get(io.opentelemetry.api.common.AttributeKey.stringKey("skill.name")))
                .isEqualTo("test-skill");
        assertThat(span.getStatus().getStatusCode()).isEqualTo(StatusCode.OK);
    }

    @Test
    void shouldCompleteSpanWithErrorStatusOnException() {
        interceptor.preHandle("test-skill", "test-input", null);
        interceptor.postHandle("test-skill", "test-input", "result", null);
        interceptor.afterCompletion("test-skill", "test-input", "result", new RuntimeException("skill failed"), null);

        assertThat(spanExporter.getFinishedSpanItems()).hasSize(1);
        SpanData span = spanExporter.getFinishedSpanItems().get(0);
        assertThat(span.getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
        assertThat(span.getStatus().getDescription()).contains("skill failed");
        assertThat(span.getAttributes().get(io.opentelemetry.api.common.AttributeKey.longKey("skill.elapsed_ms")))
                .isNotNull();
    }

    @Test
    void shouldTruncateLongInput() {
        String longInput = "x".repeat(5000);
        interceptor.preHandle("test", longInput, null);
        interceptor.postHandle("test", longInput, "result", null);
        interceptor.afterCompletion("test", longInput, "result", null, null);

        SpanData span = spanExporter.getFinishedSpanItems().get(0);
        String inputAttr = span.getAttributes()
                .get(io.opentelemetry.api.common.AttributeKey.stringKey("skill.input"));
        assertThat(inputAttr).hasSize(4096 + 3);
        assertThat(inputAttr).endsWith("...");
    }

    @Test
    void shouldHandleLifecycleWithExceptionInPostHandle() {
        interceptor.preHandle("test-skill", "input", null);
        interceptor.afterCompletion("test-skill", "input", "result", new RuntimeException("error"), null);

        assertThat(spanExporter.getFinishedSpanItems()).hasSize(1);
        SpanData span = spanExporter.getFinishedSpanItems().get(0);
        assertThat(span.getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
    }

    @Test
    void shouldRecordExceptionOnSpan() {
        interceptor.preHandle("test-skill", "input", null);
        interceptor.postHandle("test-skill", "input", "result", null);
        RuntimeException error = new RuntimeException("critical failure");
        interceptor.afterCompletion("test-skill", "input", "result", error, null);

        SpanData span = spanExporter.getFinishedSpanItems().get(0);
        assertThat(span.getEvents()).isNotEmpty();
        assertThat(span.getEvents().get(0).getName()).isEqualTo("exception");
    }
}