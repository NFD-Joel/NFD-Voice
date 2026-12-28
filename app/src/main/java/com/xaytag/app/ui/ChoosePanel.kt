package com.xaytag.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.xaytag.app.R
import com.xaytag.app.core.*
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Klaus ist sich nicht sicher: Der Satz lässt sich verbessern, und man wählt, was es werden soll. */
@Composable
fun ChoosePanel(p: Plan, missing: String?, modifier: Modifier, onCancel: () -> Unit, onAgain: () -> Unit, onCopy: () -> Unit, onGo: (Plan) -> Unit) {
    val colors = MaterialTheme.colorScheme; var text by remember(p) { mutableStateOf(p.text) }
    Column(modifier.fillMaxWidth().padding(22.dp, 22.dp, 22.dp, 14.dp)) {
        Text(if (missing != null) "$missing is missing" else "What should this become?", style = MaterialTheme.typography.titleLarge)
        if (missing != null) Text("Add it in Obtainium like the other NFD apps, then ask Klaus again.", Modifier.padding(top = 6.dp), color = colors.onSurfaceVariant)
        BasicTextField(text, { text = it }, Modifier.fillMaxWidth().padding(vertical = 16.dp).background(colors.surfaceContainerLow, RoundedCornerShape(18.dp)).padding(16.dp, 14.dp).semantics { contentDescription = "What Klaus heard" }, textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface), cursorBrush = SolidColor(colors.primary), maxLines = 5)
        // Nach einer Verbesserung versteht er es vielleicht doch
        val now = LocalDateTime.now(); val again = remember(text) { if (text.isBlank()) null else runCatching { understand(listOf(text), now) }.getOrNull() }
        val hour = now.truncatedTo(ChronoUnit.HOURS).plusHours(1)
        fun time(what: What) = (again?.takeIf { it.start != null && it.end != null } ?: Plan(what, text, now.toLocalDate().atStartOfDay(), now.toLocalDate().atStartOfDay(), true)).copy(what = what, text = text).let { if (what == What.EVENT && it.allDay && again?.start == null) it.copy(start = hour, end = hour.plusHours(1), allDay = false) else it }
        if (missing != null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { TextButton(onCancel, Modifier.weight(1f).height(56.dp)) { Text("Cancel") }; Button(onCopy, Modifier.weight(1f).height(56.dp)) { Text("Copy address") } }
        else {
            if (again?.sure == true) Button({ onGo(again) }, Modifier.fillMaxWidth().padding(bottom = 10.dp).height(56.dp)) { Text(again.what.word()) }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Tile(R.drawable.calendar, "Event") { onGo(time(What.EVENT)) }; Tile(R.drawable.task, "Task") { onGo(time(What.TASK)) }; Tile(R.drawable.note, "Note") { onGo(Plan(What.NOTE, text = text)) }
                Tile(R.drawable.list, "List") { onGo(Plan(What.LIST, "Checklist", items = text.split(Regex(",\\s*|\\.\\s+|\\s(?:und|y|and)\\s")).map { it.trim(' ', '.') }.filter { it.isNotEmpty() })) }; Tile(R.drawable.wallet, "Budget") { onGo(Plan(What.MONEY, text = text)) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(12.dp)) { TextButton(onCancel, Modifier.weight(1f).height(52.dp)) { Text("Cancel") }; TextButton(onAgain, Modifier.weight(1f).height(52.dp)) { Text("Say it again") } }
        }
    }
}
private fun What.word() = when (this) { What.EVENT -> "Add to calendar"; What.TASK -> "Add as task"; What.NOTE -> "New note"; What.LIST -> "New checklist"; What.MONEY -> "Add to budget"; What.ALARM -> "Set alarm"; What.TIMER -> "Set timer"; What.OPEN -> "Open app" }

@Composable
private fun RowScope.Tile(icon: Int, name: String, onClick: () -> Unit) = Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).clickable(onClick = onClick).padding(vertical = 13.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary); Text(name, Modifier.padding(top = 5.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1)
}
