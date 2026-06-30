package org.atom.api.exception;

/**
 * 工具调用执行过程中发生错误时抛出的异常。
 * <p>
 * Exception thrown when an error occurs during tool invocation execution.
 */
public class ToolException extends Exception {

    /**
     * 使用指定的错误消息构造异常。
     * <p>
     * Constructs an exception with the specified detail message.
     *
     * @param message 错误消息 / the detail message
     */
    public ToolException(String message) {
        super(message);
    }

    /**
     * 使用指定的错误消息和原因构造异常。
     * <p>
     * Constructs an exception with the specified detail message and cause.
     *
     * @param message 错误消息 / the detail message
     * @param cause   根本原因 / the root cause
     */
    public ToolException(String message, Throwable cause) {
        super(message, cause);
    }
}
