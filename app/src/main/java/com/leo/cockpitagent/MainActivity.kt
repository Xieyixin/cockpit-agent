package com.leo.cockpitagent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.leo.cockpitagent.a2ui.A2uiDemoScreen
import com.leo.cockpitagent.a2ui.A2uiDemoViewModel
import com.leo.cockpitagent.ui.ChatScreen
import com.leo.cockpitagent.ui.ChatViewModel
import com.leo.cockpitagent.ui.theme.CockpitAgentTheme

/** App 唯一入口,承载聊天页和 A2UI 渲染演示页。 */
class MainActivity : ComponentActivity() {

    /** 当前展示的页面。 */
    private enum class Screen {
        /** 聊天主页面。 */
        Chat,

        /** A2UI 渲染演示页。 */
        A2ui,
    }

    /** 调试参数:启动后直接进入 A2UI 演示页。 */
    companion object {
        /** Intent extra 的键,值为 true 时直达 A2UI。 */
        const val EXTRA_A2UI = "a2ui"
    }

    /** 初始化 Compose 内容并连接两个 ViewModel。 */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 支持通过 adb 或测试直接打开 A2UI 演示页。
        val startInA2ui = intent.getBooleanExtra(EXTRA_A2UI, false)

        setContent {
            CockpitAgentTheme {
                // 页面切换状态,进程重建后也能恢复。
                var screen by rememberSaveable {
                    mutableStateOf(if (startInA2ui) Screen.A2ui else Screen.Chat)
                }

                when (screen) {
                    Screen.Chat -> {
                        val vm: ChatViewModel = viewModel()
                        val state = vm.state.collectAsStateWithLifecycle()

                        ChatScreen(
                            state = state.value,
                            onInputChange = vm::onInputChange,
                            onSend = { vm.send() },
                            onApprove = { vm.resolveApproval(true) },
                            onDeny = { vm.resolveApproval(false) },
                            onReset = { vm.reset() },
                            onOpenA2ui = { screen = Screen.A2ui },
                        )
                    }

                    Screen.A2ui -> {
                        val vm: A2uiDemoViewModel = viewModel()
                        val state = vm.state.collectAsStateWithLifecycle()

                        A2uiDemoScreen(
                            state = state.value,
                            onBack = { screen = Screen.Chat },
                            onReplay = vm::replay,
                            onAction = vm::onAction,
                            onDataChange = vm::onDataChange,
                            localFunctions = vm.localFunctions,
                            functionCatalog = vm.functionCatalog,
                            onToggleMock = vm::setUseMock,
                            onApiKeyChange = vm::updateApiKey,
                        )
                    }
                }
            }
        }
    }
}
