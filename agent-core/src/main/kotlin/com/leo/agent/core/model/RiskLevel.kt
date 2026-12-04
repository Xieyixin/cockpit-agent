package com.leo.agent.core.model

/**
 * 工具的风险等级。审批策略只依赖这个枚举，工具实现不需要自己判断。
 */
enum class RiskLevel {
    /** 只读，例如查询车况。 */
    READ,

    /** 可逆写操作，例如调空调。 */
    REVERSIBLE,

    /** 不可逆或对外部系统有影响，例如创建日程、发送消息。 */
    IRREVERSIBLE,

    /** 安全关键，例如行驶中开车窗。 */
    SAFETY_CRITICAL;

    val needsConfirmation: Boolean
        get() = ordinal >= IRREVERSIBLE.ordinal
}
