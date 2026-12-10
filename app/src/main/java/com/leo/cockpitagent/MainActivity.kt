package com.leo.cockpitagent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.leo.cockpitagent.ui.ChatScreen
import com.leo.cockpitagent.ui.ChatViewModel
import com.leo.cockpitagent.ui.theme.CockpitAgentTheme

/** App 唯一入口,承载 Compose 聊天页。 */
class MainActivity : ComponentActivity() {

    /** 初始化 Compose 内容并连接 ViewModel。 */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            CockpitAgentTheme {
                val vm: ChatViewModel = viewModel()
                val state = vm.state.collectAsStateWithLifecycle()

                ChatScreen(
                    state = state.value,
                    onInputChange = vm::onInputChange,
                    onSend = { vm.send() },
                    onApprove = { vm.resolveApproval(true) },
                    onDeny = { vm.resolveApproval(false) },
                    onReset = { vm.reset() },
                )
            }
        }
    }
}
