package org.atom.api.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 通过指定名称来限定注入目标，配合 {@code @Inject} 使用以解决歧义。
 * <p>
 * Qualifies the injection target by a specified name, used with {@code @Inject} to resolve ambiguity.
 *
 * @see java.lang.annotation.Retention
 * @see java.lang.annotation.Target
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.PARAMETER})
public @interface Named {

    /**
     * 注入目标的限定名称。
     * <p>
     * The qualifying name of the injection target.
     *
     * @return 名称 / the qualifying name
     */
    String value();
}
