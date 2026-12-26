package top.yogiczy.mytv.ui.screens.leanback.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

/**
 * 添加直播源/节目单：手动输入地址 + 二维码/设置地址（缩小放地址栏下方）。
 */
@Composable
fun LeanbackAddSourceDialog(
    title: String,
    serverUrl: String,
    showDialogProvider: () -> Boolean = { false },
    onDismissRequest: () -> Unit = {},
    onSubmit: (String) -> Unit = {},
) {
    if (!showDialogProvider()) return

    var input by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    AlertDialog(
        properties = DialogProperties(usePlatformDefaultWidth = false),
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(onClick = {
                val url = input.trim()
                if (url.isNotBlank()) onSubmit(url)
            }) {
                Text("提交")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text("取消") }
        },
        title = { Text(title) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("输入地址") },
                    singleLine = true,
                    modifier = Modifier.focusRequester(focusRequester),
                )

                LaunchedEffect(Unit) {
                    runCatching { focusRequester.requestFocus() }
                }

                Text(
                    text = "或扫码前往网页设置",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LeanbackQrcode(
                    text = serverUrl,
                    modifier = Modifier
                        .width(140.dp)
                        .height(140.dp),
                )
                Text(
                    text = serverUrl,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}
