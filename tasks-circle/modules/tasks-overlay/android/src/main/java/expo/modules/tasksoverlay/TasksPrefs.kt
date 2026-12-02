package expo.modules.tasksoverlay

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class Task(val id: String, val text: String, val date: String, val urgent: Boolean = false, val time: String = "")

/** The to-do list (kept on the phone), the on/off choice and the circle's position. */
object TasksPrefs {
  private const val NAME = "tasks_prefs"

  private fun sp(c: Context): SharedPreferences =
    c.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

  fun tasksJson(c: Context): String = sp(c).getString("tasks", "[]") ?: "[]"

  private fun readArray(c: Context): JSONArray =
    try { JSONArray(tasksJson(c)) } catch (e: Exception) { JSONArray() }

  fun tasks(c: Context): List<Task> {
    val arr = readArray(c)
    val out = ArrayList<Task>()
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      out.add(Task(o.optString("id"), o.optString("text"), o.optString("date"), o.optBoolean("urgent", false), o.optString("time")))
    }
    // 0 = urgent (and ready), 1 = its day has come, 2 = the rest; inside a group the order is the user's own
    val today = dateOffset(0)
    val now = nowTime()
    return out.sortedBy { rank(it, today, now) }   // sortedBy is stable
  }

  /** The current time of day as HH:mm. */
  fun nowTime(): String = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date())

  /**
   * Has this task's moment come? A task with a date waits for that day; a task with a time waits for that time
   * (on its date, or today when it has no date). Once it has started it shows in the popup.
   */
  fun started(t: Task, today: String, now: String): Boolean {
    if (t.date.isNotEmpty() && t.date != today) return t.date < today   // past date: shown; future date: waits
    return t.time.isEmpty() || t.time <= now
  }

  fun rank(t: Task, today: String, now: String = nowTime()): Int {
    val ready = started(t, today, now)
    if (t.urgent && ready) return 0
    if (t.date.isNotEmpty() && ready) return 1
    return 2
  }

  /** "Today · 14:30", "Tomorrow", "09:00" ... or "" when the task has neither date nor time. */
  fun whenLabel(t: Task): String {
    val p = ArrayList<String>()
    if (t.date.isNotEmpty()) p.add(dateLabel(t.date))
    if (t.time.isNotEmpty()) p.add(t.time)
    return p.joinToString(" · ")
  }

  // ---- dates (day only, no time) ----
  private fun fmt() = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)

  /** The date `days` days from today as yyyy-MM-dd (0 = today). */
  fun dateOffset(days: Int): String {
    val cal = java.util.Calendar.getInstance()
    cal.add(java.util.Calendar.DAY_OF_YEAR, days)
    return fmt().format(cal.time)
  }

  /** The last date that can be picked: 3 months from today (Calendar clamps e.g. 31 Nov to the month's end). */
  fun maxDate(): String {
    val cal = java.util.Calendar.getInstance()
    cal.add(java.util.Calendar.MONTH, 3)
    return fmt().format(cal.time)
  }

  /** How many days from today (negative = in the past), or null if the date can't be read. */
  fun dayDiff(date: String): Int? {
    return try {
      val d = fmt().parse(date) ?: return null
      val t = fmt().parse(fmt().format(java.util.Date())) ?: return null
      Math.round((d.time - t.time) / 86400000.0).toInt()
    } catch (e: Exception) {
      null
    }
  }

  /** "Today", "Tomorrow", "Yesterday" or e.g. "3 Nov". */
  fun dateLabel(date: String): String {
    if (date.isEmpty()) return ""
    val n = dayDiff(date) ?: return date
    return when (n) {
      0 -> "Today"
      1 -> "Tomorrow"
      -1 -> "Yesterday"
      else -> try {
        java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(fmt().parse(date)!!)
      } catch (e: Exception) {
        date
      }
    }
  }

  /** New tasks go to the end of the list. */
  @Synchronized
  fun addTask(c: Context, text: String, date: String, urgent: Boolean = false, time: String = "") {
    val arr = readArray(c)
    val now = System.currentTimeMillis()
    arr.put(
      JSONObject()
        .put("id", now.toString() + "-" + (Math.random() * 100000).toInt())
        .put("text", text)
        .put("date", date)
        .put("urgent", urgent)
        .put("time", time)
        .put("ts", now)
    )
    sp(c).edit().putString("tasks", arr.toString()).commit()
  }

  @Synchronized
  fun deleteTask(c: Context, id: String) {
    val old = readArray(c)
    val out = JSONArray()
    for (i in 0 until old.length()) {
      val o = old.optJSONObject(i) ?: continue
      if (o.optString("id") != id) out.put(o)
    }
    sp(c).edit().putString("tasks", out.toString()).commit()
  }

  /** Swaps the positions of two tasks in the list. */
  @Synchronized
  fun swapTasks(c: Context, idA: String, idB: String) {
    val arr = readArray(c)
    var ia = -1
    var ib = -1
    for (i in 0 until arr.length()) {
      val id = arr.optJSONObject(i)?.optString("id")
      if (id == idA) ia = i else if (id == idB) ib = i
    }
    if (ia < 0 || ib < 0 || ia == ib) return
    val a = arr.get(ia)
    val b = arr.get(ib)
    arr.put(ia, b)
    arr.put(ib, a)
    sp(c).edit().putString("tasks", arr.toString()).commit()
  }

  @Synchronized
  fun clearTasks(c: Context) {
    sp(c).edit().putString("tasks", "[]").commit()
  }

  // ---- the text shown in the strip at the top of the popup ----
  fun noteText(c: Context): String = sp(c).getString("note", "Saved on this phone") ?: "Saved on this phone"
  fun setNoteText(c: Context, text: String) {
    sp(c).edit().putString("note", text.take(40)).apply()
  }

  fun enabled(c: Context): Boolean = sp(c).getBoolean("enabled", false)
  fun setEnabled(c: Context, on: Boolean) {
    sp(c).edit().putBoolean("enabled", on).apply()
  }

  fun posX(c: Context, def: Int): Int = sp(c).getInt("x", def)
  fun posY(c: Context, def: Int): Int = sp(c).getInt("y", def)
  fun savePos(c: Context, x: Int, y: Int) {
    sp(c).edit().putInt("x", x).putInt("y", y).apply()
  }
}
