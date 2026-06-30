package org.atom.api.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记一个类为 Agent 模块，用于定义模块的元数据和行为。
 * <p>
 * Marks a class as an Agent module, used to define module metadata and behavior.
 *
 * @see java.lang.annotation.Retention
 * @see java.lang.annotation.Target
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface AgentModule {

    /**
     * 模块名称，用于唯一标识该模块。
     * <p>
     * The module name, used to uniquely identify the module.
     *
     * @return 模块名称 / the module name
     */
    String name();

    /**
     * 模块版本号，默认为 {@code "1.0"}。
     * <p>
     * The module version, default is {@code "1.0"}.
     *
     * @return 版本号 / the version string
     */
    String version() default "1.0";

    /**
     * 是否启用模块隔离，默认为 {@code false}。
     * <p>
     * Whether to enable module isolation, default is {@code false}.
     *
     * @return 是否隔离 / {@code true} if isolated, {@code false} otherwise
     */
    boolean isolated() default false;

    /**
     * 模块的 classpath 路径列表，用于指定额外的资源或依赖。
     * <p>
     * The classpath entries for the module, used to specify additional resources or dependencies.
     *
     * @return classpath 路径数组 / an array of classpath entries
     */
    String[] classpath() default {};
}
