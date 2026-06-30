package org.atom.core.tx;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

import org.atom.api.context.SkillContext;
import org.atom.api.spi.MemoryProvider;
import org.atom.core.context.SkillContextImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

import static org.assertj.core.api.Assertions.assertThat;

class ConcurrentUnitOfWorkTest {

    private static final int THREAD_COUNT = 100;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private MemoryProvider<Map<String, Object>> counterMemory;
    private Map<String, Object> sharedState;

    @BeforeEach
    void setUp() {
        sharedState = new ConcurrentHashMap<>();

        counterMemory = new MemoryProvider<>() {
            @Override
            public Map<String, Object> snapshot() {
                return new ConcurrentHashMap<>(sharedState);
            }

            @Override
            @SuppressWarnings("unchecked")
            public void applyChanges(String jsonPatch) throws Exception {
                ArrayNode patches = (ArrayNode) MAPPER.readTree(jsonPatch);
                for (JsonNode patch : patches) {
                    String op = patch.get("op").asText();
                    String path = patch.get("path").asText();
                    String key = path.startsWith("/") ? path.substring(1) : path;

                    synchronized (sharedState) {
                        switch (op) {
                            case "add" -> {
                                JsonNode value = patch.get("value");
                                sharedState.put(key, MAPPER.treeToValue(value, Object.class));
                            }
                            case "remove" -> sharedState.remove(key);
                            case "replace" -> {
                                JsonNode value = patch.get("value");
                                sharedState.put(key, MAPPER.treeToValue(value, Object.class));
                            }
                        }
                    }
                }
            }

            @Override
            public void revertChanges(Map<String, Object> snapshot) {
                sharedState.clear();
                sharedState.putAll(snapshot);
            }

            @Override
            public Map<String, Object> getState() {
                return sharedState;
            }
        };
    }

    @AfterEach
    void tearDown() {
        UnitOfWorkManager.clear();
    }

    @Test
    void testConcurrentUnitOfWork_NoLostUpdate() throws Exception {
        AtomicInteger commitCount = new AtomicInteger(0);
        AtomicInteger rollbackCount = new AtomicInteger(0);
        CopyOnWriteArrayList<String> errors = new CopyOnWriteArrayList<>();
        CopyOnWriteArrayList<Integer> committedValues = new CopyOnWriteArrayList<>();

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < THREAD_COUNT; i++) {
                final int threadIndex = i;
                executor.submit(() -> {
                    Map<String, MemoryProvider<?>> memories = new LinkedHashMap<>();
                    memories.put("counter", counterMemory);
                    Map<String, MemoryProvider<?>> uowMemories = new LinkedHashMap<>(memories);

                    try {
                        UnitOfWork uow = UnitOfWorkManager.begin(uowMemories);
                        MemoryProvider<?> wrappedProvider = uow.getWrappedProvider("counter");
                        Map<String, MemoryProvider<?>> ctxMemories = new LinkedHashMap<>(memories);
                        ctxMemories.put("counter", wrappedProvider);

                        SkillContext ctx = new SkillContextImpl(ctxMemories, Map.of());
                        MemoryProvider<Map<String, Object>> mem = ctx.getMemory(
                                (Class<Map<String, Object>>) (Class<?>) Map.class, "counter");
                        Map<String, Object> state = mem.getState();

                        String key = "thread-" + threadIndex;
                        state.put(key, 1);

                        if (ThreadLocalRandom.current().nextBoolean()) {
                            UnitOfWorkManager.commit();
                            commitCount.incrementAndGet();
                        } else {
                            UnitOfWorkManager.rollback();
                            rollbackCount.incrementAndGet();

                            if (sharedState.containsKey(key)) {
                                errors.add("Rollback should not leak key '" + key
                                        + "' into shared state");
                            }
                        }
                    } catch (Exception e) {
                        errors.add("Unexpected: " + e.getClass().getSimpleName()
                                + ": " + e.getMessage());
                        UnitOfWorkManager.clear();
                    }
                });
            }
        }

        int totalCompleted = commitCount.get() + rollbackCount.get();
        assertThat(totalCompleted)
                .as("All %d threads must complete", THREAD_COUNT)
                .isEqualTo(THREAD_COUNT);

        assertThat(errors)
                .as("No thread should report exceptions or state corruption")
                .isEmpty();

        long committedKeysInState = sharedState.keySet().stream()
                .filter(k -> k.startsWith("thread-"))
                .count();
        assertThat(committedKeysInState)
                .as("Number of committed keys in shared state must equal commit count (%d)",
                        commitCount.get())
                .isEqualTo(commitCount.get());

        assertThat(Thread.currentThread().isAlive())
                .as("JVM did not exit")
                .isTrue();
    }
}