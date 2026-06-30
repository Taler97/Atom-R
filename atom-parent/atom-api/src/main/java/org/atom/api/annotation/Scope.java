package org.atom.api.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 定义组件的作用域，例如 {@code "session"} 或 {@code "singleton"}。
 * <p>
 * Defines the scope of a component, e.g. {@code "session"} or {@code "singleton"}.
 *
 * @see java.lang.annotation.Retention
 * @see java.lang.annotation.Target
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface Scope {

    /**
     * 作用域名称，默认为 {@code "session"}。
     * <p>
     * The scope name, default is {@code "session"}.
     *
     * @return 作用域名称 / the scope name
     */
    String value() default "session";
}
