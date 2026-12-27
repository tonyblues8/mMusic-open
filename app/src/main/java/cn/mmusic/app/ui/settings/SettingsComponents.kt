package cn.mmusic.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.mmusic.app.ui.theme.LocalSkinLayout

/**
 * 设置页公共组件（0.9.365 / R-421）：
 * 分区、行、开关行、选择行；设置只用一个入口（设置页），页面不得各自堆样式。
 */
@Composable
fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Spacer(Modifier.height(LocalSkinLayout.current.spacingMedium.dp))
    Text(title, style = MaterialTheme.typography.titleSmall)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(LocalSkinLayout.current.spacingSmall.dp), content = content)
}

@Composable
fun SettingsSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** 可换行的单选 chips：选项多（重试次数/倍速/缓存上限）时用，避免一行挤 6 个按钮 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsChoiceFlowRow(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(LocalSkinLayout.current.spacingSmall.dp),
        verticalArrangement = Arrangement.spacedBy(LocalSkinLayout.current.spacingSmall.dp),
    ) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = value == selected,
                onClick = { if (value != selected) onSelect(value) },
                label = { Text(label) },
            )
        }
    }
}

/** 单选行：options = (值, 显示名)；selected = 当前值 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsChoiceRow(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(LocalSkinLayout.current.spacingSmall.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (value, label) ->
            if (value == selected) {
                Button(onClick = {}) { Text("$label ✓") }
            } else {
                OutlinedButton(onClick = { onSelect(value) }) { Text(label) }
            }
        }
    }
}

@Composable
fun SettingsRow(title: String, trailing: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = trailing)
    Text(title, style = MaterialTheme.typography.bodyMedium)
}
