package com.gurkhafury.app.ui.team

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Message
import android.util.Log
import android.webkit.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.onStart
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.gurkhafury.app.AppViewModel
import com.gurkhafury.app.data.*
import com.gurkhafury.app.ui.Navigator
import com.gurkhafury.app.ui.Screen
import com.gurkhafury.app.ui.common.*
import com.gurkhafury.app.ui.theme.pressScale
import org.json.JSONObject
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal fun loadoutLabel(game: String) = when (game) {
  "mlbb", "dota2", "lol" -> "Hero"
  "valorant" -> "Agent"
  "pubg", "freefire", "fortnite", "cs2" -> "Guns"
  else -> "Loadout"
}
private fun JSONObject.who(): JSONObject? = optJSONObject("members")
private fun JSONObject.pname(): String = who()?.let { it.str("full_name") ?: it.str("username") } ?: "Player"

/** Coach panel home: Hub of groups filtered by game, plus the flat Players list. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CoachPanelScreen(vm: AppViewModel, nav: Navigator) {
  val me = vm.me ?: return
  val admin = me.role == "admin"
  var tab by rememberSaveable { mutableStateOf(0) }
  var game by rememberSaveable { mutableStateOf<String?>(null) }
  val lineups = rememberAsync(vm, setOf("lineups"), "hub") { vm.repo.lineups() }
  val games = rememberAsync(vm) { vm.repo.games() }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  var creating by remember { mutableStateOf(false) }

  Scaffold(
    topBar = {
      GfTopBar("Hub", "Coach panel", onBack = { nav.pop() }, actions = {
        if (admin) IconButton(onClick = { nav.push(Screen.GameUrls) }) { Icon(Icons.Filled.Link, "Game links") }
        IconButton(onClick = { nav.push(Screen.Profile(me.id)) }) { Icon(Icons.Filled.Person, "My profile") }
      })
    },
    snackbarHost = { SnackbarHost(snack) },
    floatingActionButton = { if (admin && tab == 0) ExtendedFloatingActionButton(onClick = { creating = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New group") }) },
  ) { pad ->
    Column(Modifier.padding(pad).fillMaxSize()) {
      TabRow(selectedTabIndex = tab) { listOf("Groups", "Players").forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) } }
      if (tab == 1) CoachPlayersContent(vm, nav)
      else {
        val all = lineups.data
        val names = games.data.orEmpty().toMap()
        when {
          all == null && lineups.error != null -> ErrorState(lineups.error!!) { lineups.reload() }
          all == null -> Loading()
          else -> {
            val present = all.map { it.getString("game_id") }.distinct()
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              item { FilterChip(selected = game == null, onClick = { game = null }, label = { Text("All") }) }
              items(present) { g -> FilterChip(selected = game == g, onClick = { game = g }, label = { Text(names[g] ?: g) }) }
            }
            val shown = all.filter { game == null || it.getString("game_id") == game }
            if (shown.isEmpty()) EmptyState(Icons.Filled.Groups, "No groups yet", if (admin) "Tap New group to create the first one." else "Groups you coach or manage appear here.")
            else LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              items(shown, key = { it.getString("id") }) { l ->
                val gid = l.getString("game_id"); val name = l.getString("name")
                val players = l.optJSONArray("lineup_players")?.objects().orEmpty()
                OutlinedCard(Modifier.fillMaxWidth().pressScale { nav.push(Screen.Group(l.getString("id"), name, gid)) }) {
                  Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(null, name, 52.dp); Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                      Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                      Text(names[gid] ?: gid, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                      Spacer(Modifier.height(6.dp))
                      if (players.isEmpty()) Text("No players yet", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                      else Row(horizontalArrangement = Arrangement.spacedBy((-8).dp), verticalAlignment = Alignment.CenterVertically) {
                        players.take(4).forEach { Avatar(it.who()?.str("avatar"), it.pname(), 28.dp) }
                        if (players.size > 4) Text("  +${players.size - 4}", style = MaterialTheme.typography.labelMedium)
                      }
                    }
                    Icon(Icons.Filled.ChevronRight, null)
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  if (creating) {
    var n by remember { mutableStateOf("") }
    var g by remember { mutableStateOf<String?>(game) }
    AlertDialog(
      onDismissRequest = { creating = false },
      title = { Text("New group") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(n, { n = it.take(40) }, label = { Text("Group name") }, singleLine = true)
          Text("Game", style = MaterialTheme.typography.labelLarge)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { games.data.orEmpty().forEach { (id, label) -> FilterChip(selected = g == id, onClick = { g = id }, label = { Text(label) }) } }
        }
      },
      confirmButton = { TextButton(enabled = n.isNotBlank() && g != null, onClick = { val gg = g!!; val nn = n.trim(); creating = false; guarded(scope, snack) { vm.repo.addLineup(nn, gg); lineups.reload() } }) { Text("Create") } },
      dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel") } },
    )
  }
}

/** Group details: website button, players, and the role / hero or guns table. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GroupScreen(vm: AppViewModel, nav: Navigator, s: Screen.Group) {
  val me = vm.me ?: return
  val admin = me.role == "admin"
  val canManage = admin || me.role == "manager"
  val data = rememberAsync(vm, setOf("lineups", "lineup_players"), s.lineupId) { vm.repo.lineups().firstOrNull { it.getString("id") == s.lineupId } }
  val urls = rememberAsync(vm, setOf("game_urls")) { vm.repo.gameUrls() }
  val eligible = rememberAsync(vm, emptySet(), s.game) { vm.repo.playersOfGame(s.game) }
  // what each player picked at first login; shown wherever the manager has not typed a loadout
  val picks = rememberAsync(vm, setOf("lineups", "lineup_players", "player_heroes"), s.lineupId) {
    vm.repo.heroPicks(vm.repo.lineups().firstOrNull { it.getString("id") == s.lineupId }?.optJSONArray("lineup_players")?.objects().orEmpty().map { it.getString("member_id") })
  }
  val games = rememberAsync(vm) { vm.repo.games() }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  var picking by remember { mutableStateOf(false) }
  var editing by remember { mutableStateOf<JSONObject?>(null) }
  var removing by remember { mutableStateOf<JSONObject?>(null) }
  var deleting by remember { mutableStateOf(false) }
  val gameName = games.data.orEmpty().toMap()[s.game] ?: s.game
  fun act(block: suspend () -> Unit) = guarded(scope, snack) { block(); data.reload(); picks.reload() }
  val g = data.data
  val rows = g?.optJSONArray("lineup_players")?.objects().orEmpty()

  Scaffold(
    topBar = {
      GfTopBar(s.name, gameName, onBack = { nav.pop() }, actions = {
        if (canManage) IconButton(onClick = { picking = true }) { Icon(Icons.Filled.PersonAdd, "Edit players") }
        if (admin) IconButton(onClick = { deleting = true }) { Icon(Icons.Filled.Delete, "Delete group") }
      })
    },
    snackbarHost = { SnackbarHost(snack) },
  ) { pad ->
    Box(Modifier.padding(pad).fillMaxSize()) {
      when {
        g == null && data.error != null -> ErrorState(data.error!!) { data.reload() }
        g == null && data.loading -> Loading()
        g == null -> EmptyState(Icons.Filled.Groups, "Group not found", "It may have been deleted.")
        else -> LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
          item {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
              Avatar(null, s.name, 64.dp); Spacer(Modifier.width(14.dp))
              Column(Modifier.weight(1f)) { Text(s.name, style = MaterialTheme.typography.headlineSmall); Text(gameName, color = MaterialTheme.colorScheme.onSurfaceVariant) }
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                FilledTonalIconButton(onClick = {
                  if (urls.data?.get(s.game) != null) nav.push(Screen.Strategy(s.lineupId, s.name, s.game))
                  else scope.launch { snack.showSnackbar("No link for $gameName yet. An admin adds it in Admin toolkit, URLs / Game.") }
                }) { Icon(Icons.Filled.Link, "Website") }
                Text("Website", style = MaterialTheme.typography.labelSmall)
              }
            }
          }
          item { SectionTitle("Players", Modifier.padding(start = 12.dp)) }
          if (rows.isEmpty()) item { Text(if (canManage) "No players yet. Tap the add-person icon above." else "No players in this group yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
          items(rows, key = { it.getString("member_id") }) { r ->
            val id = r.getString("member_id"); val name = r.pname()
            val plate = r.who()?.str("nameplate")
            val ink = if (plate != null) Color.White else MaterialTheme.colorScheme.onSurface
            Nameplate(plate, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)) {
              Row(Modifier.fillMaxWidth().clickable { nav.push(if (me.role == "player") Screen.Profile(id) else Screen.CoachPlayer(id, name)) }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(r.who()?.str("avatar"), name, 44.dp); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                  Text(name, color = ink, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text(listOfNotNull(r.str("role"), shownLoadout(r, picks.data.orEmpty(), s.game)).joinToString(" · ").ifEmpty { "Tap to open player profile" }, color = ink.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (canManage) IconButton(onClick = { editing = r }) { Icon(Icons.Filled.Edit, "Edit $name's role", tint = ink) }
                if (canManage) IconButton(onClick = { removing = r }) { Icon(Icons.Filled.PersonRemove, "Remove $name from group", tint = ink) }
              }
            }
          }
          item { SectionTitle("Role / ${loadoutLabel(s.game)}", Modifier.padding(start = 12.dp, top = 12.dp)) }
          item { ElevatedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { RosterTable(rows, s.game, picks.data.orEmpty(), Modifier.padding(12.dp)) } }
        }
      }
    }
  }

  if (picking) {
    val current = rows.map { it.getString("member_id") }.toSet()
    PickPlayers("Group players", (eligible.data.orEmpty() + rows.mapNotNull { it.who()?.toPerson() }).distinctBy { it.id }, current, { picking = false }) { ids -> picking = false; act { vm.repo.setLineupPlayers(s.lineupId, ids, current) } }
  }
  editing?.let { r ->
    var role by remember { mutableStateOf(r.str("role").orEmpty()) }
    var load by remember { mutableStateOf(r.str("loadout").orEmpty()) }
    AlertDialog(
      onDismissRequest = { editing = null },
      title = { Text(r.pname()) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(role, { role = it.take(30) }, label = { Text("Role") }, placeholder = { Text("Jungler, Gold lane, IGL...") }, singleLine = true)
          OutlinedTextField(load, { load = it.take(40) }, label = { Text(loadoutLabel(s.game)) }, placeholder = { Text("Ling, Claude, M416...") }, singleLine = true)
          val own = picksFor(picks.data.orEmpty(), r.getString("member_id"), s.game)
          if (own.isNotEmpty()) {
            Text("Picked by the player", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { own.forEach { o -> AssistChip(onClick = { load = o.take(40) }, label = { Text(o) }) } }
          }
        }
      },
      confirmButton = { TextButton(onClick = { editing = null; act { vm.repo.setLoadout(s.lineupId, r.getString("member_id"), role.trim().ifEmpty { null }, load.trim().ifEmpty { null }) } }) { Text("Save") } },
      dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
    )
  }
  removing?.let { r ->
    val who = r.pname()
    AlertDialog(
      onDismissRequest = { removing = null },
      text = { Text("Remove $who from ${s.name}? Their account stays; only their place in this group (role and hero / gun) is removed.") },
      confirmButton = { TextButton(onClick = { removing = null; act { vm.repo.removeFromLineup(s.lineupId, r.getString("member_id")) } }) { Text("Remove", color = MaterialTheme.colorScheme.error) } },
      dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
    )
  }
  if (deleting) AlertDialog(
    onDismissRequest = { deleting = false },
    text = { Text("Delete ${s.name}? The players stay; only the group and its roles are removed.") },
    confirmButton = { TextButton(onClick = { deleting = false; guarded(scope, snack) { vm.repo.deleteLineup(s.lineupId); nav.pop() } }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
  )
}

private fun shownLoadout(r: JSONObject, picks: Map<String, Map<String, List<String>>>, game: String): String? =
  r.str("loadout") ?: picksFor(picks, r.optString("member_id"), game).joinToString(", ").ifEmpty { null }

@Composable
private fun RosterTable(rows: List<JSONObject>, game: String, picks: Map<String, Map<String, List<String>>>, modifier: Modifier = Modifier) {
  Column(modifier) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
      Text("Player", Modifier.weight(1.2f), style = MaterialTheme.typography.labelLarge)
      Text("Role", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
      Text(loadoutLabel(game), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
    }
    HorizontalDivider()
    if (rows.isEmpty()) Text("Nobody yet", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 10.dp))
    rows.forEach { r ->
      Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(r.pname(), Modifier.weight(1.2f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(r.str("role") ?: "-", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(shownLoadout(r, picks, game) ?: "-", Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
      }
      HorizontalDivider()
    }
  }
}

/** The admin-picked strategy website. It opens in a Chrome tab (real Chrome, so pop-ups, terms boxes and tutorials work); the roster table stays on this screen. */
@Composable
fun StrategyScreen(vm: AppViewModel, nav: Navigator, s: Screen.Strategy) {
  val ctx = LocalContext.current
  val url = rememberAsync(vm, setOf("game_urls"), s.game) { vm.repo.gameUrls()[s.game] }
  val roster = rememberAsync(vm, setOf("lineups", "lineup_players"), s.lineupId) { vm.repo.lineups().firstOrNull { it.getString("id") == s.lineupId }?.optJSONArray("lineup_players")?.objects().orEmpty() }
  val picks = rememberAsync(vm, setOf("lineups", "lineup_players", "player_heroes"), s.lineupId) {
    val ids = vm.repo.lineups().firstOrNull { it.getString("id") == s.lineupId }?.optJSONArray("lineup_players")?.objects().orEmpty().map { it.getString("member_id") }
    vm.repo.heroPicks(ids)
  }
  fun open(u: String) {
    // floating roster bubble over the Chrome tab (needs "Display over other apps"; skipped silently until it is allowed)
    RosterOverlay.show(ctx, "Player / Role / ${loadoutLabel(s.game)}", roster.data.orEmpty().map { Triple(it.pname(), it.str("role") ?: "-", shownLoadout(it, picks.data.orEmpty(), s.game) ?: "-") })
    val tab = androidx.browser.customtabs.CustomTabsIntent.Builder().setShowTitle(true).setUrlBarHidingEnabled(true).setShareState(androidx.browser.customtabs.CustomTabsIntent.SHARE_STATE_OFF)
      .setDefaultColorSchemeParams(androidx.browser.customtabs.CustomTabColorSchemeParams.Builder().setToolbarColor(android.graphics.Color.parseColor("#0B0E14")).build()).build()
    runCatching { tab.launchUrl(ctx, Uri.parse(u)) }.onFailure { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
  }
  var opened by rememberSaveable { mutableStateOf(false) }
  var canOverlay by remember { mutableStateOf(RosterOverlay.canShow(ctx)) }
  // back in the app: no bubble needed, and re-read the overlay permission (the user may just have granted it)
  val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
  DisposableEffect(owner) {
    val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) { RosterOverlay.hide(); canOverlay = RosterOverlay.canShow(ctx) } }
    owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs); RosterOverlay.hide() }
  }
  // open the site once the link and roster are loaded; Back returns here
  val ready = url.data != null && (roster.data != null || roster.error != null) && (picks.data != null || picks.error != null)
  LaunchedEffect(ready) { val u = url.data; if (ready && u != null && !opened) { opened = true; open(u) } }

  Scaffold(topBar = { GfTopBar("Strategy Ground", s.name, onBack = { nav.pop() }) }) { pad ->
    Box(Modifier.padding(pad).fillMaxSize()) {
      val u = url.data
      if (u == null) {
        if (url.error != null) ErrorState(url.error!!) { url.reload() }
        else if (url.loading) Loading()
        else EmptyState(Icons.Filled.Link, "No link set", "An admin can add one in Admin toolkit, URLs / Game.")
      } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
          Button(onClick = { open(u) }, Modifier.fillMaxWidth()) { Icon(Icons.Filled.OpenInBrowser, null); Spacer(Modifier.width(8.dp)); Text("Open strategy site") }
          if (!canOverlay) OutlinedButton(onClick = { ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, Modifier.fillMaxWidth()) { Text("Show roster over the site (allow once)") }
          ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
              Text("Player / Role / ${loadoutLabel(s.game)}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
              RosterTable(roster.data.orEmpty(), s.game, picks.data.orEmpty())
            }
          }
        }
      }
    }
  }
}
