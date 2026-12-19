package com.gurkhafury.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.gurkhafury.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Self-update from GitHub Releases. Publish a release (tag like v1.0.3) with the signed APK attached;
 * the app finds it, downloads it and opens Android's installer.
 */
object Updater {
  const val REPO = "jhagamer/Gorkha-Fury"
  class Release(val version: String, val notes: String, val apkUrl: String, val size: Long)

  var available by mutableStateOf<Release?>(null); private set
  var checking by mutableStateOf(false); private set
  var progress by mutableStateOf<Float?>(null); private set
  /** Last result worth showing in Settings, e.g. "You are up to date". */
  var message by mutableStateOf<String?>(null); private set

  private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
  private fun nums(v: String) = Regex("\\d+").findAll(v).map { it.value.toIntOrNull() ?: 0 }.toList()
  private fun newer(remote: String, local: String): Boolean {
    val a = nums(remote); val b = nums(local)
    for (i in 0 until maxOf(a.size, b.size)) { val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }; if (x != y) return x > y }
    return false
  }

  /** Looks at most once every 6 hours when [manual] is false. */
  suspend fun check(ctx: Context, manual: Boolean) {
    if (checking) return
    val prefs = ctx.applicationContext.getSharedPreferences("updater", Context.MODE_PRIVATE)
    if (!manual && System.currentTimeMillis() - prefs.getLong("last", 0L) < 6 * 3600_000L) return
    checking = true
    try {
      val r = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("https://api.github.com/repos/$REPO/releases/latest").header("Accept", "application/vnd.github+json").header("User-Agent", "GurkhaFury-App").build()
        http.newCall(req).execute().use { res ->
          if (res.code == 404) return@use null
          if (!res.isSuccessful) throw java.io.IOException("GitHub answered ${res.code}")
          JSONObject(res.body?.string().orEmpty())
        }
      }
      prefs.edit().putLong("last", System.currentTimeMillis()).apply()
      if (r == null) { if (manual) message = "No release has been published yet."; return }
      val tag = r.optString("tag_name")
      val assets = r.optJSONArray("assets")
      var apk: JSONObject? = null
      if (assets != null) for (i in 0 until assets.length()) { val a = assets.getJSONObject(i); if (a.optString("name").endsWith(".apk")) { apk = a; break } }
      if (apk == null) { if (manual) message = "Release $tag has no APK attached."; return }
      if (newer(tag, BuildConfig.VERSION_NAME)) {
        if (!manual && prefs.getString("skipped", "") == tag) return
        available = Release(tag.removePrefix("v"), r.optString("body"), apk.getString("browser_download_url"), apk.optLong("size"))
        message = "Version ${tag.removePrefix("v")} is available."
      } else if (manual) message = "You are up to date."
    } catch (e: Exception) { if (manual) message = "Could not check for updates. Check your connection." }
    finally { checking = false }
  }

  fun later(ctx: Context) {
    available?.let { ctx.applicationContext.getSharedPreferences("updater", Context.MODE_PRIVATE).edit().putString("skipped", "v" + it.version).apply() }
    available = null
  }

  suspend fun downloadAndInstall(ctx: Context) {
    val rel = available ?: return
    if (progress != null) return
    val app = ctx.applicationContext
    if (!app.packageManager.canRequestPackageInstalls()) {
      message = "Allow installs from Gurkha Fury, then tap Update again."
      app.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      return
    }
    progress = 0f
    try {
      val file = withContext(Dispatchers.IO) {
        val dir = File(app.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, "GurkhaFury-${rel.version}.apk")
        http.newCall(Request.Builder().url(rel.apkUrl).header("User-Agent", "GurkhaFury-App").build()).execute().use { res ->
          if (!res.isSuccessful) throw java.io.IOException("Download failed (${res.code})")
          val body = res.body ?: throw java.io.IOException("Empty download")
          val total = body.contentLength().takeIf { it > 0 } ?: rel.size
          var done = 0L
          body.byteStream().use { input -> out.outputStream().use { o ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; o.write(buf, 0, n); done += n; if (total > 0) progress = (done.toFloat() / total).coerceIn(0f, 1f) }
          } }
          if (total > 0 && out.length() != total) throw java.io.IOException("Download incomplete")
        }
        out
      }
      if (!sameSigner(app, file)) { message = "This update is signed with a different key, so Android would refuse it. Uninstall once and install the new APK by hand."; file.delete(); return }
      val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", file)
      app.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) { message = "Update failed: ${e.message ?: "try again"}" }
    finally { progress = null }
  }

  private fun sameSigner(ctx: Context, f: File): Boolean {
    if (Build.VERSION.SDK_INT < 28) return true
    return runCatching {
      val pm = ctx.packageManager
      val mine = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
      val theirs = pm.getPackageArchiveInfo(f.path, PackageManager.GET_SIGNING_CERTIFICATES)?.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
      mine == null || theirs == null || mine == theirs
    }.getOrDefault(true)
  }
}
