package org.atom.core.di;

import org.atom.api.exception.CircularDependencyException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CircularDependencyDetectorTest {

    @Test
    void shouldPassWithNoDependencies() {
        CircularDependencyDetector detector = new CircularDependencyDetector();
        detector.validate();
    }

    @Test
    void shouldPassWithLinearDependencies() {
        CircularDependencyDetector detector = new CircularDependencyDetector();
        detector.addDependency("a", "b");
        detector.addDependency("b", "c");
        detector.addDependency("c", "d");
        detector.validate();
    }

    @Test
    void shouldDetectDirectCycle() {
        CircularDependencyDetector detector = new CircularDependencyDetector();
        detector.addDependency("a", "b");
        detector.addDependency("b", "a");

        assertThatThrownBy(detector::validate)
                .isInstanceOf(CircularDependencyException.class)
                .hasMessageContaining("Circular dependency detected");
    }

    @Test
    void shouldDetectIndirectCycle() {
        CircularDependencyDetector detector = new CircularDependencyDetector();
        detector.addDependency("a", "b");
        detector.addDependency("b", "c");
        detector.addDependency("c", "a");

        assertThatThrownBy(detector::validate)
                .isInstanceOf(CircularDependencyException.class)
                .hasMessageContaining("Circular dependency detected");
    }

    @Test
    void shouldIncludeCyclePathInException() {
        CircularDependencyDetector detector = new CircularDependencyDetector();
        detector.addDependency("a", "b");
        detector.addDependency("b", "c");
        detector.addDependency("c", "a");

        try {
            detector.validate();
        } catch (CircularDependencyException e) {
            assertThat(e.getDependencyPath()).isNotEmpty();
            assertThat(e.getMessage()).contains("→");
        }
    }

    @Test
    void shouldDetectSelfCycle() {
        CircularDependencyDetector detector = new CircularDependencyDetector();
        detector.addDependency("a", "a");

        assertThatThrownBy(detector::validate)
                .isInstanceOf(CircularDependencyException.class);
    }

    @Test
    void shouldDetectComplexCycle() {
        CircularDependencyDetector detector = new CircularDependencyDetector();
        detector.addDependency("a", "b");
        detector.addDependency("a", "c");
        detector.addDependency("b", "d");
        detector.addDependency("d", "a");

        assertThatThrownBy(detector::validate)
                .isInstanceOf(CircularDependencyException.class);
    }
}
