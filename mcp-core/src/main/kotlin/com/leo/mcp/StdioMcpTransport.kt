package com.leo.mcp

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.InputStream
import java.io.OutputStream

/**
 * MCP stdio 传输:每行一条 JSON-RPC 消息,UTF-8 编码。
 * App 里用管道对接进程内 Server,独立进程则直接接 System.in/out。
 */
class StdioMcpTransport(
    /** 读取对端消息的输入流。 */
    private val input: InputStream,
    /** 写给对端的输出流。 */
    private val output: OutputStream,
    /** 后台读取协程所在的 scope。 */
    scope: CoroutineScope,
) : McpTransport {

    /** 收到的消息队列,连接关闭时结束。 */
    private val incomingChannel = Channel<JsonObject>(Channel.BUFFERED)

    /** 串行化写入,避免多协程把一行写乱。 */
    private val writeMutex = Mutex()

    /** 对外暴露的只读消息流。 */
    override val incoming: Flow<JsonObject> = incomingChannel.receiveAsFlow()

    /** 启动后台读取循环。 */
    private val readerJob = scope.launch(Dispatchers.IO) {
        try {
            val reader = input.bufferedReader(Charsets.UTF_8)
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                val message = runCatching {
                    Json.parseToJsonElement(line).jsonObject
                }.getOrNull() ?: continue
                incomingChannel.send(message)
            }
        } catch (_: Exception) {
            // 连接关闭或流异常时直接结束读取。
        } finally {
            incomingChannel.close()
        }
    }

    /** 发送一行 JSON。 */
    override suspend fun send(message: JsonObject) {
        withContext(Dispatchers.IO) {
            writeMutex.withLock {
                output.write((message.toString() + "\n").toByteArray(Charsets.UTF_8))
                output.flush()
            }
        }
    }

    /** 关闭流并结束读取任务。 */
    override fun close() {
        incomingChannel.close()
        readerJob.cancel()
        runCatching { input.close() }
        runCatching { output.close() }
    }
}
