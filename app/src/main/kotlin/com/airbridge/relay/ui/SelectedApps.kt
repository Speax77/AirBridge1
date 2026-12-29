package com.airbridge.relay.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.airbridge.relay.i18n.AppLanguage

internal fun List<AppOption>.filterApps(selectedOnly: Set<String>?, query: String = ""): List<AppOption> {
    val key = query.trim()
    if (selectedOnly == null && key.isEmpty()) return this
    return filter {
        (selectedOnly == null || it.pkg in selectedOnly) &&
            (key.isEmpty() || it.label.contains(key, true) || it.pkg.contains(key, true))
    }
}

@Composable
private fun NotificationAppIcon(app: AppOption) {
    val modifier = Modifier.size(30.dp).clip(RoundedCornerShape(8.dp))
    if (app.icon != null) {
        Image(app.icon, null, modifier)
    } else {
        Icon(Icons.Rounded.Android, null, modifier.padding(3.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 在选择器内提供完整包名，便于核对同名 App，点按取消勾选。 */
@Composable
internal fun CheckedAppRow(app: AppOption, modifier: Modifier, onRemove: () -> Unit) {
    Row(
        modifier.fillMaxWidth().rowPress(onClick = onRemove).heightIn(min = 64.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NotificationAppIcon(app)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, style = MaterialTheme.typography.bodyLarge, localize = false)
            if (app.label != app.pkg) {
                Text(app.pkg, style = MaterialTheme.typography.bodySmall, color = mutedTextColor(), localize = false)
            }
        }
        Spacer(Modifier.width(10.dp))
        Icon(Icons.Rounded.CheckCircle, AppLanguage.translate("移除"), Modifier.size(22.dp), tint = accentColor())
    }
}
