package com.gurkhafury.app.ui.common

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gurkhafury.app.BuildConfig
import com.gurkhafury.app.data.Updater
import kotlinx.coroutines.launch

/** Checks GitHub for a newer release when the app opens and offers the update. */
@Composable
fun UpdateGate() {
  val ctx = LocalContext.current
  val scope = rememberCoroutineScope()
  // checks when the app opens and every time it comes back to the front (throttled to once per 6 hours)
  val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
  DisposableEffect(owner) {
    val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) scope.launch { Updater.check(ctx, manual = false) } }
    owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs) }
  }
  val rel = Updater.available ?: return
  val busy = Updater.progress != null
  AlertDialog(
    onDismissRequest = { if (!busy) Updater.later(ctx) },
    title = { Text("Update available") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Version ${rel.version} is ready. You have ${BuildConfig.VERSION_NAME}.")
        if (rel.notes.isNotBlank()) Text(rel.notes.trim().take(500), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Updater.progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()); Text("Downloading ${(it * 100).toInt()}%", style = MaterialTheme.typography.labelMedium) }
        Updater.message?.takeIf { !busy && !it.startsWith("Version") }?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
      }
    },
    confirmButton = { TextButton(enabled = !busy, onClick = { scope.launch { Updater.downloadAndInstall(ctx) } }) { Text("Update") } },
    dismissButton = { TextButton(enabled = !busy, onClick = { Updater.later(ctx) }) { Text("Later") } },
  )
}
