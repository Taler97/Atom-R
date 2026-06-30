package org.atom.core.isolation;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URL;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ClassloadingConflictTest {

    private File tempDirV1;
    private File tempDirV2;

    @BeforeEach
    void setUp() throws Exception {
        tempDirV1 = new File("target/test-classes/iso-test-v1");
        tempDirV2 = new File("target/test-classes/iso-test-v2");
        tempDirV1.mkdirs();
        tempDirV2.mkdirs();

        compileVersion(tempDirV1, "v1");
        compileVersion(tempDirV2, "v2");
    }

    @AfterEach
    void tearDown() {
        deleteDir(tempDirV1);
        deleteDir(tempDirV2);
    }

    @Test
    void shouldLoadDifferentVersionsInIsolation() throws Exception {
        IsolatedClassLoader cl1 = new IsolatedClassLoader(
                new URL[]{tempDirV1.toURI().toURL()}, getClass().getClassLoader().getParent());
        IsolatedClassLoader cl2 = new IsolatedClassLoader(
                new URL[]{tempDirV2.toURI().toURL()}, getClass().getClassLoader().getParent());

        Class<?> classV1 = cl1.loadClass("org.atom.test.VersionProvider");
        Class<?> classV2 = cl2.loadClass("org.atom.test.VersionProvider");

        assertThat(classV1).isNotSameAs(classV2);

        Object instanceV1 = classV1.getDeclaredConstructor().newInstance();
        Object instanceV2 = classV2.getDeclaredConstructor().newInstance();

        Method methodV1 = classV1.getMethod("getVersion");
        Method methodV2 = classV2.getMethod("getVersion");

        assertThat(methodV1.invoke(instanceV1)).isEqualTo("v1");
        assertThat(methodV2.invoke(instanceV2)).isEqualTo("v2");
    }

    @Test
    void shouldHandHundredLoadUnloadCycles() throws Exception {
        long memBefore = usedHeapBytes();

        for (int i = 0; i < 100; i++) {
            IsolatedClassLoader cl = new IsolatedClassLoader(
                    new URL[]{tempDirV1.toURI().toURL()}, getClass().getClassLoader().getParent());
            Class<?> clazz = cl.loadClass("org.atom.test.VersionProvider");
            Object instance = clazz.getDeclaredConstructor().newInstance();
            Method method = clazz.getMethod("getVersion");
            String version = (String) method.invoke(instance);
            assertThat(version).isEqualTo("v1");
            cl = null;
        }

        System.gc();
        System.gc();
        long memGrowth = usedHeapBytes() - memBefore;

        assertThat(memGrowth)
                .as("Heap should be stable after 100 ClassLoader load/unload cycles (growth < 10MB)")
                .isLessThan(10 * 1024 * 1024);
    }

    private static long usedHeapBytes() {
        Runtime rt = Runtime.getRuntime();
        return rt.totalMemory() - rt.freeMemory();
    }

    private void compileVersion(File outputDir, String version) throws IOException {
        String source = "package org.atom.test;\n"
                + "public class VersionProvider {\n"
                + "    public String getVersion() { return \"" + version + "\"; }\n"
                + "}\n";

        File srcDir = new File(outputDir, "src");
        srcDir.mkdirs();
        File srcFile = new File(srcDir, "VersionProvider.java");
        try (FileOutputStream fos = new FileOutputStream(srcFile)) {
            fos.write(source.getBytes());
        }

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler != null) {
            compiler.run(null, null, null,
                    "-d", outputDir.getAbsolutePath(),
                    srcFile.getAbsolutePath());
        }
        srcFile.delete();
        srcDir.delete();
    }

    private static void deleteDir(File dir) {
        if (dir != null && dir.exists()) {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f.isDirectory()) deleteDir(f);
                    f.delete();
                }
            }
            dir.delete();
        }
    }
}