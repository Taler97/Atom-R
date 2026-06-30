package org.atom.core.isolation;

import java.io.Closeable;
import java.io.File;
import java.net.URL;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IsolatedClassLoaderTest {

    @Test
    void shouldLoadKnownClassFromParent() throws Exception {
        IsolatedClassLoader cl = new IsolatedClassLoader(
                new URL[]{}, getClass().getClassLoader());

        Class<?> clazz = cl.loadClass("java.lang.String");
        assertThat(clazz).isNotNull();
    }

    @Test
    void shouldLoadAtomApiClassFromParent() throws Exception {
        IsolatedClassLoader cl = new IsolatedClassLoader(
                new URL[]{}, getClass().getClassLoader());

        Class<?> clazz = cl.loadClass("org.atom.api.spi.QuotaStore");
        assertThat(clazz).isNotNull();
    }

    @Test
    void shouldDelegateToParentForUnknownClasses() throws Exception {
        IsolatedClassLoader cl = new IsolatedClassLoader(
                new URL[]{}, getClass().getClassLoader());

        Class<?> clazz = cl.loadClass("org.atom.core.quota.TokenBucket");
        assertThat(clazz).isNotNull();
    }

    @Test
    void shouldThrowClassNotFoundForNonExistentClass() {
        IsolatedClassLoader cl = new IsolatedClassLoader(
                new URL[]{}, getClass().getClassLoader());

        assertThatThrownBy(() -> {
            try {
                cl.loadClass("com.nonexistent.FooBar");
            } catch (ClassNotFoundException e) {
                throw new RuntimeException(e);
            }
        }).isInstanceOf(RuntimeException.class)
          .hasCauseInstanceOf(ClassNotFoundException.class);
    }

    @Test
    void shouldLoadIsolatedClassFromUrls() throws Exception {
        String jarPath = findJarInClasspath("junit-jupiter-api");
        if (jarPath == null) {
            return;
        }

        IsolatedClassLoader cl = new IsolatedClassLoader(
                new URL[]{new File(jarPath).toURI().toURL()},
                getClass().getClassLoader().getParent());

        Class<?> clazz = cl.loadClass("org.junit.jupiter.api.Test");
        assertThat(clazz).isNotNull();
    }

    @Test
    void isCloseable() {
        IsolatedClassLoader cl = new IsolatedClassLoader(
                new URL[]{}, getClass().getClassLoader());
        // Closeable is a behavioral contract: close() can be called without throwing
        assertThat(cl).isInstanceOf(Closeable.class);
    }

    @Test
    void closeIsIdempotent() throws Exception {
        IsolatedClassLoader cl = new IsolatedClassLoader(
                new URL[]{}, getClass().getClassLoader());

        // First close should succeed
        cl.close();
        // Second close on the same instance should also succeed (idempotent)
        cl.close();
    }

    @Test
    void parentDelegationWorksAfterClose() throws Exception {
        IsolatedClassLoader cl = new IsolatedClassLoader(
                new URL[]{}, getClass().getClassLoader());

        cl.close();

        // Parent delegation (parent-first) must still work after close
        Class<?> str = cl.loadClass("java.lang.String");
        assertThat(str).isNotNull();
        Class<?> quota = cl.loadClass("org.atom.api.spi.QuotaStore");
        assertThat(quota).isNotNull();
    }

    @Test
    void concurrentLoadClassDoesNotDeadlock() throws Exception {
        int threadCount = 4;
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Throwable> error = new AtomicReference<>();

        Thread[] threads = new Thread[threadCount];
        IsolatedClassLoader cl = new IsolatedClassLoader(
                new URL[]{}, getClass().getClassLoader());

        for (int i = 0; i < threadCount; i++) {
            final String className = (i % 2 == 0)
                    ? "java.lang.String"
                    : "org.atom.api.spi.QuotaStore";
            threads[i] = new Thread(() -> {
                try {
                    latch.await();
                    cl.loadClass(className);
                } catch (Exception e) {
                    error.set(e);
                }
            });
            threads[i].start();
        }

        // Release all threads simultaneously
        latch.countDown();

        // All threads must complete within timeout (proves no deadlock)
        for (Thread t : threads) {
            t.join(5000);
            assertThat(t.isAlive()).as("Thread %s is still alive — possible deadlock in loadClass", t.getName())
                    .isFalse();
        }

        assertThat(error.get()).isNull();
    }

    @Test
    void concurrentLoadSameClassDoesNotDeadlock() throws Exception {
        int threadCount = 10;
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Throwable> error = new AtomicReference<>();

        Thread[] threads = new Thread[threadCount];
        IsolatedClassLoader cl = new IsolatedClassLoader(
                new URL[]{}, getClass().getClassLoader());

        for (int i = 0; i < threadCount; i++) {
            threads[i] = new Thread(() -> {
                try {
                    latch.await();
                    cl.loadClass("org.atom.api.spi.SkillRoutine");
                } catch (Exception e) {
                    error.set(e);
                }
            });
            threads[i].start();
        }

        latch.countDown();

        for (Thread t : threads) {
            t.join(5000);
            assertThat(t.isAlive()).as("Thread %s deadlocked loading the same class", t.getName())
                    .isFalse();
        }

        assertThat(error.get()).isNull();
    }

    private static String findJarInClasspath(String prefix) {
        String classpath = System.getProperty("java.class.path");
        if (classpath == null) {
            return null;
        }
        for (String entry : classpath.split(File.pathSeparator)) {
            if (entry.contains(prefix) && entry.endsWith(".jar")) {
                return entry;
            }
        }
        return null;
    }
}
