package com.airbridge.relay.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.airbridge.relay.core.ChinaWorkCalendar
import com.airbridge.relay.data.QuietRepeat
import com.airbridge.relay.data.Rules
import com.airbridge.relay.i18n.AppLanguage
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val QuietRepeat.label: String
    get() = when (this) {
        QuietRepeat.DAILY -> "每天"
        QuietRepeat.WORKDAYS -> "法定工作日"
        QuietRepeat.REST_DAYS -> "休息日"
        QuietRepeat.WEEKDAYS -> "周一至周五"
        QuietRepeat.WEEKENDS -> "周末"
        QuietRepeat.CUSTOM -> "自选星期"
    }

private const val FALLBACK = "该年暂无调休数据，暂按周一至周五为工作日。"

/** 两套界面共用选择器，切回预设后仍记住上次自选的星期。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuietRepeatPicker(rules: Rules, update: ((Rules) -> Rules) -> Unit) {
    var show by rememberSaveable { mutableStateOf(false) }
    val locale = Locale.forLanguageTag(AppLanguage.current)
    val calendarAvailable = ChinaWorkCalendar.covers(LocalDate.now().year)
    val summary = if (rules.quietRepeat == QuietRepeat.CUSTOM) {
        DayOfWeek.values().filter { it.value in rules.quietWeekdays }
            .joinToString(if (AppLanguage.current == "zh") "、" else ", ") { it.getDisplayName(TextStyle.SHORT, locale) }
    } else rules.quietRepeat.label

    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { show = true }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text("重复", style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.width(16.dp))
        Text(summary, Modifier.weight(1f), color = accentColor(), textAlign = TextAlign.End,
            style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = mutedTextColor())
    }
    if (!calendarAvailable && (rules.quietRepeat == QuietRepeat.WORKDAYS || rules.quietRepeat == QuietRepeat.REST_DAYS)) {
        QuietHint(FALLBACK)
    }
    when {
        rules.quietStartMinute == rules.quietEndMinute -> QuietHint("起止时间相同，免打扰不生效。")
        rules.quietStartMinute > rules.quietEndMinute && rules.quietRepeat != QuietRepeat.DAILY ->
            QuietHint("跨午夜时，按开始当天判断。")
    }

    if (!show) return
    var editing by rememberSaveable { mutableStateOf(false) }
    var days by rememberSaveable { mutableStateOf(rules.quietWeekdays.toList()) }
    fun applyRepeat(mode: QuietRepeat) {
        update {
            if (mode == QuietRepeat.CUSTOM) it.copy(quietRepeat = mode, quietWeekdays = days.toSet())
            else it.copy(quietRepeat = mode)
        }
        show = false
    }
    ModalBottomSheet(
        onDismissRequest = { show = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = sheetColor(), shape = SheetShape, dragHandle = { SheetHandle() }
    ) {
        Column(signalSheetModifier().fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                if (editing) IconButton(onClick = { editing = false }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, AppLanguage.translate("返回"))
                }
                Text(if (editing) "自选星期" else "重复", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (editing) TextButton(onClick = { applyRepeat(QuietRepeat.CUSTOM) }, enabled = days.isNotEmpty()) {
                    Text("完成")
                }
            }
            if (editing) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DayOfWeek.values().forEach { day ->
                        val checked = day.value in days
                        QuietChoice(day.getDisplayName(TextStyle.FULL, locale), checked,
                            Modifier.toggleable(checked, role = Role.Checkbox) { add ->
                                days = if (add) days + day.value else days - day.value
                            })
                    }
                }
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                    QuietRepeat.entries.forEach { option ->
                        val selected = rules.quietRepeat == option
                        val hint = when (option) {
                            QuietRepeat.WORKDAYS -> "按中国大陆放假安排，含周末补班。"
                            QuietRepeat.REST_DAYS -> "含周末和放假调休，不含补班。"
                            else -> null
                        }
                        QuietChoice(option.label, selected,
                            Modifier.selectable(selected, role = Role.RadioButton) {
                                if (option == QuietRepeat.CUSTOM) editing = true else applyRepeat(option)
                            }, hint, option == QuietRepeat.CUSTOM)
                    }
                    if (!calendarAvailable) QuietHint(FALLBACK)
                }
            }
        }
    }
}

@Composable
private fun QuietHint(text: String) {
    Text(text, Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.bodySmall, color = mutedTextColor())
}

@Composable
private fun QuietChoice(label: String, selected: Boolean, modifier: Modifier, hint: String? = null, more: Boolean = false) {
    Row(modifier.fillMaxWidth().heightIn(min = 50.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge,
                color = if (selected) accentColor() else MaterialTheme.colorScheme.onSurface)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = mutedTextColor())
        }
        if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(22.dp), tint = accentColor())
        if (more) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = mutedTextColor())
    }
}
