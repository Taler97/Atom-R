package org.atom.api.exception;

/**
 * 当策略（Policy）违规时抛出的异常。
 * <p>
 * Exception thrown when a policy violation occurs.
 */
public class PolicyViolationException extends RuntimeException {

    private final String violationType;
    private final String detail;

    /**
     * 使用违规类型和详细信息构造异常。
     * <p>
     * Constructs an exception with the violation type and detail.
     *
     * @param violationType 违规类型 / the violation type
     * @param detail        违规详情 / the violation detail
     */
    public PolicyViolationException(String violationType, String detail) {
        super("Policy violation [" + violationType + "]: " + detail);
        this.violationType = violationType;
        this.detail = detail;
    }

    /**
     * 获取策略违规的类型。
     * <p>
     * Returns the policy violation type.
     *
     * @return 违规类型 / the violation type
     */
    public String getViolationType() {
        return violationType;
    }

    /**
     * 获取策略违规的详细信息。
     * <p>
     * Returns the policy violation detail.
     *
     * @return 违规详情 / the violation detail
     */
    public String getDetail() {
        return detail;
    }
}