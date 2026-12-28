package com.xaytag.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.xaytag.app.R
import com.xaytag.app.data.Listener

/** Balken, die mit der Stimme gehen. */
@Composable
fun Levels(level: Float, modifier: Modifier = Modifier) {
    val past = remember { mutableStateListOf<Float>().apply { repeat(27) { add(0f) } } }
    val now by rememberUpdatedState(level); val color = MaterialTheme.colorScheme.primary; val calm = MaterialTheme.colorScheme.outlineVariant
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(70); past.removeAt(0); past.add(now) } }
    Canvas(modifier.fillMaxWidth().height(44.dp)) {
        val w = 5.dp.toPx(); val step = size.width / past.size
        past.forEachIndexed { i, v -> val h = (v * size.height).coerceAtLeast(w); drawRoundRect(if (v > 0.12f) color else calm, Offset(i * step + (step - w) / 2, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2)) }
    }
}

@Composable
fun ListenPanel(l: Listener, title: String, modifier: Modifier = Modifier, onCancel: () -> Unit, onAgain: () -> Unit, hint: String = "A short pause between two things helps.", onDone: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(22.dp, 22.dp, 22.dp, 14.dp)) {
        Text(when { l.on -> title; l.waiting > 0 -> "One moment"; else -> l.error ?: title }, style = MaterialTheme.typography.titleLarge)
        val scroll = rememberScrollState()
        LaunchedEffect(l.said.size, l.waiting) { scroll.scrollTo(scroll.maxValue) }
        Column(Modifier.padding(vertical = 16.dp).heightIn(min = 96.dp, max = 260.dp).verticalScroll(scroll)) {
            l.said.forEach { Text(it.best.text, Modifier.padding(vertical = 3.dp), style = MaterialTheme.typography.bodyLarge) }
            if (l.waiting > 0) Text("…", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            else if (l.said.isEmpty() && l.on) Text(hint, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        }
        if (l.on) Levels(l.level) else Box(Modifier.fillMaxWidth().height(44.dp), Alignment.Center) { if (l.waiting > 0) LinearProgressIndicator(Modifier.fillMaxWidth(0.6f)) }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            TextButton(onCancel, Modifier.weight(1f).height(56.dp)) { Text("Cancel") }
            if (l.on || l.waiting > 0) Button(onDone, Modifier.weight(1f).height(56.dp), enabled = l.on) { Text("Done") }
            else Button(onAgain, Modifier.weight(1f).height(56.dp)) { Text("Try again") }
        }
    }
}

/** Der große runde Knopf. */
@Composable
fun MicButton(name: String, onClick: () -> Unit) = Box(
    Modifier.size(76.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).clickable(onClick = onClick).semantics { contentDescription = name }, Alignment.Center,
) { Icon(painterResource(R.drawable.mic), null, Modifier.size(34.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
