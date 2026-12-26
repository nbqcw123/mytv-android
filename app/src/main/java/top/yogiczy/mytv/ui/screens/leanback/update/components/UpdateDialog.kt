package top.yogiczy.mytv.ui.screens.leanback.update.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.yogiczy.mytv.data.entities.GitRelease
import top.yogiczy.mytv.ui.screens.leanback.update.UpdatePhase
import top.yogiczy.mytv.ui.theme.LeanbackTheme
import top.yogiczy.mytv.ui.utils.handleLeanbackKeyEvents
import kotlinx.coroutines.delay

@Composable
fun LeanbackUpdateDialog(
    modifier: Modifier = Modifier,
    showDialogProvider: () -> Boolean = { false },
    onDismissRequest: () -> Unit = {},
    releaseProvider: () -> GitRelease = { GitRelease() },
    phaseProvider: () -> UpdatePhase = { UpdatePhase.CONFIRM },
    progressProvider: () -> Int = { 0 },
    onUpdate: () -> Unit = {},
    onRestartAndInstall: () -> Unit = {},
) {
    if (!showDialogProvider()) return

    val release = releaseProvider()
    val phase = phaseProvider()
    val progress = progressProvider()
    val confirmFocus = remember { FocusRequester() }
    val restartFocus = remember { FocusRequester() }

    // 阶段切换后把焦点落到当前主按钮，方便遥控器直接确认
    LaunchedEffect(phase) {
        // 等新阶段按钮完成组合再给焦点，避免下载完成到按钮出现之间焦点丢失
        delay(120)
        when (phase) {
            UpdatePhase.CONFIRM, UpdatePhase.FAILED -> confirmFocus.requestFocus()
            UpdatePhase.DOWNLOADED -> restartFocus.requestFocus()
            else -> Unit
        }
    }

    Dialog(
        properties = DialogProperties(usePlatformDefaultWidth = false),
        onDismissRequest = {
            // 测速/下载中不允许按返回键关闭，避免中断后状态错乱
            if (phase != UpdatePhase.SPEED_TEST && phase != UpdatePhase.DOWNLOADING) onDismissRequest()
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = modifier
                    .width(600.dp)
                    .background(
                        color = androidx.tv.material3.MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                    )
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "新版本：v${release.version}",
                    style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(12.dp))

                // 更新说明（从 CHANGELOG 提取，Release body / version.json 提供）
                if (release.description.isNotBlank()) {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
                        item {
                            Text(
                                text = release.description,
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                when (phase) {
                    UpdatePhase.CONFIRM -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.tv.material3.Button(
                                onClick = {},
                                modifier = Modifier.handleLeanbackKeyEvents(onSelect = onDismissRequest),
                            ) {
                                androidx.tv.material3.Text(text = "忽略")
                            }
                            Spacer(modifier = Modifier.width(16.dp))
                            androidx.tv.material3.Button(
                                onClick = {},
                                modifier = Modifier
                                    .focusRequester(confirmFocus)
                                    .handleLeanbackKeyEvents(onSelect = onUpdate),
                            ) {
                                androidx.tv.material3.Text(text = "立即更新")
                            }
                        }
                    }

                    UpdatePhase.SPEED_TEST -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "正在测速，自动选择最快的更新点…",
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(10.dp),
                            )
                        }
                    }

                    UpdatePhase.DOWNLOADING -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "正在下载更新：$progress%",
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { (progress / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(10.dp),
                            )
                        }
                    }

                    UpdatePhase.DOWNLOADED -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "下载完成，正在启动安装…",
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                androidx.tv.material3.Button(
                                    onClick = {},
                                    modifier = Modifier.handleLeanbackKeyEvents(onSelect = onDismissRequest),
                                ) {
                                    androidx.tv.material3.Text(text = "稍后")
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                androidx.tv.material3.Button(
                                    onClick = {},
                                    modifier = Modifier
                                        .focusRequester(restartFocus)
                                        .handleLeanbackKeyEvents(onSelect = onRestartAndInstall),
                                ) {
                                    androidx.tv.material3.Text(text = "重新安装")
                                }
                            }
                        }
                    }

                    UpdatePhase.FAILED -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "下载失败，请检查网络后重试",
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                androidx.tv.material3.Button(
                                    onClick = {},
                                    modifier = Modifier.handleLeanbackKeyEvents(onSelect = onDismissRequest),
                                ) {
                                    androidx.tv.material3.Text(text = "关闭")
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                androidx.tv.material3.Button(
                                    onClick = {},
                                    modifier = Modifier
                                        .focusRequester(confirmFocus)
                                        .handleLeanbackKeyEvents(onSelect = onUpdate),
                                ) {
                                    androidx.tv.material3.Text(text = "重试")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(device = "id:Android TV (720p)")
@Composable
private fun LeanbackUpdateDialogPreview() {
    LeanbackTheme {
        LeanbackUpdateDialog(
            showDialogProvider = { true },
            releaseProvider = {
                GitRelease(
                    version = "1.6.2",
                    description = "### 修复\n- 修复更新检测失败问题\n- 优化推送实时刷新",
                )
            },
            phaseProvider = { UpdatePhase.CONFIRM },
            progressProvider = { 45 },
        )
    }
}
