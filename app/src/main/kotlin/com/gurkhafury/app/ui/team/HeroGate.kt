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
private class GameOptions(val id: String, val name: String, val options: List<String>)

/** Players only: asks once, at first login, which heroes / guns they can play in each of their games (options come from their manager). Settings reopens it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeroGate(vm: AppViewModel) {
  val me = vm.me ?: return
  if (me.role != "player") return
  var status by remember(me.id) { mutableStateOf<JSONObject?>(null) }
  var picked by remember(me.id) { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
  var query by remember { mutableStateOf("") }
  var error by remember { mutableStateOf<String?>(null) }
  var saving by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  LaunchedEffect(me.id, HeroPick.editing) {
    runCatching { vm.repo.heroStatus() }.onSuccess { st ->
      status = st
      val arr = st.optJSONArray("games")
      picked = (0 until (arr?.length() ?: 0)).map { arr!!.getJSONObject(it) }.associate { it.getString("id") to strings(it.optJSONArray("mine")).toSet() }
    }
  }
  val st = status ?: return
  val first = !st.optBoolean("done")
  if (!first && !HeroPick.editing) return
  val arr = st.optJSONArray("games")
  val games = (0 until (arr?.length() ?: 0)).map { arr!!.getJSONObject(it) }.map { GameOptions(it.getString("id"), it.optString("name"), strings(it.optJSONArray("options"))) }
  if (games.isEmpty()) {
    if (HeroPick.editing) AlertDialog(
      onDismissRequest = { HeroPick.editing = false },
      text = { Text("Your manager has not added hero or gun options for your games yet. You will be asked once they do.") },
      confirmButton = { TextButton(onClick = { HeroPick.editing = false }) { Text("OK") } },
    )
    return
  }
  val total = picked.values.sumOf { it.size }
  AlertDialog(
    onDismissRequest = { if (!first) HeroPick.editing = false },
    properties = DialogProperties(dismissOnBackPress = !first, dismissOnClickOutside = !first),
    title = { Text("Which heroes / guns can you play?") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Pick every one you can play in each game. Your manager and coach can see your choice.", style = MaterialTheme.typography.bodySmall)
        if (games.sumOf { it.options.size } > 12) OutlinedTextField(query, { query = it.take(30) }, label = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          games.forEach { g ->
            val shown = g.options.filter { query.isBlank() || it.contains(query, true) }
            if (shown.isNotEmpty()) {
              Text(g.name, style = MaterialTheme.typography.titleSmall)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                shown.forEach { o ->
                  val on = o in picked[g.id].orEmpty()
                  FilterChip(selected = on, onClick = { picked = picked + (g.id to (if (on) picked[g.id].orEmpty() - o else picked[g.id].orEmpty() + o)) }, label = { Text(o) })
                }
              }
            }
          }
        }
        Text("$total selected", style = MaterialTheme.typography.labelMedium)
      }
    },
    confirmButton = {
      TextButton(enabled = total > 0 && !saving, onClick = {
        saving = true; error = null
        scope.launch {
          runCatching { vm.repo.setMyHeroes(picked) }
            .onSuccess { status = JSONObject(st.toString()).put("done", true); HeroPick.editing = false }
            .onFailure { error = it.message ?: "Could not save. Try again." }
          saving = false
        }
      }) { Text("Save") }
    },
    dismissButton = if (first) null else ({ TextButton(onClick = { HeroPick.editing = false }) { Text("Cancel") } }),
  )
}
