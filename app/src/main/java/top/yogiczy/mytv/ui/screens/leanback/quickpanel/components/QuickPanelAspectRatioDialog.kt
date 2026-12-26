package top.yogiczy.mytv.ui.screens.leanback.quickpanel.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.ListItemDefaults
import top.yogiczy.mytv.ui.theme.LeanbackTheme
import top.yogiczy.mytv.ui.utils.handleLeanbackKeyEvents
import kotlin.math.abs

/**
 * 与「多线路」一致的右侧选择菜单，用于快捷面板切换画面比例。
 */
@Composable
fun LeanbackQuickPanelAspectRatioDialog(
    modifier: Modifier = Modifier,
    showDialogProvider: () -> Boolean = { false },
    onDismissRequest: () -> Unit = {},
    currentRatioProvider: () -> Float = { 16f / 9f },
    originalRatioProvider: () -> Float = { 16f / 9f },
    screenAspectRatioProvider: () -> Float = { 16f / 9f },
    onChangeRatio: (Float) -> Unit = {},
    onUserAction: () -> Unit = {},
) {
    if (!showDialogProvider()) return

    val options = listOf(
        "自动拉伸" to screenAspectRatioProvider(),
        "16:9" to 16f / 9f,
        "4:3" to 4f / 3f,
        "原始" to originalRatioProvider(),
    )
    val currentRatio = currentRatioProvider()
    val selectedIndex = options.indexOfFirst { abs(it.second - currentRatio) < 0.01f }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = true,
            dismissOnBackPress = true,
        ),
    ) {
        // 与线路菜单一致：不压暗画面
        val dialogWindowProvider = LocalView.current.parent as? DialogWindowProvider
        SideEffect {
            dialogWindowProvider?.window?.setDimAmount(0f)
        }

        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(vertical = 48.dp, horizontal = 48.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Column(
                modifier = Modifier
                    .background(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                        shape = MaterialTheme.shapes.medium,
                    )
                    .width(267.dp)
                    .wrapContentHeight()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                androidx.tv.material3.Text(
                    text = "画面比例",
                    style = MaterialTheme.typography.titleMedium,
                )

                var hasFocused by remember { mutableStateOf(false) }
                options.forEachIndexed { index, (label, ratio) ->
                    val focusRequester = remember { FocusRequester() }
                    var isFocused by remember { mutableStateOf(false) }
                    val isSelected = index == selectedIndex

                    LaunchedEffect(Unit) {
                        if (isSelected && !hasFocused) {
                            hasFocused = true
                            focusRequester.requestFocus()
                        }
                    }

                    androidx.tv.material3.ListItem(
                        modifier = Modifier
                            .focusRequester(focusRequester)
                            .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
                            .handleLeanbackKeyEvents(
                                onSelect = {
                                    if (isFocused) {
                                        onDismissRequest()
                                        onChangeRatio(ratio)
                                        onUserAction()
                                    } else focusRequester.requestFocus()
                                },
                            ),
                        selected = isSelected,
                        onClick = {},
                        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        headlineContent = { androidx.tv.material3.Text(text = label) },
                        supportingContent = {
                            androidx.tv.material3.Text(
                                text = "%.2f".format(ratio),
                                maxLines = 1,
                            )
                        },
                        trailingContent = {
                            if (isSelected) {
                                androidx.tv.material3.Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = "checked",
                                )
                            }
                        },
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                androidx.tv.material3.Text(
                    text = "短按选择",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@Preview(device = "id:Android TV (720p)")
@Composable
private fun LeanbackQuickPanelAspectRatioDialogPreview() {
    LeanbackTheme {
        LeanbackQuickPanelAspectRatioDialog(
            showDialogProvider = { true },
            currentRatioProvider = { 16f / 9f },
        )
    }
}
