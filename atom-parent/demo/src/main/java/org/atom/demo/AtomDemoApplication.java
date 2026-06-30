package org.atom.demo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Atom Demo 应用入口。
 * <p>
 * 启动后自动装配 Atom 治理层 + Spring AI ChatClient，
 * 治理会包裹每次 LLM/工具调用。
 */
@SpringBootApplication
public class AtomDemoApplication {

    public static void main(String[] args) {
        SpringApplication.run(AtomDemoApplication.class, args);
    }
}
