package com.airbridge.relay.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.airbridge.relay.data.ChannelSecretStore
import com.airbridge.relay.send.ContentCipher

/** Shared sender/receiver field; clipboard export is explicit and marked sensitive on Android 13+. */
@Composable
internal fun EncryptionKeyField(
    value: String,
    onChange: (String) -> Unit,
    bark: Boolean = false,
    allowGenerate: Boolean = true
) {
    val context = LocalContext.current
    var revealed by remember { mutableStateOf(false) }
    val available = value != ChannelSecretStore.UNAVAILABLE
    val valid = if (bark) ContentCipher.validBarkKey(value) else ContentCipher.validKey(value)
    GlassTextField(
        value = if (available) value else "",
        onValueChange = { onChange(it.take(128)) },
        label = "内容加密密钥",
        hint = if (!available) "密钥不可用，请重新填写" else if (bark) "与 Bark 客户端一致" else "64 位十六进制密钥",
        secret = !revealed
    )
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        if (allowGenerate) Text("生成随机密钥", style = MaterialTheme.typography.labelMedium, color = accentColor(),
            modifier = Modifier.pressFade { onChange(if (bark) ContentCipher.generateBarkKey() else ContentCipher.generateKey()); revealed = false }
                .padding(vertical = 10.dp))
        Text(if (revealed) "隐藏" else "显示", style = MaterialTheme.typography.labelMedium, color = accentColor(),
            modifier = Modifier.pressFade { revealed = !revealed }.padding(vertical = 10.dp))
        if (valid && available) Text("复制", style = MaterialTheme.typography.labelMedium, color = accentColor(),
            modifier = Modifier.pressFade {
                val clip = ClipData.newPlainText("Q 加密密钥", value)
                if (Build.VERSION.SDK_INT >= 33) clip.description.extras = PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.setPrimaryClip(clip)
            }.padding(vertical = 10.dp))
    }
}
