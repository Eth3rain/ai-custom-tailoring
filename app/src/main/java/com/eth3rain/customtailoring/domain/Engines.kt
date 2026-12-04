package com.eth3rain.customtailoring.domain

/** 服务不可用时，建议用户去做的下一步。 */
enum class EngineAction {
    /** 去设置页填写量体服务地址。 */
    CONFIGURE_CLOUD,

    /** 去设置页配置使用向导的服务。 */
    CONFIGURE_AGENT,

    /** 去设置页开启演示模式。 */
    ENABLE_DEMO,
}
