package com.gurkhafury.app.ui.team

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gurkhafury.app.AppViewModel
import com.gurkhafury.app.data.*
import com.gurkhafury.app.ui.Navigator
import com.gurkhafury.app.ui.Screen
import com.gurkhafury.app.ui.admin.ToolCard
import com.gurkhafury.app.ui.common.*
import com.gurkhafury.app.ui.theme.pressScale
import com.gurkhafury.app.ui.theme.tabular
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val NEPAL = ZoneId.of("Asia/Kathmandu")
private fun hour12(h: Int) = "${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "AM" else "PM"}"

/** [21, 22, 23] -> "9 PM - 12 AM": each run of consecutive free hours becomes one range. */
private fun ranges(hours: List<Int>): String {
  val h = hours.sorted().distinct(); val out = mutableListOf<String>(); var i = 0
  while (i < h.size) { var j = i; while (j + 1 < h.size && h[j + 1] == h[j] + 1) j++; out.add("${hour12(h[i])} - ${hour12((h[j] + 1) % 24)}"); i = j + 1 }
  return out.joinToString(", ")
}

/** Manager Kit: the three manager tools. */
@Composable
fun ManagerKitScreen(vm: AppViewModel, nav: Navigator) {
  Scaffold(topBar = { GfTopBar("Manager Kit", onBack = { nav.pop() }) }) { pad ->
    Column(Modifier.padding(pad).fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      ToolCard(Icons.Filled.CalendarMonth, "Schedule Manager (Free Player Schedule)", "See who is free today and plan training") { nav.push(Screen.ScheduleManager) }
      ToolCard(Icons.Filled.EditNote, "Stats Editor", "Match number, attendance, open training and no-shows") { nav.push(Screen.StatsEditor) }
      ToolCard(Icons.AutoMirrored.Filled.List, "Hero / Gun / Essential List", "The options your players choose from") { nav.push(Screen.HeroList) }
    }
  }
}

// ---------------------------------------------------------------- Schedule Manager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleManagerScreen(vm: AppViewModel, nav: Navigator) {
  val today = remember { LocalDate.now(NEPAL) }
  var day by remember { mutableStateOf(today) }
  var tab by remember { mutableStateOf(0) }
  var picking by remember { mutableStateOf(false) }
  val sched = rememberAsync(vm, setOf("availability", "assignments"), day.toString()) { val p = vm.repo.coachPlayers(); p to vm.repo.availabilityOn(day.toString(), p.map { it.id }) }
  val label = when (day) { today -> "Today's"; today.plusDays(1) -> "Tomorrow's"; else -> day.format(DateTimeFormatter.ofPattern("d MMM")) + " " }
  val whenWord = when (day) { today -> "today"; today.plusDays(1) -> "tomorrow"; else -> "that day" }

  fun status(p: Person, m: Map<String, List<Int>>): String {
    val h = m[p.id] ?: return "N/A (Not logged in $whenWord)"
    return if (h.isEmpty()) "NOFREE" else ranges(h)
  }
  fun agentText(): String {
    val d = sched.data ?: return ""
    return "Player free times for ${day.format(DateTimeFormatter.ofPattern("EEEE, d MMM"))} (Nepal time):\n" +
      d.first.joinToString("\n") { "- ${it.name}: ${status(it, d.second)}" } +
      "\n\nWhich time is best for training? Suggest the best slot, who can attend it, and who is missing."
  }

  Scaffold(
    topBar = { GfTopBar("Schedule Manager", onBack = { nav.pop() }) },
    floatingActionButton = { if (sched.data?.first?.isNotEmpty() == true) ExtendedFloatingActionButton(onClick = { nav.push(Screen.AgentChat(null, agentText())) }, icon = { Icon(Icons.Filled.SmartToy, null) }, text = { Text("Agent") }) },
  ) { pad ->
    Column(Modifier.padding(pad).fillMaxSize()) {
      TabRow(selectedTabIndex = tab) {
        Tab(selected = tab == 0, onClick = { tab = 0; day = today }, text = { Text("Today") })
        Tab(selected = tab == 1, onClick = { tab = 1; day = today.plusDays(1) }, text = { Text("Tomorrow") })
        Tab(selected = tab == 2, onClick = { picking = true }, text = { Text(if (tab == 2) day.format(DateTimeFormatter.ofPattern("d MMM")) else "Date Select") })
      }
      val d = sched.data
      when {
        d == null && sched.error != null -> ErrorState(sched.error!!) { sched.reload() }
        d == null -> Loading()
        d.first.isEmpty() -> EmptyState(Icons.Filled.Groups, "No players yet", "Players assigned to you appear here.")
        else -> LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          item { Text("${label}Player Free Times", style = MaterialTheme.typography.titleMedium) }
          items(d.first, key = { it.id }) { p ->
            val given = d.second[p.id] != null
            OutlinedCard(Modifier.fillMaxWidth()) {
              Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(p.avatar, p.name, 40.dp); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                  Text("Player: ${p.name}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text(status(p, d.second), style = MaterialTheme.typography.bodyMedium, color = if (given) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (given) Text("Given", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
              }
            }
          }
        }
      }
    }
  }
  if (picking) {
    val st = rememberDatePickerState(initialSelectedDateMillis = day.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
      onDismissRequest = { picking = false },
      confirmButton = { TextButton(onClick = { st.selectedDateMillis?.let { day = java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate(); tab = 2 }; picking = false }) { Text("OK") } },
      dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
    ) { DatePicker(st) }
  }
}

// ---------------------------------------------------------------- Stats Editor

@Composable
fun StatsEditorScreen(vm: AppViewModel, nav: Navigator) {
  val stats = rememberAsync(vm, emptySet(), "stats") { vm.repo.managerStats() }
  Scaffold(topBar = { GfTopBar("Stats Editor", onBack = { nav.pop() }) }) { pad ->
    Box(Modifier.padding(pad).fillMaxSize()) {
      val list = stats.data
      when {
        list == null && stats.error != null -> ErrorState(stats.error!!) { stats.reload() }
        list == null -> Loading()
        list.isEmpty() -> EmptyState(Icons.Filled.Groups, "No assigned players", "An admin assigns players to you in Admin toolkit.")
        else -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
          item { SectionTitle("Assigned Players", Modifier.padding(start = 12.dp, top = 8.dp)) }
          items(list, key = { it.getString("id") }) { p ->
            val plate = p.str("nameplate"); val ink = if (plate != null) Color.White else MaterialTheme.colorScheme.onSurface
            val m = p.optInt("matches"); val a = p.optInt("attended"); val o = p.optInt("open_training"); val n = p.optInt("no_show")
            Nameplate(plate, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
              Row(Modifier.fillMaxWidth().pressScale { nav.push(Screen.PlayerStats(p.getString("id"), p.optString("name"), m, a, o, n)) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(p.str("avatar"), p.optString("name"), 44.dp); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                  Text(p.optString("name"), color = ink, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text("Match No: $m | Attendance: $a | Open Training: $o | No-Show: $n", color = ink.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.Filled.ChevronRight, null, tint = ink)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun PlayerStatsScreen(vm: AppViewModel, nav: Navigator, s: Screen.PlayerStats) {
  var matches by remember { mutableIntStateOf(s.matches) }
  var attended by remember { mutableIntStateOf(s.attended) }
  var open by remember { mutableIntStateOf(s.open) }
  var noShow by remember { mutableIntStateOf(s.noShow) }
  var saving by remember { mutableStateOf(false) }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  Scaffold(
    topBar = { GfTopBar("Edit Player Stats", onBack = { nav.pop() }) },
    snackbarHost = { SnackbarHost(snack) },
    bottomBar = {
      Button(enabled = !saving, modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), onClick = {
        saving = true
        guarded(scope, snack) { try { vm.repo.setPlayerStats(s.id, matches, attended, open, noShow); nav.pop() } finally { saving = false } }
      }) { Text("Done") }
    },
  ) { pad ->
    Column(Modifier.padding(pad).fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("Player: ${s.name}", style = MaterialTheme.typography.titleMedium)
      Stepper("1. Match Number", matches) { matches = it }
      Stepper("2. Attendance", attended) { attended = it }
      Stepper("3. Open Training", open) { open = it }
      Stepper("4. No-Show", noShow) { noShow = it }
      Text("These numbers replace the automatic count on the player's profile.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

@Composable
private fun Stepper(label: String, value: Int, onChange: (Int) -> Unit) {
  var typing by remember { mutableStateOf(false) }
  OutlinedCard(Modifier.fillMaxWidth()) {
    Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(label, Modifier.weight(1f))
      OutlinedIconButton(onClick = { onChange((value - 1).coerceAtLeast(0)) }) { Icon(Icons.Filled.Remove, "Less") }
      Text("$value", Modifier.widthIn(min = 44.dp).clickable { typing = true }, style = MaterialTheme.typography.titleMedium.tabular(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
      OutlinedIconButton(onClick = { onChange((value + 1).coerceAtMost(9999)) }) { Icon(Icons.Filled.Add, "More") }
    }
  }
  if (typing) {
    var t by remember { mutableStateOf(value.toString()) }
    AlertDialog(
      onDismissRequest = { typing = false }, title = { Text(label) },
      text = { OutlinedTextField(t, { t = it.filter(Char::isDigit).take(4) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
      confirmButton = { TextButton(onClick = { onChange(t.toIntOrNull() ?: value); typing = false }) { Text("OK") } },
      dismissButton = { TextButton(onClick = { typing = false }) { Text("Cancel") } },
    )
  }
}

// ---------------------------------------------------------------- Hero / Gun / Essential list

@Composable
fun HeroListScreen(vm: AppViewModel, nav: Navigator) {
  val ctx = LocalContext.current
  val me = vm.me ?: return
  val prefs = remember { ctx.getSharedPreferences("hero_list", android.content.Context.MODE_PRIVATE) }
  val games = rememberAsync(vm) { vm.repo.games() }
  val counts = rememberAsync(vm, emptySet(), "counts") { vm.repo.heroOptionCounts() }
  var game by rememberSaveable { mutableStateOf("") }            // "" = the general list
  val gameName = if (game.isEmpty()) "General" else games.data.orEmpty().toMap()[game] ?: game
  val saved = rememberAsync(vm, emptySet(), game) { vm.repo.myHeroOptions(game) }
  var exported by remember(game) { mutableStateOf(prefs.getBoolean("exported_${me.id}_$game", false)) }
  var pending by remember(game) { mutableStateOf<List<String>?>(null) }
  var error by remember(game) { mutableStateOf<String?>(null) }
  var saving by remember { mutableStateOf(false) }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val shown = pending ?: saved.data.orEmpty()
  val listState = rememberLazyListState()

  val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) {
      error = null
      try {
        val name = ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }.orEmpty()
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalArgumentException("Could not read that file.")
        if (bytes.size > 2_000_000) throw IllegalArgumentException("That file is too big (max 2 MB).")
        val xlsx = name.endsWith(".xlsx", true) || ctx.contentResolver.getType(uri).orEmpty().contains("spreadsheetml")
        val rows = if (xlsx) HeroFiles.parseXlsx(bytes) else HeroFiles.parseCsv(String(bytes, Charsets.UTF_8))
        pending = HeroFiles.toOptions(rows)
      } catch (e: IllegalArgumentException) { error = e.message }
      catch (e: Exception) { error = "Could not read that file. Use a .csv or .xlsx made from the blueprint." }
    }
  }

  Scaffold(topBar = { GfTopBar("Hero / Gun / Essential List", gameName, onBack = { nav.pop() }) }, snackbarHost = { SnackbarHost(snack) }) { pad ->
    Column(Modifier.padding(pad).fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      // one list per game; "General" is for options that apply to every game
      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val tabs = listOf("" to "General") + games.data.orEmpty()
        items(tabs) { (id, label) ->
          val n = counts.data?.get(id) ?: 0
          FilterChip(selected = game == id, onClick = { game = id }, label = { Text(if (n > 0) "$label · $n" else label) })
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = { pick.launch("*/*") }, enabled = exported, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("New (CSV / XLSX)") }
        OutlinedButton(onClick = {
          HeroFiles.shareBlueprint(ctx, HeroFiles.blueprint(saved.data.orEmpty()), "hero_gun_list_" + (game.ifEmpty { "general" }))
          prefs.edit().putBoolean("exported_${me.id}_$game", true).apply(); exported = true
        }, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.IosShare, null); Spacer(Modifier.width(6.dp)); Text("Export") }
      }
      if (!exported) Text("Export first for $gameName. The exported CSV is the blueprint: fill it in the same layout, then upload it with New. Players of this game pick from this list when they first log in.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      else OutlinedCard(Modifier.fillMaxWidth().clickable { pick.launch("*/*") }, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
        Box(Modifier.fillMaxWidth().padding(22.dp), contentAlignment = Alignment.Center) { Text("Upload .csv or .xlsx file for $gameName", color = MaterialTheme.colorScheme.onSurfaceVariant) }
      }
      error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
      Text(if (pending != null) "Option Preview · $gameName (not saved yet)" else "Option Preview · $gameName", style = MaterialTheme.typography.titleMedium)
      Column(Modifier.weight(1f).fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))) {
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 12.dp, vertical = 8.dp)) {
          Text("SN", Modifier.width(48.dp), style = MaterialTheme.typography.labelLarge); Text("Hero / Gun Name", style = MaterialTheme.typography.labelLarge)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
          if (shown.isEmpty()) Text(if (saved.loading) "Loading…" else "No options for $gameName yet.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
          LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(end = 22.dp)) {
            itemsIndexed(shown) { i, n ->
              Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) { Text("${i + 1}", Modifier.width(48.dp), style = MaterialTheme.typography.bodyLarge.tabular()); Text(n, maxLines = 1, overflow = TextOverflow.Ellipsis) }
              HorizontalDivider()
            }
          }
          if (shown.size > 8) FastScrollbar(listState, shown.size, Modifier.align(Alignment.CenterEnd))
        }
      }
      Button(enabled = pending != null && !saving, modifier = Modifier.fillMaxWidth(), onClick = {
        val list = pending ?: return@Button
        saving = true
        guarded(scope, snack) {
          try { val n = vm.repo.saveHeroOptions(game, list); pending = null; saved.reload(); counts.reload(); snack.showSnackbar("Saved $n options for $gameName") } finally { saving = false }
        }
      }) { Text("Save List") }
    }
  }
}

/** A thin draggable scrollbar for long lists: drag the thumb to jump through the list fast. */
@Composable
private fun FastScrollbar(state: LazyListState, count: Int, modifier: Modifier = Modifier) {
  val scope = rememberCoroutineScope()
  val frac = if (count <= 1) 0f else (state.firstVisibleItemIndex.toFloat() / (count - 1)).coerceIn(0f, 1f)
  BoxWithConstraints(modifier.width(22.dp).fillMaxHeight().pointerInput(count) {
    detectVerticalDragGestures { change, _ -> change.consume(); scope.launch { state.scrollToItem(((change.position.y / size.height).coerceIn(0f, 1f) * (count - 1)).toInt()) } }
  }) {
    Box(Modifier.align(Alignment.TopCenter).fillMaxHeight().width(3.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant))
    Box(Modifier.align(Alignment.TopCenter).offset(y = (maxHeight - 44.dp) * frac).size(width = 8.dp, height = 44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
  }
}
