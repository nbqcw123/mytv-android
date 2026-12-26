package top.yogiczy.mytv.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.yogiczy.mytv.ui.screens.pad.PadScreen
import top.yogiczy.mytv.ui.theme.PadTheme

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun PadApp(
    activity: ComponentActivity,
    onBackPressed: () -> Unit = {},
) {
    val windowSizeClass = calculateWindowSizeClass(activity)

    PadTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            PadScreen(
                windowSizeClass = windowSizeClass,
                onBackPressed = onBackPressed,
            )
        }
    }
}
