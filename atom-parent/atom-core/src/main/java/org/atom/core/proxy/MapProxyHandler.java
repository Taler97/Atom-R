package org.atom.core.proxy;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.util.Map;

import org.atom.api.log.ChangeLog;

/**
 * {@link Map} 接口的动态代理处理器，用于拦截对映射的修改操作并记录变更日志。
 * <p>
 * Dynamic proxy handler for the {@code Map} interface, intercepting map modifications and recording change logs.
 */
public class MapProxyHandler implements InvocationHandler {

    private final Map<String, Object> target;
    private final ChangeLog changeLog;

    /**
     * 创建一个新的 {@code MapProxyHandler} 实例。
     * <p>
     * Creates a new {@code MapProxyHandler} instance.
     *
     * @param target    被代理的实际映射对象
     *                  the actual map object being proxied
     * @param changeLog 用于记录变更的日志对象
     *                  the change log for recording modifications
     */
    public MapProxyHandler(Map<String, Object> target, ChangeLog changeLog) {
        this.target = target;
        this.changeLog = changeLog;
    }

    /**
     * 拦截对 {@code Map} 接口方法的调用，在修改操作前后记录变更日志。
     * <p>
     * Intercepts invocations on {@code Map} interface methods, recording change logs before and after modification operations.
     *
     * @param proxy  代理对象
     *               the proxy object
     * @param method 被调用的方法
     *               the method being invoked
     * @param args   方法参数
     *               the method arguments
     * @return 方法调用的返回结果
     *         the return value of the method invocation
     * @throws Throwable 如果方法调用抛出异常
     *                   if the method invocation throws an exception
     */
    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        String methodName = method.getName();

        switch (methodName) {
            case "put" -> {
                String key = (String) args[0];
                Object newValue = args[1];
                Object oldValue = target.get(key);
                Object result = method.invoke(target, args);
                String op = oldValue == null ? "add" : "replace";
                changeLog.record(op, "/" + key, oldValue, newValue);
                return result;
            }
            case "remove" -> {
                String key = (String) args[0];
                Object oldValue = target.get(key);
                Object result = method.invoke(target, args);
                if (oldValue != null) {
                    changeLog.record("remove", "/" + key, oldValue, null);
                }
                return result;
            }
            case "clear" -> {
                for (Map.Entry<String, Object> entry : target.entrySet()) {
                    changeLog.record("remove", "/" + entry.getKey(), entry.getValue(), null);
                }
                return method.invoke(target, args);
            }
            case "putAll" -> {
                @SuppressWarnings("unchecked")
                Map<?, ?> other = (Map<?, ?>) args[0];
                for (Map.Entry<?, ?> entry : other.entrySet()) {
                    String key = entry.getKey().toString();
                    Object oldValue = target.get(key);
                    changeLog.record(oldValue == null ? "add" : "replace", "/" + key, oldValue, entry.getValue());
                }
                return method.invoke(target, args);
            }
            default -> {
                if (method.getDeclaringClass() == Object.class) {
                    return method.invoke(this, args);
                }
                return method.invoke(target, args);
            }
        }
    }

    /**
     * 获取被代理的实际映射对象。
     * <p>
     * Returns the actual proxied map object.
     *
     * @return 被代理的映射实例
     *         the proxied map instance
     */
    public Map<String, Object> getTarget() {
        return target;
    }
}
