package com.leo.cockpitagent.a2ui

import android.content.Context

/** A2UI 演示页的模型配置:Mock 开关、DeepSeek Key、接口地址与模型名。 */
data class LlmSettings(
    /** 是否使用内置 Mock 脚本,true 表示当前 A2UI 演示流程,false 表示走真实大模型。 */
    val useMock: Boolean = true,
    /** DeepSeek API Key,只保存在本机 SharedPreferences。 */
    val apiKey: String = "",
    /** OpenAI 兼容接口的基础地址,默认 DeepSeek 官方地址。 */
    val baseUrl: String = DEFAULT_BASE_URL,
    /** 使用的模型名称。 */
    val model: String = DEFAULT_MODEL,
) {
    companion object {
        /** DeepSeek 默认接口地址。 */
        const val DEFAULT_BASE_URL = "https://api.deepseek.com"

        /** DeepSeek 默认对话模型。 */
        const val DEFAULT_MODEL = "deepseek-chat"
    }
}

/** 把模型配置读写到本机 SharedPreferences,应用重启后仍保留开关和 Key。 */
object LlmSettingsStore {

    /** SharedPreferences 文件名。 */
    private const val PREFS_NAME = "a2ui_llm_settings"
    private const val KEY_USE_MOCK = "use_mock"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_BASE_URL = "base_url"
    private const val KEY_MODEL = "model"

    /** 读取本地配置,没有保存过时返回默认值(Mock 模式)。 */
    fun load(context: Context): LlmSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return LlmSettings(
            useMock = prefs.getBoolean(KEY_USE_MOCK, true),
            apiKey = prefs.getString(KEY_API_KEY, null).orEmpty(),
            baseUrl = prefs.getString(KEY_BASE_URL, null)?.takeIf { it.isNotBlank() }
                ?: LlmSettings.DEFAULT_BASE_URL,
            model = prefs.getString(KEY_MODEL, null)?.takeIf { it.isNotBlank() }
                ?: LlmSettings.DEFAULT_MODEL,
        )
    }

    /** 保存配置到本地,不写入日志。 */
    fun save(context: Context, settings: LlmSettings) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_USE_MOCK, settings.useMock)
            .putString(KEY_API_KEY, settings.apiKey)
            .putString(KEY_BASE_URL, settings.baseUrl)
            .putString(KEY_MODEL, settings.model)
            .apply()
    }
}
