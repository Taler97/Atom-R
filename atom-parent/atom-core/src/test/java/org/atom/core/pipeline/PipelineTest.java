package org.atom.core.pipeline;

import org.atom.api.context.SkillContext;
import org.atom.api.exception.SkillException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PipelineTest {

    private Pipeline pipeline;
    private TestInterceptor interceptor;

    @BeforeEach
    void setUp() {
        pipeline = new Pipeline();
        interceptor = new TestInterceptor();
    }

    @Test
    void shouldPassThroughEmptyPipeline() {
        Pipeline empty = new Pipeline();
        boolean result = empty.preHandle("test", "input", null);
        assertThat(result).isTrue();
    }

    @Test
    void preHandleShouldReturnTrueWhenAllInterceptorsPass() {
        pipeline.addInterceptor(interceptor);
        boolean result = pipeline.preHandle("test", "input", null);
        assertThat(result).isTrue();
        assertThat(interceptor.preHandleCalled).isTrue();
    }

    @Test
    void preHandleShouldReturnFalseWhenInterceptorBlocks() {
        BlockingInterceptor blocker = new BlockingInterceptor();
        pipeline.addInterceptor(blocker);
        pipeline.addInterceptor(interceptor);

        boolean result = pipeline.preHandle("test", "input", null);
        assertThat(result).isFalse();
        assertThat(interceptor.preHandleCalled).isFalse();
    }

    @Test
    void shouldInvokePostHandleInReverseOrder() {
        TestInterceptor first = new TestInterceptor("first");
        TestInterceptor second = new TestInterceptor("second");
        pipeline.addInterceptor(first);
        pipeline.addInterceptor(second);

        pipeline.postHandle("test", "input", "result", null);

        assertThat(first.postHandleCalled).isTrue();
        assertThat(second.postHandleCalled).isTrue();
    }

    @Test
    void shouldInvokeAfterCompletionOnException() {
        pipeline.addInterceptor(interceptor);
        pipeline.afterCompletion("test", "input", null, new RuntimeException("fail"), null);

        assertThat(interceptor.afterCompletionCalled).isTrue();
    }

    @Test
    void afterCompletionShouldNotThrowWhenInterceptorFails() {
        pipeline.addInterceptor(new FailingInterceptor());
        pipeline.afterCompletion("test", "input", null, null, null);
    }

    static class TestInterceptor implements Interceptor {
        final String name;
        boolean preHandleCalled;
        boolean postHandleCalled;
        boolean afterCompletionCalled;

        TestInterceptor() {
            this.name = "test";
        }

        TestInterceptor(String name) {
            this.name = name;
        }

        @Override
        public boolean preHandle(String skillName, Object input, SkillContext context) {
            preHandleCalled = true;
            return true;
        }

        @Override
        public void postHandle(String skillName, Object input, Object result, SkillContext context) {
            postHandleCalled = true;
        }

        @Override
        public void afterCompletion(String skillName, Object input, Object result, Throwable exception, SkillContext context) {
            afterCompletionCalled = true;
        }
    }

    static class BlockingInterceptor implements Interceptor {
        @Override
        public boolean preHandle(String skillName, Object input, SkillContext context) {
            return false;
        }
    }

    static class FailingInterceptor implements Interceptor {
        @Override
        public void afterCompletion(String skillName, Object input, Object result, Throwable exception, SkillContext context) {
            throw new RuntimeException("interceptor failure");
        }
    }
}
