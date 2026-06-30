package org.atom.demo.interceptor;

import java.util.concurrent.CopyOnWriteArrayList;

import org.atom.api.context.SkillContext;
import org.atom.core.pipeline.Interceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 事件审计拦截器——记录每次治理事件，用于验证工具调用是否经过治理链路。
 */
public class AuditInterceptor implements Interceptor {

    private static final Logger log = LoggerFactory.getLogger(AuditInterceptor.class);

    private final CopyOnWriteArrayList<String> events = new CopyOnWriteArrayList<>();

    @Override
    public boolean preHandle(String skillName, Object input, SkillContext context) {
        String event = "[PRE_HANDLE] skill=" + skillName;
        log.info("Atom Governance: {}", event);
        events.add(event);
        return true;
    }

    @Override
    public void postHandle(String skillName, Object input, Object result, SkillContext context) {
        String event = "[POST_HANDLE] skill=" + skillName + " result=" + result;
        log.info("Atom Governance: {}", event);
        events.add(event);
    }

    @Override
    public void afterCompletion(String skillName, Object input, Object result,
                                Throwable exception, SkillContext context) {
        String event = "[AFTER_COMPLETION] skill=" + skillName
                + " exception=" + (exception != null ? exception.getClass().getSimpleName() : "none");
        log.info("Atom Governance: {}", event);
        events.add(event);
    }

    public CopyOnWriteArrayList<String> getEvents() {
        return events;
    }

    public void clear() {
        events.clear();
    }
}
