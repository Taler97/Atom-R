package org.atom.core.proxy;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;

import org.atom.api.log.ChangeLog;

import net.sf.cglib.proxy.Enhancer;

/**
 * 代理工厂，为 {@code Map}、{@code List} 和 POJO 对象创建带有变更日志记录的动态代理。
 * <p>
 * Proxy factory for creating dynamic proxies with change log recording for {@code Map}, {@code List}, and POJO objects.
 */
public class ProxyFactory {

    private ProxyFactory() {
    }

    /**
     * 用变更日志代理包装目标状态对象，支持 {@code Map}、{@code List} 和 POJO 类型。
     * <p>
     * Wraps the target state object with a change-logging proxy, supporting {@code Map}, {@code List}, and POJO types.
     * <p>
     * {@code Map} 和 {@code List} 通过 JDK 动态代理实现，{@code POJO} 通过 CGLIB 实现。
     * 若 CGLIB 不可用或创建代理失败，将抛出 {@link IllegalStateException} 而非静默降级，
     * 确保变更追踪不会因代理缺失而静默失效。
     * </p>
     *
     * @param <T>        状态对象的类型
     *                   the type of the state object
     * @param stateObject 要包装的状态对象
     *                    the state object to wrap
     * @param changeLog  用于记录变更的日志对象
     *                   the change log for recording modifications
     * @return 代理后的对象
     *         the proxied object
     * @throws IllegalStateException 当 CGLIB 不可用或 POJO 代理创建失败时抛出
     *                               thrown when CGLIB is unavailable or POJO proxy creation fails
     */
    @SuppressWarnings("unchecked")
    public static <T> T wrap(T stateObject, ChangeLog changeLog) {
        if (stateObject == null) {
            return null;
        }

        if (stateObject instanceof Map) {
            Map<String, Object> mapTarget = (Map<String, Object>) stateObject;
            return (T) Proxy.newProxyInstance(
                    mapTarget.getClass().getClassLoader(),
                    new Class[]{Map.class},
                    new MapProxyHandler(mapTarget, changeLog));
        }

        if (stateObject instanceof List) {
            List<Object> listTarget = (List<Object>) stateObject;
            return (T) Proxy.newProxyInstance(
                    listTarget.getClass().getClassLoader(),
                    new Class[]{List.class},
                    new ListProxyHandler(listTarget, changeLog));
        }

        if (isCglibAvailable()) {
            try {
                Enhancer enhancer = new Enhancer();
                enhancer.setSuperclass(stateObject.getClass());
                enhancer.setInterfaces(stateObject.getClass().getInterfaces());
                enhancer.setCallback(new PojoInterceptor(stateObject, changeLog));
                return (T) enhancer.create();
            } catch (Exception e) {
                throw new IllegalStateException(
                    "CGLIB proxy creation failed for " + stateObject.getClass().getName() +
                    ". Reason: " + e.getMessage(), e);
            }
        } else {
            throw new IllegalStateException(
                "CGLIB is not available on the classpath. Cannot proxy POJO " +
                stateObject.getClass().getName() +
                ". Add cglib:cglib:3.3.0 as a dependency to enable POJO setter tracking.");
        }
    }

    /**
     * 检查 CGLIB 库是否在类路径上可用。
     * <p>
     * Checks whether the CGLIB library is available on the classpath.
     *
     * @return 如果 CGLIB 可用则返回 {@code true}，否则返回 {@code false}
     *         {@code true} if CGLIB is available, {@code false} otherwise
     */
    public static boolean isCglibAvailable() {
        try {
            Class.forName("net.sf.cglib.proxy.Enhancer");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
