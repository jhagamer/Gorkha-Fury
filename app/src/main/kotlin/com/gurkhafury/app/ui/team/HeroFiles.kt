package com.gurkhafury.app.ui.team

import android.content.Context
import android.content.Intent
import android.util.Xml
import androidx.core.content.FileProvider
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream

/** CSV / XLSX reading and the blueprint export for the manager's Hero / Gun / Essential list. */
object HeroFiles {
  const val HEADER = "SN,Hero/Gun"
  private const val SAMPLE = "Example hero or gun (replace me)"

  private fun cell(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

  /** The file players' options must follow: the current list, or one sample row when the list is empty. */
  fun blueprint(current: List<String>): String =
    (listOf(HEADER) + (current.ifEmpty { listOf(SAMPLE) }).mapIndexed { i, n -> "${i + 1},${cell(n)}" }).joinToString("\r\n") + "\r\n"

  fun shareBlueprint(ctx: Context, csv: String, label: String = "hero_gun_list") {
    val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
    val f = File(dir, label.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_') + ".csv").apply { writeText("\uFEFF" + csv) }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
    val send = Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, "Hero / Gun list").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Save or share the blueprint").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }

  fun parseCsv(text: String): List<List<String>> {
    val src = text.removePrefix("\uFEFF")
    val rows = mutableListOf<List<String>>(); var row = mutableListOf<String>(); val cur = StringBuilder(); var quoted = false; var i = 0
    fun endCell() { row.add(cur.toString()); cur.clear() }
    fun endRow() { endCell(); if (row.any { it.isNotBlank() }) rows.add(row); row = mutableListOf() }
    while (i < src.length) {
      val c = src[i]
      when {
        quoted && c == '"' && i + 1 < src.length && src[i + 1] == '"' -> { cur.append('"'); i++ }
        c == '"' -> quoted = !quoted
        !quoted && c == ',' -> endCell()
        !quoted && c == '\n' -> endRow()
        !quoted && c == '\r' -> {}
        else -> cur.append(c)
      }
      i++
    }
    if (cur.isNotEmpty() || row.isNotEmpty()) endRow()
    return rows
  }

  fun parseXlsx(bytes: ByteArray): List<List<String>> {
    val shared = mutableListOf<String>(); var sheet: ByteArray? = null; var sheetName = ""
    ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
      var e = z.nextEntry
      while (e != null) {
        if (e.name == "xl/sharedStrings.xml") shared.addAll(sharedStrings(z.readBytes()))
        else if (Regex("xl/worksheets/sheet\\d+\\.xml").matches(e.name) && (sheet == null || e.name < sheetName)) { sheet = z.readBytes(); sheetName = e.name }
        e = z.nextEntry
      }
    }
    return sheetRows(sheet ?: throw IllegalArgumentException("Could not read this .xlsx file."), shared)
  }

  private fun sharedStrings(b: ByteArray): List<String> {
    val p = Xml.newPullParser(); p.setInput(ByteArrayInputStream(b), null)
    val out = mutableListOf<String>(); val sb = StringBuilder(); var inT = false
    var ev = p.eventType
    while (ev != XmlPullParser.END_DOCUMENT) {
      when (ev) {
        XmlPullParser.START_TAG -> if (p.name == "si") sb.clear() else if (p.name == "t") inT = true
        XmlPullParser.TEXT -> if (inT) sb.append(p.text)
        XmlPullParser.END_TAG -> if (p.name == "t") inT = false else if (p.name == "si") out.add(sb.toString())
      }
      ev = p.next()
    }
    return out
  }

  private fun colIndex(ref: String?): Int { var n = 0; for (c in ref.orEmpty()) { if (c in 'A'..'Z') n = n * 26 + (c - 'A' + 1) else break }; return (n - 1).coerceAtLeast(0) }

  private fun sheetRows(b: ByteArray, shared: List<String>): List<List<String>> {
    val p = Xml.newPullParser(); p.setInput(ByteArrayInputStream(b), null)
    val rows = mutableListOf<MutableList<String>>(); var row: MutableList<String>? = null
    var col = 0; var type = ""; val v = StringBuilder(); var inV = false; var inT = false
    var ev = p.eventType
    while (ev != XmlPullParser.END_DOCUMENT) {
      when (ev) {
        XmlPullParser.START_TAG -> when (p.name) {
          "row" -> { row = mutableListOf(); rows.add(row) }
          "c" -> { type = p.getAttributeValue(null, "t") ?: ""; col = colIndex(p.getAttributeValue(null, "r")); v.clear() }
          "v" -> inV = true
          "t" -> inT = true
        }
        XmlPullParser.TEXT -> if (inV || inT) v.append(p.text)
        XmlPullParser.END_TAG -> when (p.name) {
          "v" -> inV = false
          "t" -> inT = false
          "c" -> {
            val text = if (type == "s") shared.getOrNull(v.toString().trim().toIntOrNull() ?: -1).orEmpty() else v.toString()
            row?.let { r -> while (r.size < col) r.add(""); r.add(text) }
          }
        }
      }
      ev = p.next()
    }
    return rows
  }

  /** Checks the header against the blueprint and returns the option names. Throws a message the manager can act on. */
  fun toOptions(rows: List<List<String>>): List<String> {
    val head = rows.firstOrNull()?.map { it.trim().lowercase().replace(" ", "") }
    if (head == null || head.size < 2 || head[0] != "sn" || !(head[1].startsWith("hero") || head[1].contains("gun")))
      throw IllegalArgumentException("This file does not match the blueprint. The first row must be: SN, Hero/Gun. Export the blueprint again and fill that file.")
    val out = LinkedHashSet<String>()
    rows.drop(1).forEachIndexed { i, r ->
      val name = r.getOrNull(1)?.trim().orEmpty()
      if (name.isEmpty() || name == SAMPLE) return@forEachIndexed
      if (name.length > 40) throw IllegalArgumentException("Row ${i + 2}: a name can have at most 40 characters.")
      out.add(name)
    }
    if (out.isEmpty()) throw IllegalArgumentException("No hero or gun names found under the header.")
    if (out.size > 300) throw IllegalArgumentException("Too many options (${out.size}). The limit is 300.")
    return out.toList()
  }
}
