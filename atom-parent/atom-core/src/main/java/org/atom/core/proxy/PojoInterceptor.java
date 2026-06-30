package org.atom.core.proxy;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import org.atom.api.log.ChangeLog;

import net.sf.cglib.proxy.MethodInterceptor;
import net.sf.cglib.proxy.MethodProxy;

/**
 * CGLIB 方法拦截器，用于拦截 POJO 对象的 setter 方法调用并记录变更日志。
 * <p>
 * CGLIB method interceptor for intercepting setter method invocations on POJO objects and recording change logs.
 */
public class PojoInterceptor implements MethodInterceptor {

    private final Object target;
    private final ChangeLog changeLog;

    /**
     * 创建一个新的 {@code PojoInterceptor} 实例。
     * <p>
     * Creates a new {@code PojoInterceptor} instance.
     *
     * @param target    被代理的实际 POJO 对象
     *                  the actual POJO object being proxied
     * @param changeLog 用于记录变更的日志对象
     *                  the change log for recording modifications
     */
    public PojoInterceptor(Object target, ChangeLog changeLog) {
        this.target = target;
        this.changeLog = changeLog;
    }

    /**
     * 拦截目标对象的方法调用，识别 setter 方法并记录属性变更。
     * <p>
     * Intercepts method invocations on the target object, identifies setter methods and records property changes.
     *
     * @param obj    被代理的对象实例
     *               the proxied object instance
     * @param method 被调用的方法
     *               the method being invoked
     * @param args   方法参数
     *               the method arguments
     * @param proxy  用于调用父类方法的 CGLIB 方法代理
     *               the CGLIB method proxy for calling the superclass method
     * @return 方法调用的返回结果
     *         the return value of the method invocation
     * @throws Throwable 如果方法调用抛出异常
     *                   if the method invocation throws an exception
     */
    @Override
    public Object intercept(Object obj, Method method, Object[] args, MethodProxy proxy) throws Throwable {
        String methodName = method.getName();

        if (isSetter(method)) {
            String fieldName = extractFieldName(methodName);
            Object oldValue = readFieldValue(target, fieldName);
            Object result = proxy.invoke(target, args);
            changeLog.record("replace", "/" + fieldName, oldValue, args[0]);
            return result;
        }

        if (method.getDeclaringClass() == Object.class) {
            return method.invoke(this, args);
        }

        return proxy.invoke(target, args);
    }

    private boolean isSetter(Method method) {
        return method.getName().startsWith("set")
                && method.getParameterCount() == 1
                && method.getReturnType() == void.class
                && !Modifier.isStatic(method.getModifiers());
    }

    private String extractFieldName(String setterName) {
        String field = setterName.substring(3);
        return Character.toLowerCase(field.charAt(0)) + field.substring(1);
    }

    private Object readFieldValue(Object obj, String fieldName) {
        String getterName = "get" + Character.toUpperCase(fieldName.charAt(0)) + fieldName.substring(1);
        try {
            Method getter = obj.getClass().getMethod(getterName);
            return getter.invoke(obj);
        } catch (NoSuchMethodException e) {
            String isGetterName = "is" + Character.toUpperCase(fieldName.charAt(0)) + fieldName.substring(1);
            try {
                Method isGetter = obj.getClass().getMethod(isGetterName);
                return isGetter.invoke(obj);
            } catch (Exception ignored) {
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /**
     * 获取被代理的实际 POJO 对象。
     * <p>
     * Returns the actual proxied POJO object.
     *
     * @return 被代理的 POJO 实例
     *         the proxied POJO instance
     */
    public Object getTarget() {
        return target;
    }
}
