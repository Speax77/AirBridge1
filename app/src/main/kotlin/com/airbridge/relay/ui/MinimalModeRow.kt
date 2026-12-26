package com.airbridge.relay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.airbridge.relay.classic.GlassSwitch as ClassicSwitch

/** 同一个入口在两种外观中都可用。整行只有一个无障碍开关，按钮沿用各自的样式。 */
@Composable
internal fun MinimalModeRow(classic: Boolean, onChange: (Boolean) -> Unit) {
    var checked by remember { mutableStateOf(classic) }
    fun toggle(next: Boolean) {
        if (checked != classic || next == checked) return
        checked = next
        onChange(next)
    }
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 62.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = ::toggle)
            .padding(horizontal = if (classic) 8.dp else 0.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (classic) {
            Box(
                Modifier.size(34.dp).background(colors.surfaceVariant, RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Layers, null, Modifier.size(18.dp), tint = colors.primary)
            }
        } else {
            Icon(Icons.Outlined.Layers, null, Modifier.size(21.dp), tint = colors.onSurfaceVariant)
        }
        Spacer(Modifier.width(if (classic) 12.dp else 14.dp))
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text("极简模式", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(3.dp))
            Text(
                if (classic) "关闭后自动重启，回到粒子界面" else "开启后自动重启，切换到原版界面",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
        Box(Modifier.clearAndSetSemantics { }) {
            if (classic) ClassicSwitch(checked, ::toggle) else GlassSwitch(checked, ::toggle)
        }
    }
}
