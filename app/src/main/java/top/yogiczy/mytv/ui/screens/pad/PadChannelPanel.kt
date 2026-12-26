package top.yogiczy.mytv.ui.screens.pad

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Divider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yogiczy.mytv.data.entities.EpgList
import top.yogiczy.mytv.data.entities.EpgList.Companion.currentProgrammes
import top.yogiczy.mytv.data.entities.Iptv
import top.yogiczy.mytv.data.entities.IptvGroupList

@Composable
fun PadChannelPanel(
    iptvGroupList: IptvGroupList,
    epgList: EpgList,
    currentIptv: Iptv,
    modifier: Modifier = Modifier,
    favoriteEnabled: Boolean = true,
    favoriteList: Set<String> = emptySet(),
    onIptvSelected: (Iptv) -> Unit = {},
    onFavoriteToggle: (Iptv) -> Unit = {},
) {
    var selectedGroup by remember { mutableIntStateOf(0) }
    val groups = iptvGroupList.value
    val groupIndex = selectedGroup.coerceIn(0, (groups.size - 1).coerceAtLeast(0))
    val channels = groups.getOrNull(groupIndex)?.iptvList?.value.orEmpty()
    val programmes = epgList.currentProgrammes(currentIptv)

    Column(modifier = modifier.fillMaxSize()) {
        Text(
            text = "频道",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            groups.forEachIndexed { index, group ->
                FilterChip(
                    selected = index == groupIndex,
                    onClick = { selectedGroup = index },
                    label = { Text(group.name) },
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            items(channels, key = { it.name + it.urlList.hashCode() }) { iptv ->
                val key = iptv.channelName.ifBlank { iptv.name }
                val selected = iptv == currentIptv
                ListItem(
                    headlineContent = {
                        Text(
                            iptv.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    supportingContent = {
                        Text(
                            iptv.channelName.ifBlank { "${iptv.urlList.size} 条线路" },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingContent = {
                        if (favoriteEnabled) {
                            IconButton(onClick = { onFavoriteToggle(iptv) }) {
                                Icon(
                                    imageVector = if (favoriteList.contains(key)) Icons.Default.Favorite
                                    else Icons.Default.FavoriteBorder,
                                    contentDescription = "收藏",
                                )
                            }
                        }
                    },
                    colors = ListItemDefaults.colors(
                        containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier.clickable { onIptvSelected(iptv) },
                )
            }
        }

        Divider()
        Column(modifier = Modifier.padding(16.dp)) {
            Text("当前节目", style = MaterialTheme.typography.labelLarge)
            Text(
                programmes?.now?.title ?: "暂无节目单",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            programmes?.next?.title?.let {
                Text(
                    "稍后：$it",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
