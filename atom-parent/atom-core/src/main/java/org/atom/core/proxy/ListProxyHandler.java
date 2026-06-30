package org.atom.core.proxy;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.util.List;

import org.atom.api.log.ChangeLog;

/**
 * {@link List} 接口的动态代理处理器，用于拦截对列表的修改操作并记录变更日志。
 * <p>
 * Dynamic proxy handler for the {@code List} interface, intercepting list modifications and recording change logs.
 */
public class ListProxyHandler implements InvocationHandler {

    private final List<Object> target;
    private final ChangeLog changeLog;

    /**
     * 创建一个新的 {@code ListProxyHandler} 实例。
     * <p>
     * Creates a new {@code ListProxyHandler} instance.
     *
     * @param target    被代理的实际列表对象
     *                  the actual list object being proxied
     * @param changeLog 用于记录变更的日志对象
     *                  the change log for recording modifications
     */
    public ListProxyHandler(List<Object> target, ChangeLog changeLog) {
        this.target = target;
        this.changeLog = changeLog;
    }

    /**
     * 拦截对 {@code List} 接口方法的调用，在修改操作前后记录变更日志。
     * <p>
     * Intercepts invocations on {@code List} interface methods, recording change logs before and after modification operations.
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
            case "add" -> {
                if (args.length == 1) {
                    changeLog.record("add", "/-", null, args[0]);
                    return method.invoke(target, args);
                }
                changeLog.record("add", "/" + args[0], null, args[1]);
                return method.invoke(target, args);
            }
            case "remove" -> {
                if (args.length == 1 && args[0] instanceof Integer index) {
                    Object oldValue = index >= 0 && index < target.size() ? target.get(index) : null;
                    Object result = method.invoke(target, args);
                    if (oldValue != null) {
                        changeLog.record("remove", "/" + index, oldValue, null);
                    }
                    return result;
                }
                if (args.length == 1) {
                    int idx = target.indexOf(args[0]);
                    Object result = method.invoke(target, args);
                    if (idx >= 0) {
                        changeLog.record("remove", "/" + idx, args[0], null);
                    }
                    return result;
                }
                return method.invoke(target, args);
            }
            case "set" -> {
                int index = (Integer) args[0];
                Object oldValue = target.get(index);
                Object result = method.invoke(target, args);
                changeLog.record("replace", "/" + index, oldValue, args[1]);
                return result;
            }
            case "clear" -> {
                List<Object> snapshot = List.copyOf(target);
                Object result = method.invoke(target, args);
                for (int i = 0; i < snapshot.size(); i++) {
                    changeLog.record("remove", "/" + i, snapshot.get(i), null);
                }
                return result;
            }
            case "addAll" -> {
                int startIndex = target.size();
                Object result = method.invoke(target, args);
                @SuppressWarnings("unchecked")
                List<Object> added = (List<Object>) args[0];
                for (int i = 0; i < added.size(); i++) {
                    changeLog.record("add", "/" + (startIndex + i), null, added.get(i));
                }
                return result;
            }
            case "removeAll" -> {
                @SuppressWarnings("unchecked")
                List<Object> toRemove = (List<Object>) args[0];
                List<Object> snapshot = List.copyOf(target);
                Object result = method.invoke(target, args);
                for (int i = 0; i < snapshot.size(); i++) {
                    if (toRemove.contains(snapshot.get(i))) {
                        changeLog.record("remove", "/" + i, snapshot.get(i), null);
                    }
                }
                return result;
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
     * 获取被代理的实际列表对象。
     * <p>
     * Returns the actual proxied list object.
     *
     * @return 被代理的列表实例
     *         the proxied list instance
     */
    public List<Object> getTarget() {
        return target;
    }
}
