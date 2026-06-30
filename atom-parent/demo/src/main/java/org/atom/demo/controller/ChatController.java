package org.atom.demo.controller;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.atom.core.agent.AtomAgent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 聊天 REST 控制器——暴露 HTTP 接口给客户端调用 Agent。
 * <p>
 * 每次请求自动经过 Atom 治理链路：审计 → 事务 → 编排器(Spring AI) → 工具调用 → 记忆。
 */
@RestController
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final AtomAgent agent;
    private final ExecutorService streamExecutor = Executors.newCachedThreadPool();

    public ChatController(AtomAgent agent) {
        this.agent = agent;
    }

    /**
     * 单次对话（使用默认 session "default"）。
     * <p>
     * POST /chat
     * Body: "北京的天气怎么样？"
     */
    @PostMapping("/chat")
    public String chat(@RequestBody String message) {
        log.info("[ChatController] POST /chat: message={}", message);
        long start = System.currentTimeMillis();
        String reply = agent.chat(message);
        long elapsed = System.currentTimeMillis() - start;
        log.info("[ChatController] reply={} ({}ms)", reply, elapsed);
        return reply;
    }

    /**
     * 指定 session 的对话（不同 sessionId 记忆隔离）。
     * <p>
     * POST /chat/{sessionId}
     * Body: "上海的天气呢？"
     */
    @PostMapping("/chat/{sessionId}")
    public String chatWithSession(@PathVariable String sessionId, @RequestBody String message) {
        log.info("[ChatController] POST /chat/{}: message={}", sessionId, message);
        long start = System.currentTimeMillis();
        String reply = agent.chat(sessionId, message);
        long elapsed = System.currentTimeMillis() - start;
        log.info("[ChatController] reply={} ({}ms)", reply, elapsed);
        return reply;
    }

    /**
     * 流式对话（SSE），逐块返回 LLM 回复。
     * <p>
     * GET /chat/stream?q=北京的天气
     * <p>
     * 治理层（preHandle / postHandle / afterCompletion）包裹整个流式过程。
     */
    @GetMapping(path = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@RequestParam("q") String query,
                                 @RequestParam(value = "session", defaultValue = "default") String sessionId) {
        log.info("[ChatController] GET /chat/stream: session={}, q={}", sessionId, query);

        SseEmitter emitter = new SseEmitter(300_000L); // 5 min timeout

        streamExecutor.execute(() -> {
            try {
                agent.chatStream(sessionId, query,
                        chunk -> {
                            try {
                                emitter.send(SseEmitter.event()
                                        .name("chunk")
                                        .data(chunk));
                            } catch (Exception e) {
                                // client disconnected
                            }
                        },
                        () -> {
                            try {
                                emitter.send(SseEmitter.event()
                                        .name("done")
                                        .data("[DONE]"));
                                emitter.complete();
                            } catch (Exception e) {
                                // ignore
                            }
                        },
                        error -> {
                            try {
                                emitter.send(SseEmitter.event()
                                        .name("error")
                                        .data(error.getMessage()));
                                emitter.completeWithError(error);
                            } catch (Exception e) {
                                // ignore
                            }
                        }
                );
            } catch (Exception e) {
                try {
                    emitter.completeWithError(e);
                } catch (Exception ignored) {
                }
            }
        });

        return emitter;
    }
}
