package com.leo.cockpitagent.a2ui

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** OpenAI 兼容的流式对话客户端,默认对接 DeepSeek /chat/completions 的 SSE 接口。 */
class DeepSeekClient(
    /** DeepSeek API Key。 */
    private val apiKey: String,
    /** 接口基础地址,可以不带 /chat/completions 后缀。 */
    private val baseUrl: String = LlmSettings.DEFAULT_BASE_URL,
    /** 模型名称。 */
    private val model: String = LlmSettings.DEFAULT_MODEL,
    /** 连接超时时间,毫秒。 */
    private val connectTimeoutMs: Int = 15_000,
    /** 读取超时时间,毫秒,大模型生成卡片可能需要较久。 */
    private val readTimeoutMs: Int = 90_000,
) {
    val TAG = "DeepSeekClient"

    /**
     * 发起一轮流式对话,把模型输出的文本增量通过 Flow 发出。
     *
     * @param systemPrompt 系统提示词,约定 A2UI 组件目录与输出格式
     * @param userPrompt 用户提示词,包含当前天气与车辆空调信息
     * @return 文本增量流;HTTP 错误或网络异常时以 IOException 结束
     */
    fun stream(systemPrompt: String, userPrompt: String): Flow<String> = callbackFlow {
        val connection = (URL(endpoint()).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "text/event-stream")
            setRequestProperty("Authorization", "Bearer $apiKey")
        }

        // 在 IO 线程写请求体并逐行读取 SSE,把每条 delta 发送给收集方。
        val worker = launch(Dispatchers.IO) {
            try {
                connection.outputStream.use { output ->
                    output.write(buildRequestBody(systemPrompt, userPrompt).toByteArray(Charsets.UTF_8))
                }

                val code = connection.responseCode
                if (code !in 200..299) {
                    val body = connection.errorStream
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        .orEmpty()
                    close(IOException("HTTP $code ${body.take(300)}"))
                    return@launch
                }

                connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    while (isActive) {
                        val line = reader.readLine() ?: break
                        Log.d(TAG, line)
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data.isEmpty()) continue
                        if (data == "[DONE]") break
                        val delta = extractDelta(data)
                        if (!delta.isNullOrEmpty()) trySend(delta)
                    }
                }
                close()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                close(if (error is IOException) error else IOException(error.message ?: "网络请求失败", error))
            }
        }

        // 收集方取消时断开连接,立即停止阻塞读取。
        awaitClose {
            connection.disconnect()
            worker.cancel()
        }
    }

    /** 组装请求地址:baseUrl 已带路径时原样使用,否则补上 /chat/completions。 */
    private fun endpoint(): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        return if (trimmed.endsWith("/chat/completions")) trimmed else "$trimmed/chat/completions"
    }

    /** 构造 OpenAI 兼容格式的流式请求体。 */
    private fun buildRequestBody(systemPrompt: String, userPrompt: String): String = buildJsonObject {
        put("model", model)
        put("stream", true)
        put("temperature", 0.3)
        put("max_tokens", 2048)
        put(
            "messages",
            buildJsonArray {
                add(
                    buildJsonObject {
                        put("role", "system")
                        put("content", systemPrompt)
                    },
                )
                add(
                    buildJsonObject {
                        put("role", "user")
                        put("content", userPrompt)
                    },
                )
            },
        )
    }.toString()

    /** 从一条 SSE data 负载里取出 choices[0].delta.content。 */
    private fun extractDelta(data: String): String? {
        val root = runCatching { Json.parseToJsonElement(data) }.getOrNull() as? JsonObject ?: return null
        val choices = root["choices"] as? JsonArray ?: return null
        val first = choices.firstOrNull() as? JsonObject ?: return null
        val delta = first["delta"] as? JsonObject ?: return null
        return (delta["content"] as? JsonPrimitive)?.contentOrNull
    }
}
