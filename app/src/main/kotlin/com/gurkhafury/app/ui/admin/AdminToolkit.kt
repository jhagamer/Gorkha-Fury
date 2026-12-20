package com.gurkhafury.app.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gurkhafury.app.AppViewModel
import com.gurkhafury.app.ui.Navigator
import com.gurkhafury.app.ui.Screen
import com.gurkhafury.app.ui.common.*
import com.gurkhafury.app.ui.theme.pressScale

/** Admin toolkit menu: accounts, and the web links used by the Strategy Ground. */
@Composable
fun AdminToolkitScreen(vm: AppViewModel, nav: Navigator) {
  Scaffold(topBar = { GfTopBar("Admin toolkit", onBack = { nav.pop() }) }) { pad ->
    Column(Modifier.padding(pad).fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      ToolCard(Icons.Filled.Groups, "Register / Remove", "Manage registered accounts and roles") { nav.push(Screen.Accounts) }
      ToolCard(Icons.Filled.Link, "URLs / Game", "Set game links and web strategy URLs") { nav.push(Screen.GameUrls) }
    }
  }
}

@Composable
internal fun ToolCard(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
  OutlinedCard(Modifier.fillMaxWidth().pressScale(onClick)) {
    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(icon, null, Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer).padding(10.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
      Spacer(Modifier.width(14.dp))
      Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
      Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
    }
  }
}

/** https only; a missing scheme is added. Returns null when it is not a usable web address. */
internal fun cleanUrl(input: String): String? {
  var t = input.trim().replace(" ", "")
  if (t.startsWith("http://", true)) t = "https://" + t.substring(7)
  if (!t.startsWith("https://", true)) t = "https://$t"
  val host = runCatching { java.net.URI(t).host }.getOrNull()
  return if (host != null && host.contains('.')) t else null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameUrlsScreen(vm: AppViewModel, nav: Navigator) {
  val urls = rememberAsync(vm, setOf("game_urls")) { vm.repo.gameUrls() }
  val games = rememberAsync(vm) { vm.repo.games() }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val uri = LocalUriHandler.current
  val names = games.data.orEmpty().toMap()
  var adding by remember { mutableStateOf(false) }
  var picking by remember { mutableStateOf(false) }
  var newGame by remember { mutableStateOf<String?>(null) }
  var newUrl by remember { mutableStateOf("") }
  var editing by remember { mutableStateOf<String?>(null) }
  var editUrl by remember { mutableStateOf("") }
  fun act(block: suspend () -> Unit) = guarded(scope, snack) { block(); urls.reload() }

  Scaffold(
    topBar = { GfTopBar("URLs", onBack = { nav.pop() }, actions = { IconButton(onClick = { newGame = null; newUrl = ""; adding = true }) { Icon(Icons.Filled.Add, "Add game URL") } }) },
    snackbarHost = { SnackbarHost(snack) },
  ) { pad ->
    Box(Modifier.padding(pad).fillMaxSize()) {
      val map = urls.data
      when {
        map == null && urls.error != null -> ErrorState(urls.error!!) { urls.reload() }
        map == null -> Loading()
        map.isEmpty() -> EmptyState(Icons.Filled.Link, "No links yet", "Tap + to attach a strategy website to a game. Coaches open it from their group page.")
        else -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          items(map.entries.toList(), key = { it.key }) { (game, url) ->
            OutlinedCard(Modifier.fillMaxWidth()) {
              Row(Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(names[game] ?: game, style = MaterialTheme.typography.titleMedium); Text(url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                IconButton(onClick = { editUrl = url; editing = game }) { Icon(Icons.Filled.Edit, "Edit ${names[game] ?: game} link") }
                IconButton(onClick = { runCatching { uri.openUri(url) } }) { Icon(Icons.Filled.Link, "Open link") }
              }
            }
          }
        }
      }
    }
  }

  if (adding) AlertDialog(
    onDismissRequest = { adding = false },
    title = { Text("Add New Game URL") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Game", style = MaterialTheme.typography.labelLarge)
        OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) { Text(newGame?.let { names[it] ?: it } ?: "Select Game", modifier = Modifier.weight(1f)); Icon(Icons.Filled.ArrowDropDown, null) }
        OutlinedTextField(newUrl, { newUrl = it }, label = { Text("URL") }, placeholder = { Text("Enter website URL...") }, singleLine = true, isError = newUrl.isNotBlank() && cleanUrl(newUrl) == null)
      }
    },
    confirmButton = { TextButton(enabled = newGame != null && cleanUrl(newUrl) != null, onClick = { val g = newGame!!; val u = cleanUrl(newUrl)!!; adding = false; act { vm.repo.saveGameUrl(g, u) } }) { Text("Done") } },
    dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } },
  )

  if (picking) {
    var choice by remember { mutableStateOf(newGame) }
    ModalBottomSheet(onDismissRequest = { picking = false }) {
      Text("Select Game", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
      games.data.orEmpty().forEach { (id, label) ->
        ListItem(headlineContent = { Text(label) }, trailingContent = { RadioButton(selected = choice == id, onClick = { choice = id }) }, modifier = Modifier.clickable { choice = id })
      }
      Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = { picking = false }, modifier = Modifier.weight(1f)) { Text("Cancel") }
        Button(enabled = choice != null, onClick = { newGame = choice; picking = false }, modifier = Modifier.weight(1f)) { Text("Select") }
      }
    }
  }

  editing?.let { game ->
    ModalBottomSheet(onDismissRequest = { editing = null }) {
      Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Edit Game URL", style = MaterialTheme.typography.titleMedium)
        Text("Game: ${names[game] ?: game}", style = MaterialTheme.typography.bodySmall)
        Text("Current URL: ${urls.data?.get(game).orEmpty()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(editUrl, { editUrl = it }, label = { Text("URL") }, singleLine = true, isError = cleanUrl(editUrl) == null, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          OutlinedButton(onClick = { editing = null; act { vm.repo.deleteGameUrl(game) } }, modifier = Modifier.weight(1f), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Icon(Icons.Filled.Delete, null); Spacer(Modifier.width(6.dp)); Text("Delete") }
          Button(enabled = cleanUrl(editUrl) != null, onClick = { val u = cleanUrl(editUrl)!!; editing = null; act { vm.repo.saveGameUrl(game, u) } }, modifier = Modifier.weight(1f)) { Text("Save") }
        }
      }
    }
  }
}
