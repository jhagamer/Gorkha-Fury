package com.gurkhafury.app.ui.team

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.gurkhafury.app.AppViewModel
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

object HeroPick { var editing by mutableStateOf(false) }

private fun strings(a: JSONArray?): List<String> = (0 until (a?.length() ?: 0)).map { a!!.getString(it) }

/** Players only: asks once, at first login, which heroes / guns they can play (options come from their manager). Settings reopens it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeroGate(vm: AppViewModel) {
  val me = vm.me ?: return
  if (me.role != "player") return
  var status by remember(me.id) { mutableStateOf<JSONObject?>(null) }
  var picked by remember(me.id) { mutableStateOf(setOf<String>()) }
  var query by remember { mutableStateOf("") }
  var error by remember { mutableStateOf<String?>(null) }
  var saving by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  LaunchedEffect(me.id, HeroPick.editing) {
    runCatching { vm.repo.heroStatus() }.onSuccess { status = it; picked = strings(it.optJSONArray("mine")).toSet() }
  }
  val st = status ?: return
  val options = strings(st.optJSONArray("options"))
  val first = !st.optBoolean("done")
  if (!first && !HeroPick.editing) return
  if (options.isEmpty()) {
    if (HeroPick.editing) AlertDialog(
      onDismissRequest = { HeroPick.editing = false },
      text = { Text("Your manager has not added any hero or gun options yet. You will be asked once they do.") },
      confirmButton = { TextButton(onClick = { HeroPick.editing = false }) { Text("OK") } },
    )
    return
  }
  AlertDialog(
    onDismissRequest = { if (!first) HeroPick.editing = false },
    properties = DialogProperties(dismissOnBackPress = !first, dismissOnClickOutside = !first),
    title = { Text("Which heroes / guns can you play?") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Pick every one you can play. Your manager and coach can see your choice.", style = MaterialTheme.typography.bodySmall)
        if (options.size > 12) OutlinedTextField(query, { query = it.take(30) }, label = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.filter { query.isBlank() || it.contains(query, true) }.forEach { o -> FilterChip(selected = o in picked, onClick = { picked = if (o in picked) picked - o else picked + o }, label = { Text(o) }) }
          }
        }
        Text("${picked.size} selected", style = MaterialTheme.typography.labelMedium)
      }
    },
    confirmButton = {
      TextButton(enabled = picked.isNotEmpty() && !saving, onClick = {
        saving = true; error = null
        scope.launch {
          runCatching { vm.repo.setMyHeroes(picked.toList()) }
            .onSuccess { status = JSONObject(st.toString()).put("done", true).put("mine", JSONArray(picked.toList())); HeroPick.editing = false }
            .onFailure { error = it.message ?: "Could not save. Try again." }
          saving = false
        }
      }) { Text("Save") }
    },
    dismissButton = if (first) null else ({ TextButton(onClick = { HeroPick.editing = false }) { Text("Cancel") } }),
  )
}
