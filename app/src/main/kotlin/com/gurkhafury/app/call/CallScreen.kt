package com.gurkhafury.app.call

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gurkhafury.app.AppViewModel
import com.gurkhafury.app.ui.Navigator
import com.gurkhafury.app.ui.common.guarded
import com.gurkhafury.app.ui.common.rememberAsync
import com.gurkhafury.app.ui.theme.nestedRadius
import com.gurkhafury.app.ui.theme.pressScale
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.track.VideoTrack
import com.gurkhafury.app.ui.common.Avatar
import com.gurkhafury.app.ui.common.GfTopBar
import kotlinx.coroutines.delay

private val Speaking = Color(0xFF4ADE80)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CallScreen(vm: AppViewModel, nav: Navigator, roomId: String, title: String) {
  val ctx = LocalContext.current
  val s by VoiceCallService.state.collectAsState()
  var denied by remember { mutableStateOf(false) }
  var picking by remember { mutableStateOf(false) }
  var more by remember { mutableStateOf(false) }
  var adding by remember { mutableStateOf(false) }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val projection = remember { ctx.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager }
  val shareLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
    val data = r.data
    if (r.resultCode == Activity.RESULT_OK && data != null) VoiceCallService.send(ctx, VoiceCallService.SHARE_START, projection = data)
  }
  val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
    if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) VoiceCallService.send(ctx, VoiceCallService.JOIN, roomId, title) else denied = true
  }
  fun join() = permissions.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(Manifest.permission.RECORD_AUDIO))
  val here = s.roomId == roomId
  LaunchedEffect(com.gurkhafury.app.push.PendingCall.call) {
    if (com.gurkhafury.app.push.PendingCall.call?.first == roomId) { com.gurkhafury.app.push.PendingCall.call = null; if (s.roomId == null) join() }
  }

  // call timer
  var secs by remember { mutableIntStateOf(0) }
  val live = here && s.isConnected
  LaunchedEffect(live) { secs = 0; while (live) { delay(1000); secs++ } }
  val clock = "%02d:%02d".format(secs / 60, secs % 60)
  val subtitle = when { live -> "$clock · ${s.participantCount} in call"; here -> "Connecting…"; else -> "Voice call" }

  val stage = if (here) VoiceCallService.screenTrack(s.screenSid) else null

  Scaffold(topBar = { GfTopBar(title, subtitle, onBack = { nav.pop() }) }, snackbarHost = { SnackbarHost(snack) }) { pad ->
    Column(Modifier.padding(pad).fillMaxSize()) {
      Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        when {
          here && s.isConnected && stage != null -> Column(Modifier.fillMaxSize()) {
            // someone is sharing: their screen takes the stage, people go to a strip underneath
            key(stage.sid) { ScreenStage(stage, s.screenName, Modifier.weight(1f).fillMaxWidth()) }
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              items(s.participants, key = { it.key }) { p -> MiniTile(p, p.key in s.activeSpeakers) }
            }
          }
          here && s.isConnected -> LazyVerticalGrid(GridCells.Adaptive(130.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
            itemsIndexed(s.participants) { _, p -> Tile(p, p.key in s.activeSpeakers, p.name == "You" && s.isMuted) }
          }
          here -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CircularProgressIndicator()
            Text("Connecting to $title", color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          s.roomId != null -> Text("You are already in another call: ${s.title}", textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp))
          else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(32.dp)) {
            Avatar(null, title, 112.dp)
            Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text("Voice call · end-to-end encrypted", color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }
      s.error?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) }
      if (denied) Text("Allow the microphone in phone Settings to join.", color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
      if (here && s.isSharing) Surface(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).align(Alignment.CenterHorizontally), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Filled.ScreenShare, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
          Spacer(Modifier.width(6.dp))
          Text("You are sharing your screen", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
          TextButton(onClick = { VoiceCallService.send(ctx, VoiceCallService.SHARE_STOP) }) { Text("Stop") }
        }
      }

      Surface(Modifier.fillMaxWidth().navigationBarsPadding(), shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp), contentAlignment = Alignment.Center) {
          if (s.roomId == null) Button(onClick = { join() }, modifier = Modifier.fillMaxWidth().height(56.dp)) { Icon(Icons.Filled.Call, null); Spacer(Modifier.width(8.dp)); Text("Join call") }
          else if (here) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Top) {
            Control(if (s.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic, if (s.isMuted) "Unmute" else "Mute", active = s.isMuted, enabled = s.isConnected) { VoiceCallService.send(ctx, VoiceCallService.MUTE) }
            Control(if (s.isSharing) Icons.Filled.StopScreenShare else Icons.Filled.ScreenShare, if (s.isSharing) "Stop" else "Share", active = s.isSharing, enabled = s.isConnected) {
              if (s.isSharing) VoiceCallService.send(ctx, VoiceCallService.SHARE_STOP) else shareLauncher.launch(projection.createScreenCaptureIntent())
            }
            Control(Icons.Filled.PersonAdd, "Add", enabled = s.isConnected) { adding = true }
            Control(Icons.Filled.MoreHoriz, "More", active = s.isDeafened || s.overlay) { more = true }
            Control(Icons.Filled.CallEnd, "Leave", danger = true) { VoiceCallService.send(ctx, VoiceCallService.LEAVE) }
          }
        }
      }
    }
  }

  if (picking) ModalBottomSheet(onDismissRequest = { picking = false }) {
    Text("Audio output", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
    s.outputs.forEach { name ->
      ListItem(
        leadingContent = { Icon(outputIcon(name), null) }, headlineContent = { Text(name) },
        trailingContent = { if (name == s.output) Icon(Icons.Filled.Check, "Selected", tint = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.clickable { picking = false; VoiceCallService.send(ctx, VoiceCallService.OUTPUT, device = name) },
      )
    }
    Spacer(Modifier.height(24.dp))
  }

  if (more) ModalBottomSheet(onDismissRequest = { more = false }) {
    ListItem(
      leadingContent = { Icon(if (s.isDeafened) Icons.Filled.HeadsetOff else Icons.Filled.Headset, null) },
      headlineContent = { Text(if (s.isDeafened) "Undeafen" else "Deafen") }, supportingContent = { Text("Mutes the call for you and your microphone") },
      modifier = Modifier.pressScale { more = false; VoiceCallService.send(ctx, VoiceCallService.DEAFEN) },
    )
    if (s.outputs.isNotEmpty()) ListItem(
      leadingContent = { Icon(outputIcon(s.output), null) }, headlineContent = { Text("Audio output") }, supportingContent = { Text(s.output) },
      modifier = Modifier.pressScale { more = false; picking = true },
    )
    ListItem(
      leadingContent = { Icon(Icons.Filled.PictureInPictureAlt, null) }, headlineContent = { Text(if (s.overlay) "Hide floating bubble" else "Floating bubble") }, supportingContent = { Text("Keep call controls over your game") },
      modifier = Modifier.pressScale {
        more = false
        if (Settings.canDrawOverlays(ctx)) VoiceCallService.send(ctx, VoiceCallService.OVERLAY)
        else ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
      },
    )
    Spacer(Modifier.height(24.dp))
  }

  if (adding) AddPeopleSheet(vm, inCall = s.participants.map { it.key }.toSet(), onDismiss = { adding = false }) { ids ->
    adding = false
    guarded(scope, snack) { val n = vm.repo.callInvite(roomId, ids); snack.showSnackbar(if (n > 0) "Calling $n ${if (n == 1) "person" else "people"}" else "Nobody could be added") }
  }
}

private fun outputIcon(name: String): ImageVector = when {
  name.contains("Speaker", true) -> Icons.AutoMirrored.Filled.VolumeUp
  name.contains("Bluetooth", true) -> Icons.Filled.Bluetooth
  name.contains("Wired", true) || name.contains("Head", true) -> Icons.Filled.Headset
  else -> Icons.Filled.PhoneInTalk
}

/** One person in the call: avatar with a green ring while they speak (alpha only, no layout change), and a mic-off badge when muted. */
@Composable
private fun Tile(person: CallPerson, speaking: Boolean, muted: Boolean) {
  val name = person.name
  val ring by animateFloatAsState(if (speaking) 1f else 0f, tween(150), label = "ring")
  Column(Modifier.padding(8.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    Box(contentAlignment = Alignment.BottomEnd) {
      Box(Modifier.size(100.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = ring }.border(4.dp, Speaking, CircleShape))
        Avatar(person.avatar, name, 86.dp)
      }
      if (muted) Icon(Icons.Filled.MicOff, "Muted", Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error).padding(4.dp), tint = MaterialTheme.colorScheme.onError)
    }
    Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
    Text("Speaking", style = MaterialTheme.typography.labelSmall, color = Speaking, modifier = Modifier.alpha(ring))
  }
}

/** Small avatar for the strip under a shared screen. */
@Composable
private fun MiniTile(person: CallPerson, speaking: Boolean) {
  val ring by animateFloatAsState(if (speaking) 1f else 0f, tween(150), label = "miniRing")
  Box(Modifier.size(60.dp), contentAlignment = Alignment.Center) {
    Box(Modifier.matchParentSize().graphicsLayer { alpha = ring }.border(3.dp, Speaking, CircleShape))
    Avatar(person.avatar, person.name, 50.dp)
  }
}

/** Someone's shared screen. The renderer is released when the track goes away; 20dp outer radius, 8dp inset. */
@Composable
private fun ScreenStage(track: VideoTrack, owner: String, modifier: Modifier) {
  val room = VoiceCallService.liveRoom
  Box(modifier.padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF0E1116))) {
    if (room != null) AndroidView(
      factory = { c -> TextureViewRenderer(c).also { room.initVideoRenderer(it); track.addRenderer(it) } },
      onRelease = { track.removeRenderer(it) },
      modifier = Modifier.fillMaxSize().padding(8.dp).clip(RoundedCornerShape(nestedRadius(20.dp, 8.dp))),
    )
    Surface(Modifier.align(Alignment.TopStart).padding(12.dp), shape = RoundedCornerShape(12.dp), color = Color(0xB3141A2C)) {
      Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.ScreenShare, null, Modifier.size(14.dp), tint = Color.White)
        Spacer(Modifier.width(6.dp))
        Text("$owner is sharing", style = MaterialTheme.typography.labelMedium, color = Color.White)
      }
    }
  }
}

/** People you can ring into the call. Only people you are allowed to see are listed; the server checks again. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddPeopleSheet(vm: AppViewModel, inCall: Set<String>, onDismiss: () -> Unit, onInvite: (List<String>) -> Unit) {
  val people = rememberAsync(vm) { vm.repo.people() }
  var picked by remember { mutableStateOf(setOf<String>()) }
  var query by remember { mutableStateOf("") }
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Text("Add people to the call", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
    OutlinedTextField(
      value = query, onValueChange = { query = it }, singleLine = true, placeholder = { Text("Search") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
      shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    )
    val list = people.data?.filter { it.id !in inCall && (query.isBlank() || it.name.contains(query, true) || (it.username ?: "").contains(query, true)) }
    when {
      list == null -> Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
      list.isEmpty() -> Text("Nobody to add", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
      else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
        items(list, key = { it.id }) { p ->
          ListItem(
            leadingContent = { Avatar(p.avatar, p.name, 40.dp) }, headlineContent = { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            supportingContent = { Text((p.role ?: "").replaceFirstChar { it.uppercase() }) }, trailingContent = { Checkbox(p.id in picked, null) },
            modifier = Modifier.clickable { picked = if (p.id in picked) picked - p.id else picked + p.id },
          )
        }
      }
    }
    Button(onClick = { onInvite(picked.toList()) }, enabled = picked.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp)) { Icon(Icons.Filled.PersonAdd, null); Spacer(Modifier.width(8.dp)); Text("Call ${picked.size}") }
  }
}

@Composable
private fun Control(icon: ImageVector, label: String, active: Boolean = false, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
  val cs = MaterialTheme.colorScheme
  val bg = when { danger -> cs.error; active -> cs.primary; else -> cs.surfaceContainerHighest }
  val fg = when { danger -> cs.onError; active -> cs.onPrimary; else -> cs.onSurface }
  Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(62.dp).alpha(if (enabled) 1f else 0.38f)) {
    // press feedback token (premium-ui-motion): scale 0.97 + opacity 0.92 (opacity only with reduced motion)
    Box(Modifier.size(if (danger) 56.dp else 52.dp).then(if (enabled) Modifier.pressScale(onClick) else Modifier).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) { Icon(icon, label, tint = fg) }
    Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
  }
}
