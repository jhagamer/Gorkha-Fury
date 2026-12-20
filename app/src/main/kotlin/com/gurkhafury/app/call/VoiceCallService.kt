package com.gurkhafury.app.call

import android.animation.ValueAnimator
import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.*
import android.widget.*
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import com.gurkhafury.app.MainActivity
import com.gurkhafury.app.R
import com.gurkhafury.app.data.*
import io.livekit.android.LiveKit
import io.livekit.android.RoomOptions
import io.livekit.android.audio.AudioSwitchHandler
import io.livekit.android.e2ee.BaseKeyProvider
import io.livekit.android.e2ee.E2EEOptions
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import io.livekit.android.room.participant.Participant
import io.livekit.android.room.track.RemoteAudioTrack
import io.livekit.android.room.track.screencapture.ScreenCaptureParams
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** Someone in the call. [key] matches [CallUiState.activeSpeakers]; [avatar] is their profile picture path. */
data class CallPerson(val key: String, val name: String, val avatar: String?)

data class CallUiState(
  val roomId: String? = null, val title: String = "", val isConnected: Boolean = false,
  val isMuted: Boolean = false, val isDeafened: Boolean = false, val overlay: Boolean = false,
  val participants: List<CallPerson> = emptyList(), val activeSpeakers: Set<String> = emptySet(),
  val outputs: List<String> = emptyList(), val output: String = "", val error: String? = null,
  /** I am sharing my screen / someone else is (track id + their name). */
  val isSharing: Boolean = false, val screenSid: String? = null, val screenName: String = "",
) { val participantCount get() = participants.size }

/** Keeps the call alive behind games, and owns the floating bubble. */
class VoiceCallService : Service() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var room: Room? = null
  private var box: LinearLayout? = null
  private var head: ImageView? = null
  private var menu: LinearLayout? = null
  private var openMenu = false
  private var onLeft = true
  private var bubbleLp: WindowManager.LayoutParams? = null
  private var idleJob: Job? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      JOIN -> join(intent.getStringExtra("room") ?: return START_NOT_STICKY, intent.getStringExtra("title") ?: "Call")
      MUTE -> setMuted(!state.value.isMuted)
      DEAFEN -> toggleDeafen()
      OVERLAY -> if (box == null) showBubble() else hideBubble()
      OUTPUT -> selectOutput(intent.getStringExtra("device"))
      SHARE_START -> startShare(IntentCompat.getParcelableExtra(intent, "projection", Intent::class.java))
      SHARE_STOP -> stopShare()
      LEAVE -> leave()
    }
    return START_NOT_STICKY
  }

  private fun join(id: String, title: String) {
    if (room != null) return
    MutableState.value = CallUiState(roomId = id, title = title)
    getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("call", "Voice calls", NotificationManager.IMPORTANCE_LOW))
    ServiceCompat.startForeground(this, 7, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
    scope.launch {
      try {
        val rest = Rest(Api(SessionStore(applicationContext)))
        val j = rest.callFunction("generate-livekit-token", JSONObject().put("roomName", id))
        System.loadLibrary("lkjingle_peerconnection_so") // the key provider needs WebRTC loaded first
        val keys = BaseKeyProvider().apply { setSharedKey(j.getString("e2eeKey")) }
        val r = LiveKit.create(applicationContext, RoomOptions(e2eeOptions = E2EEOptions(keyProvider = keys)))
        room = r; liveRoom = r
        launch { r.events.collect { e -> if (e is RoomEvent.Disconnected) leave() else refresh() } }
        r.connect(j.getString("serverUrl"), j.getString("token"))
        r.localParticipant.setMicrophoneEnabled(true)
        MutableState.value = state.value.copy(isConnected = true); refresh(); refreshAudio()
        launch { runCatching { rest.rpc("call_join", JSONObject().put("p_chat", id)) } } // call log
        launch { while (isActive) { delay(1500); refreshAudio() } }
      } catch (e: CancellationException) { throw e }
      catch (e: Throwable) { MutableState.value = CallUiState(error = e.message ?: "Could not join the call"); stop() }
    }
  }

  private fun meta(p: Participant): Pair<String, String?> =
    runCatching { JSONObject(p.metadata ?: "{}").let { it.optString("id") to it.str("avatar") } }.getOrDefault("" to null)

  private fun refresh() {
    val r = room ?: return
    val others = r.remoteParticipants.values
    if (state.value.isDeafened) setRemoteVolume(0.0) // also covers people who join later
    fun person(p: Participant, label: String?): CallPerson { val (id, av) = meta(p); return CallPerson(id.ifEmpty { p.name ?: "Member" }, label ?: p.name ?: "Member", av) }
    val shared = others.firstNotNullOfOrNull { p -> (p.getTrackPublication(Track.Source.SCREEN_SHARE)?.track as? VideoTrack)?.let { p to it } }
    MutableState.value = state.value.copy(
      participants = listOf(person(r.localParticipant, "You")) + others.map { person(it, null) },
      activeSpeakers = r.activeSpeakers.map { meta(it).first.ifEmpty { it.name ?: "Member" } }.toSet(),
      isSharing = r.localParticipant.getTrackPublication(Track.Source.SCREEN_SHARE) != null,
      screenSid = shared?.second?.sid, screenName = shared?.first?.name ?: "",
    )
  }

  // ---------- speaker / earpiece / headset / bluetooth ----------
  private fun audio() = room?.audioHandler as? AudioSwitchHandler

  private fun refreshAudio() {
    val h = audio() ?: return
    val names = h.availableAudioDevices.map { it.name }
    val cur = h.selectedAudioDevice?.name.orEmpty()
    if (names != state.value.outputs || cur != state.value.output) { MutableState.value = state.value.copy(outputs = names, output = cur); update() }
  }

  /** A device name picks that output; null moves to the next one (used by the bubble). */
  private fun selectOutput(name: String?) {
    val h = audio() ?: return
    val devs = h.availableAudioDevices
    if (devs.isEmpty()) return
    val d = if (name != null) devs.firstOrNull { it.name == name } else devs[(devs.indexOfFirst { it.name == h.selectedAudioDevice?.name } + 1) % devs.size]
    if (d != null) { h.selectDevice(d); refreshAudio() }
  }

  private fun setRemoteVolume(v: Double) {
    room?.remoteParticipants?.values?.forEach { p -> p.audioTrackPublications.forEach { (_, t) -> (t as? RemoteAudioTrack)?.setVolume(v) } }
  }

  private fun setMuted(muted: Boolean) {
    val r = room ?: return
    scope.launch { r.localParticipant.setMicrophoneEnabled(!muted); MutableState.value = state.value.copy(isMuted = muted); update() }
  }

  // ---------- screen share ----------
  /** [data] is the result of MediaProjectionManager.createScreenCaptureIntent(); LiveKit runs its own mediaProjection foreground service. */
  private fun startShare(data: Intent?) {
    val r = room ?: return
    if (data == null) return
    scope.launch {
      try { r.localParticipant.setScreenShareEnabled(true, ScreenCaptureParams(data)); refresh() }
      catch (e: CancellationException) { throw e }
      catch (e: Throwable) { MutableState.value = state.value.copy(error = "Could not share your screen: ${e.message ?: "unknown error"}", isSharing = false) }
    }
  }

  private fun stopShare() {
    val r = room ?: return
    scope.launch { runCatching { r.localParticipant.setScreenShareEnabled(false) }; refresh() }
  }

  private fun toggleDeafen() {
    val on = !state.value.isDeafened
    MutableState.value = state.value.copy(isDeafened = on)
    setRemoteVolume(if (on) 0.0 else 1.0)
    setMuted(on)
  }

  private fun action(a: String) = PendingIntent.getService(this, a.hashCode(), Intent(this, VoiceCallService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
  private fun openApp() = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

  private fun notification(): Notification = NotificationCompat.Builder(this, "call")
    .setSmallIcon(R.drawable.ic_call).setContentTitle(state.value.title).setContentText(if (state.value.isMuted) "Muted" else "In call")
    .setOngoing(true).setContentIntent(PendingIntent.getActivity(this, 0, openApp(), PendingIntent.FLAG_IMMUTABLE))
    .addAction(0, if (state.value.isMuted) "Unmute" else "Mute", action(MUTE)).addAction(0, "Leave", action(LEAVE)).build()

  private fun update() {
    getSystemService(NotificationManager::class.java).notify(7, notification())
    paintBubble()
  }

  // ---------- floating bubble: AssistiveTouch style ----------
  // Small round button that snaps to a screen edge, fades to a ghost after 1.5 s untouched, and opens a row of icon buttons on tap.
  private fun ring() = when { state.value.isMuted || state.value.isDeafened -> 0xFFE5383B.toInt(); state.value.isConnected -> 0xFF2EB67D.toInt(); else -> 0xFF8A8FA3.toInt() }

  /** Any touch brings the bubble back to full strength; 1.5 s later it fades. An open menu closes itself after 4 s. */
  private fun wake() {
    val b = box ?: return
    idleJob?.cancel()
    b.animate().cancel(); b.animate().alpha(1f).setDuration(120).start()
    idleJob = scope.launch {
      if (openMenu) { delay(4000); collapse() }
      delay(IDLE_MS)
      if (!openMenu) b.animate().alpha(IDLE_ALPHA).setDuration(500).start()
    }
  }

  private fun collapse() { if (!openMenu) return; openMenu = false; arrange(); paintBubble(); box?.post { snap() } }

  private fun paintBubble() {
    val h = head ?: return
    h.background = Overlay.circle(0xE6141A2C.toInt(), ring(), Overlay.dp(this, 2))
    val m = menu ?: return
    m.removeAllViews()
    val s = state.value
    val soft = 0x33FFFFFF
    fun tap(f: () -> Unit): () -> Unit = { wake(); f() }
    m.addView(Overlay.iconButton(this, if (s.isMuted) R.drawable.ic_mic_off else R.drawable.ic_mic, if (s.isMuted) 0xFFE5383B.toInt() else soft, sizeDp = 38, onClick = tap { setMuted(!state.value.isMuted) }))
    m.addView(Overlay.iconButton(this, R.drawable.ic_headset, if (s.isDeafened) 0xFFE5383B.toInt() else soft, sizeDp = 38, onClick = tap { toggleDeafen() }))
    if (s.outputs.size > 1) m.addView(Overlay.iconButton(this, R.drawable.ic_volume_up, if (s.output.contains("Speaker", true)) 0xFF3D8BFF.toInt() else soft, sizeDp = 38, onClick = tap { selectOutput(null) }))
    m.addView(Overlay.iconButton(this, R.drawable.ic_open_app, soft, sizeDp = 38, onClick = tap { startActivity(openApp()) }))
    m.addView(Overlay.iconButton(this, R.drawable.ic_call_end, 0xFFE5383B.toInt(), sizeDp = 38, onClick = { leave() }))
  }

  private fun arrange() {
    val b = box ?: return; val m = menu ?: return; val h = head ?: return
    b.removeAllViews()
    val size = Overlay.dp(this, HEAD_DP)
    m.visibility = if (openMenu) View.VISIBLE else View.GONE
    if (onLeft) { b.addView(h, size, size); b.addView(m) } else { b.addView(m); b.addView(h, size, size) }
  }

  /** Glides to the nearest side edge and stays on screen. */
  private fun snap(animated: Boolean = true) {
    val b = box ?: return; val lp = bubbleLp ?: return
    val dm = resources.displayMetrics
    val target = if (onLeft) 0 else (dm.widthPixels - b.width).coerceAtLeast(0)
    lp.y = lp.y.coerceIn(0, (dm.heightPixels - b.height - Overlay.dp(this, 48)).coerceAtLeast(0))
    lastLeft = onLeft; lastY = lp.y
    val wm = getSystemService(WindowManager::class.java)
    if (!animated || b.width == 0) { lp.x = target; runCatching { wm.updateViewLayout(b, lp) }; return }
    ValueAnimator.ofInt(lp.x, target).apply {
      duration = 180
      addUpdateListener { lp.x = it.animatedValue as Int; runCatching { wm.updateViewLayout(b, lp) } }
      start()
    }
  }

  private fun showBubble() {
    if (!Settings.canDrawOverlays(this)) return
    val wm = getSystemService(WindowManager::class.java)
    val b = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    val hd = ImageView(this).apply { setImageResource(R.drawable.ic_call); setColorFilter(Color.WHITE); val p = Overlay.dp(this@VoiceCallService, 11); setPadding(p, p, p, p) }
    val mn = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = Overlay.card(this@VoiceCallService, color = 0xE6141A2C.toInt(), radiusDp = 24); val p = Overlay.dp(this@VoiceCallService, 3); setPadding(p, p, p, p) }
    box = b; head = hd; menu = mn; openMenu = false; onLeft = lastLeft
    arrange(); paintBubble()
    val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
    val lp = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT).apply {
      gravity = Gravity.TOP or Gravity.START; y = lastY; x = if (lastLeft) 0 else resources.displayMetrics.widthPixels
    }
    bubbleLp = lp
    // a tap outside the open menu (back into the game) folds it away
    b.setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_OUTSIDE && openMenu) { collapse(); wake() }; false }
    var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
    hd.setOnTouchListener { _, e ->
      when (e.action) {
        MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false; wake() }
        MotionEvent.ACTION_MOVE -> {
          if (kotlin.math.hypot(e.rawX - sx, e.rawY - sy) > 12) moved = true
          if (moved) { lp.x = ox + (e.rawX - sx).toInt(); lp.y = oy + (e.rawY - sy).toInt(); runCatching { wm.updateViewLayout(b, lp) }; wake() }
        }
        MotionEvent.ACTION_UP -> {
          onLeft = e.rawX < resources.displayMetrics.widthPixels / 2
          if (!moved) { openMenu = !openMenu; arrange(); paintBubble() }
          b.post { snap() }
          wake()
        }
      }
      true
    }
    wm.addView(b, lp)
    b.post { snap(animated = false) }
    wake()
    MutableState.value = state.value.copy(overlay = true)
  }

  private fun hideBubble() {
    idleJob?.cancel(); idleJob = null
    box?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
    box = null; head = null; menu = null
    MutableState.value = state.value.copy(overlay = false)
  }

  private fun leave() {
    val id = state.value.roomId
    if (id != null) CoroutineScope(Dispatchers.IO).launch { runCatching { Rest(Api(SessionStore(applicationContext))).rpc("call_leave", JSONObject().put("p_chat", id)) } }
    liveRoom = null
    MutableState.value = CallUiState(); stop()
  }
  private fun stop() { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE); stopSelf() }

  override fun onDestroy() {
    scope.cancel(); hideBubble(); liveRoom = null; room?.disconnect(); room?.release(); room = null
    super.onDestroy()
  }

  companion object {
    const val JOIN = "join"; const val MUTE = "mute"; const val DEAFEN = "deafen"; const val OVERLAY = "overlay"; const val LEAVE = "leave"; const val OUTPUT = "output"
    const val SHARE_START = "share_start"; const val SHARE_STOP = "share_stop"
    private const val HEAD_DP = 44; private const val IDLE_MS = 1500L; private const val IDLE_ALPHA = 0.35f
    /** Where the bubble was last left, so it comes back to the same spot. */
    @Volatile private var lastLeft = false
    @Volatile private var lastY = 300
    /** The connected room, so the call screen can attach a video renderer to a shared screen. */
    @Volatile var liveRoom: Room? = null
    fun screenTrack(sid: String?): VideoTrack? {
      val r = liveRoom ?: return null
      return r.remoteParticipants.values.firstNotNullOfOrNull { p -> (p.getTrackPublication(Track.Source.SCREEN_SHARE)?.track as? VideoTrack)?.takeIf { it.sid == sid } }
    }
    private val MutableState = MutableStateFlow(CallUiState())
    val state = MutableState.asStateFlow()
    fun send(ctx: Context, action: String, room: String? = null, title: String? = null, device: String? = null, projection: Intent? = null) {
      val i = Intent(ctx, VoiceCallService::class.java).setAction(action).putExtra("room", room).putExtra("title", title).putExtra("device", device).putExtra("projection", projection)
      if (action == JOIN) ctx.startForegroundService(i) else ctx.startService(i)
    }
  }
}
