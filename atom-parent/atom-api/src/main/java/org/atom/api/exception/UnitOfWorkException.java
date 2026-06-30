package org.atom.api.exception;

/**
 * 工作单元（Unit of Work）执行过程中发生错误时抛出的异常。
 * <p>
 * Exception thrown when an error occurs during a Unit of Work execution.
 */
public class UnitOfWorkException extends Exception {

    /**
     * 使用指定的错误消息构造异常。
     * <p>
     * Constructs an exception with the specified detail message.
     *
     * @param message 错误消息 / the detail message
     */
    public UnitOfWorkException(String message) {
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
    public UnitOfWorkException(String message, Throwable cause) {
        super(message, cause);
    }
}
