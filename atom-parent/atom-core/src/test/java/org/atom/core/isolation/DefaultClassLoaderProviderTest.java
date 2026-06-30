package org.atom.core.isolation;

import java.io.File;
import java.net.URL;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DefaultClassLoaderProviderTest {

    private final DefaultClassLoaderProvider provider = new DefaultClassLoaderProvider();

    @Test
    void shouldReturnNullForEmptyClasspath() {
        ClassLoader cl = provider.getClassLoader("test", new String[]{});
        assertThat(cl).isNull();
    }

    @Test
    void shouldReturnNullForNullClasspath() {
        ClassLoader cl = provider.getClassLoader("test", null);
        assertThat(cl).isNull();
    }

    @Test
    void shouldCreateIsolatedClassLoaderForFilePaths() {
        String classesDir = "target/test-classes";
        ClassLoader cl = provider.getClassLoader("test", new String[]{classesDir});

        assertThat(cl).isInstanceOf(IsolatedClassLoader.class);
    }

    @Test
    void shouldCreateIsolatedClassLoaderForUrlPaths() {
        String fileUrl = new File("target/test-classes").toURI().toString();
        ClassLoader cl = provider.getClassLoader("test", new String[]{fileUrl});

        assertThat(cl).isInstanceOf(IsolatedClassLoader.class);
    }

    @Test
    void isolatedLoaderShouldLoadClassesFromSpecifiedPath() throws Exception {
        String classesDir = "target/test-classes";
        ClassLoader cl = provider.getClassLoader("test", new String[]{classesDir});

        Class<?> loaded = cl.loadClass("org.atom.core.quota.TokenBucket");
        assertThat(loaded).isNotNull();
    }

    @Test
    void isolatedLoaderShouldDelegateToParentForJavaClasses() throws Exception {
        String classesDir = "target/test-classes";
        ClassLoader cl = provider.getClassLoader("test", new String[]{classesDir});

        Class<?> loaded = cl.loadClass("java.lang.String");
        assertThat(loaded).isNotNull();
    }

    @Test
    void shouldReturnNullForInvalidPath() {
        ClassLoader cl = provider.getClassLoader("test", new String[]{"://invalid"});
        assertThat(cl).isNull();
    }
}