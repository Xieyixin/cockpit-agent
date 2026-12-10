package com.leo.agent.core.model

/** 工具的风险等级,决定执行前是否需要用户确认。 */
enum class RiskLevel {
    /** 只读,例如查询车况。 */
    READ,

    /** 可逆写操作,例如调空调。 */
    REVERSIBLE,

    /** 不可逆或影响外部系统,例如创建日程。 */
    IRREVERSIBLE,

    /** 安全关键,例如行驶中操作车窗。 */
    SAFETY_CRITICAL;

    /** 是否需要在执行前向用户确认。 */
    val needsConfirmation: Boolean
        get() = ordinal >= IRREVERSIBLE.ordinal
}
