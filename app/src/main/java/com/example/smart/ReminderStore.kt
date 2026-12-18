package com.example.smart

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class Reminder(
    val id: String,
    val title: String,
    val days: Set<Int>,
    val completedDate: String? = null
)

object ReminderStore {
    private const val PREFS = "leave_reminder_prefs"
    private const val ITEMS = "items"
    private const val HOME_LAT = "home_lat"
    private const val HOME_LON = "home_lon"
    private const val RADIUS = "radius"
    private const val DELAY = "delay_minutes"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getItems(context: Context): List<Reminder> = try {
        val array = JSONArray(prefs(context).getString(ITEMS, "[]"))
        (0 until array.length()).map { index ->
            val obj = array.getJSONObject(index)
            val daysArray = obj.optJSONArray("days") ?: JSONArray()
            Reminder(
                id = obj.getString("id"),
                title = obj.getString("title"),
                days = (0 until daysArray.length()).map { daysArray.getInt(it) }.toSet(),
                completedDate = obj.optString("completedDate").takeIf { it.isNotBlank() && it != "null" }
            )
        }
    } catch (_: Exception) { emptyList() }

    fun saveItems(context: Context, items: List<Reminder>) {
        val array = JSONArray()
        items.forEach { item ->
            val days = JSONArray()
            item.days.sorted().forEach(days::put)
            array.put(JSONObject().put("id", item.id).put("title", item.title)
                .put("days", days).put("completedDate", item.completedDate))
        }
        prefs(context).edit().putString(ITEMS, array.toString()).apply()
    }

    fun home(context: Context): Pair<Double, Double>? {
        val p = prefs(context)
        if (!p.contains(HOME_LAT) || !p.contains(HOME_LON)) return null
        return p.getFloat(HOME_LAT, 0f).toDouble() to p.getFloat(HOME_LON, 0f).toDouble()
    }

    fun saveHome(context: Context, lat: Double, lon: Double) {
        prefs(context).edit().putFloat(HOME_LAT, lat.toFloat()).putFloat(HOME_LON, lon.toFloat()).apply()
    }

    fun radius(context: Context) = prefs(context).getInt(RADIUS, 200)
    fun setRadius(context: Context, meters: Int) = prefs(context).edit().putInt(RADIUS, meters).apply()
    fun delay(context: Context) = prefs(context).getInt(DELAY, 1)
    fun setDelay(context: Context, minutes: Int) = prefs(context).edit().putInt(DELAY, minutes).apply()

    fun todaysItems(context: Context): List<Reminder> {
        val today = todayKey()
        val weekday = Calendar.getInstance().get(Calendar.DAY_OF_WEEK) - 1 // Sunday = 0
        return getItems(context).filter { weekday in it.days && it.completedDate != today }
    }

    fun complete(context: Context, id: String) {
        val today = todayKey()
        saveItems(context, getItems(context).map { if (it.id == id) it.copy(completedDate = today) else it })
    }

    fun completeToday(context: Context) {
        val today = todayKey()
        val weekday = Calendar.getInstance().get(Calendar.DAY_OF_WEEK) - 1
        saveItems(context, getItems(context).map { if (weekday in it.days) it.copy(completedDate = today) else it })
    }

    fun resetForToday(context: Context) {
        val today = todayKey()
        saveItems(context, getItems(context).map { if (it.completedDate != today) it.copy(completedDate = null) else it })
    }

    private fun todayKey() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}
