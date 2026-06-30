package org.atom.core.di;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

import org.atom.api.annotation.Scope;

/**
 * 默认的作用域管理器，支持单例（{@code singleton}）和会话（{@code session}）两种作用域。
 * <p>
 * Default scope manager that supports {@code singleton} and {@code session} scopes.
 *
 * <p>提供 {@link #removeSingleton(String)}、{@link #removeSessionEntry(String)}、
 * {@link #clearAllSessionEntries()} 三个清理方法，用于模块卸载时从缓存中移除实例引用，
 * 配合 {@code ModuleRegistry.unregister()} 和 {@code DependencyInjector.removeModule()} 使用，
 * 形成完整的 ClassLoader 泄漏防御链路。</p>
 */
public class DefaultScopeManager {

    private static final ThreadLocal<Map<String, Object>> sessionInstances = ThreadLocal.withInitial(HashMap::new);
    private final Map<String, Object> singletonInstances = new HashMap<>();

    /**
     * 以线程安全的方式获取或创建单例作用域的实例。
     * <p>
     * Obtains or creates a singleton-scoped instance in a thread-safe manner.
     *
     * @param name    实例的名称 / the name of the instance
     * @param factory 实例工厂，用于创建新实例 / the factory to create a new instance if not present
     * @return 已存在的或新创建的单例实例 / the existing or newly created singleton instance
     */
    public synchronized Object getOrCreateSingleton(String name, InstanceFactory factory) {
        if (singletonInstances.containsKey(name)) {
            return singletonInstances.get(name);
        }
        Object instance = factory.create();
        singletonInstances.put(name, instance);
        return instance;
    }

    /**
     * 获取或创建会话作用域的实例，实例生命周期与当前线程绑定。
     * <p>
     * Obtains or creates a session-scoped instance whose lifecycle is bound to the current thread.
     *
     * @param name    实例的名称 / the name of the instance
     * @param factory 实例工厂，用于创建新实例 / the factory to create a new instance if not present
     * @return 已存在的或新创建的会话实例 / the existing or newly created session instance
     */
    public Object getOrCreateSession(String name, InstanceFactory factory) {
        Map<String, Object> session = sessionInstances.get();
        if (session.containsKey(name)) {
            return session.get(name);
        }
        Object instance = factory.create();
        session.put(name, instance);
        return instance;
    }

    /**
     * 开始一个新的会话作用域，初始化当前线程的会话存储。
     * <p>
     * Begins a new session scope by initializing the session storage for the current thread.
     */
    public static void beginSession() {
        sessionInstances.set(new HashMap<>());
    }

    /**
     * 结束当前线程的会话作用域，清除会话存储。
     * <p>
     * Ends the session scope for the current thread by removing the session storage.
     */
    public static void endSession() {
        sessionInstances.remove();
    }

    /**
     * 解析指定类型的作用域名称，默认为 {@code "session"}。
     * <p>
     * Resolves the scope name for the specified type, defaulting to {@code "session"}.
     *
     * @param type 要解析作用域的类类型 / the class type whose scope is to be resolved
     * @return 作用域名称：{@code "singleton"} 或 {@code "session"} / the scope name: {@code "singleton"} or {@code "session"}
     */
    public static String resolveScope(Class<?> type) {
        Scope scope = type.getAnnotation(Scope.class);
        if (scope == null) {
            return "session";
        }
        String value = scope.value().toLowerCase();
        if ("singleton".equals(value) || "session".equals(value)) {
            return value;
        }
        return "session";
    }

    /**
     * 移除指定名称的单例作用域实例。
     * <p>
     * Removes the singleton-scoped instance with the specified name.
     *
     * @param cacheKey 实例的缓存键 / the cache key of the instance
     */
    public synchronized void removeSingleton(String cacheKey) {
        singletonInstances.remove(cacheKey);
    }

    /**
     * 移除当前线程中指定名称的会话作用域实例。
     * <p>
     * Removes the session-scoped instance with the specified name from the current thread.
     *
     * @param cacheKey 实例的缓存键 / the cache key of the instance
     */
    public static void removeSessionEntry(String cacheKey) {
        Map<String, Object> session = sessionInstances.get();
        if (session != null) {
            session.remove(cacheKey);
        }
    }

    /**
     * 清除当前线程的所有会话作用域实例。
     * <p>
     * Clears all session-scoped instances for the current thread.
     */
    public static void clearAllSessionEntries() {
        sessionInstances.remove();
    }

    /**
     * 实例工厂接口，用于创建对象的回调。
     * <p>
     * Factory interface for creating object instances as a callback.
     */
    public interface InstanceFactory {
        /**
         * 创建一个新的对象实例。
         * <p>
         * Creates a new object instance.
         *
         * @return 新创建的对象实例 / the newly created object instance
         */
        Object create();
    }
}
