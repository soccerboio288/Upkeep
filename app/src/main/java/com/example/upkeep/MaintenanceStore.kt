package com.example.upkeep

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

data class Category(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val colorHex: Long
)

data class AssetSpec(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val value: String
)

data class AssetProfile(
    val id: String = UUID.randomUUID().toString(),
    val categoryId: String,
    val name: String,
    val notes: String = "",
    val specs: List<AssetSpec> = emptyList()
)

data class CompletionLog(
    val id: String = UUID.randomUUID().toString(),
    val dateIso: String,
    val note: String = ""
)

data class MaintenanceTask(
    val id: String = UUID.randomUUID().toString(),
    val assetId: String,
    val title: String,
    val intervalDays: Int,
    val repeatFromCompletion: Boolean = true,
    val lastCompletedIso: String? = null,
    val nextDueIso: String,
    val notifyEnabled: Boolean = true,
    val notifyDaysBefore: Int = 1,
    val lastNotifiedIso: String? = null,
    val history: List<CompletionLog> = emptyList()
)

data class AppData(
    val categories: List<Category>,
    val assets: List<AssetProfile>,
    val tasks: List<MaintenanceTask>,
    val themeMode: String = "system",
    val notifyHour: Int = 9,
    val notifyMinute: Int = 0
)

object DateHelper {
    private val displayFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")

    fun formatDisplay(iso: String): String {
        return try {
            LocalDate.parse(iso).format(displayFormatter)
        } catch (e: Exception) {
            iso
        }
    }

    fun daysUntil(iso: String): Int {
        return try {
            ChronoUnit.DAYS.between(LocalDate.now(), LocalDate.parse(iso)).toInt()
        } catch (e: Exception) {
            0
        }
    }
}

object MaintenanceStorage {
    private const val FILE_NAME = "upkeep_data.json"

    fun load(context: Context): AppData {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) {
            val sample = createSampleData()
            save(context, sample)
            return sample
        }
        return try {
            parseJson(file.readText())
        } catch (e: Exception) {
            val sample = createSampleData()
            save(context, sample)
            sample
        }
    }

    fun save(context: Context, data: AppData) {
        val file = File(context.filesDir, FILE_NAME)
        file.writeText(toJson(data).toString(2))
    }

    fun exportJsonString(data: AppData): String {
        return toJson(data).toString(2)
    }

    fun importJsonString(text: String): AppData? {
        return try {
            val root = JSONObject(text)
            if (!root.has("categories") || !root.has("assets") || !root.has("tasks")) {
                null
            } else {
                parseJson(text)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun toJson(data: AppData): JSONObject {
        val root = JSONObject()
        root.put("themeMode", data.themeMode)
        root.put("notifyHour", data.notifyHour)
        root.put("notifyMinute", data.notifyMinute)

        val catArray = JSONArray()
        data.categories.forEach { c ->
            catArray.put(JSONObject().apply {
                put("id", c.id)
                put("name", c.name)
                put("colorHex", c.colorHex)
            })
        }
        root.put("categories", catArray)

        val assetArray = JSONArray()
        data.assets.forEach { a ->
            val specArray = JSONArray()
            a.specs.forEach { s ->
                specArray.put(JSONObject().apply {
                    put("id", s.id)
                    put("label", s.label)
                    put("value", s.value)
                })
            }
            assetArray.put(JSONObject().apply {
                put("id", a.id)
                put("categoryId", a.categoryId)
                put("name", a.name)
                put("notes", a.notes)
                put("specs", specArray)
            })
        }
        root.put("assets", assetArray)

        val taskArray = JSONArray()
        data.tasks.forEach { t ->
            val logArray = JSONArray()
            t.history.forEach { h ->
                logArray.put(JSONObject().apply {
                    put("id", h.id)
                    put("dateIso", h.dateIso)
                    put("note", h.note)
                })
            }
            taskArray.put(JSONObject().apply {
                put("id", t.id)
                put("assetId", t.assetId)
                put("title", t.title)
                put("intervalDays", t.intervalDays)
                put("repeatFromCompletion", t.repeatFromCompletion)
                put("lastCompletedIso", t.lastCompletedIso ?: "")
                put("nextDueIso", t.nextDueIso)
                put("notifyEnabled", t.notifyEnabled)
                put("notifyDaysBefore", t.notifyDaysBefore)
                put("lastNotifiedIso", t.lastNotifiedIso ?: "")
                put("history", logArray)
            })
        }
        root.put("tasks", taskArray)

        return root
    }

    private fun parseJson(text: String): AppData {
        val root = JSONObject(text)
        val themeMode = root.optString("themeMode", "system")
        val notifyHour = root.optInt("notifyHour", 9)
        val notifyMinute = root.optInt("notifyMinute", 0)

        val categories = mutableListOf<Category>()
        val catArray = root.optJSONArray("categories") ?: JSONArray()
        for (i in 0 until catArray.length()) {
            val o = catArray.getJSONObject(i)
            categories.add(
                Category(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    colorHex = o.getLong("colorHex")
                )
            )
        }

        val assets = mutableListOf<AssetProfile>()
        val assetArray = root.optJSONArray("assets") ?: JSONArray()
        for (i in 0 until assetArray.length()) {
            val o = assetArray.getJSONObject(i)
            val specs = mutableListOf<AssetSpec>()
            val specArray = o.optJSONArray("specs") ?: JSONArray()
            for (j in 0 until specArray.length()) {
                val so = specArray.getJSONObject(j)
                specs.add(
                    AssetSpec(
                        id = so.getString("id"),
                        label = so.getString("label"),
                        value = so.getString("value")
                    )
                )
            }
            assets.add(
                AssetProfile(
                    id = o.getString("id"),
                    categoryId = o.getString("categoryId"),
                    name = o.getString("name"),
                    notes = o.optString("notes", ""),
                    specs = specs
                )
            )
        }

        val tasks = mutableListOf<MaintenanceTask>()
        val taskArray = root.optJSONArray("tasks") ?: JSONArray()
        for (i in 0 until taskArray.length()) {
            val o = taskArray.getJSONObject(i)
            val logs = mutableListOf<CompletionLog>()
            val logArray = o.optJSONArray("history") ?: JSONArray()
            for (j in 0 until logArray.length()) {
                val lo = logArray.getJSONObject(j)
                logs.add(
                    CompletionLog(
                        id = lo.getString("id"),
                        dateIso = lo.getString("dateIso"),
                        note = lo.optString("note", "")
                    )
                )
            }
            tasks.add(
                MaintenanceTask(
                    id = o.getString("id"),
                    assetId = o.getString("assetId"),
                    title = o.getString("title"),
                    intervalDays = o.getInt("intervalDays"),
                    repeatFromCompletion = o.optBoolean("repeatFromCompletion", true),
                    lastCompletedIso = o.optString("lastCompletedIso", "").ifBlank { null },
                    nextDueIso = o.getString("nextDueIso"),
                    notifyEnabled = o.optBoolean("notifyEnabled", true),
                    notifyDaysBefore = o.optInt("notifyDaysBefore", 1),
                    lastNotifiedIso = o.optString("lastNotifiedIso", "").ifBlank { null },
                    history = logs
                )
            )
        }

        return AppData(categories, assets, tasks, themeMode, notifyHour, notifyMinute)
    }

    private fun createSampleData(): AppData {
        val today = LocalDate.now()

        val catAuto = Category(name = "Auto", colorHex = 0xFF2563EBL)
        val catHome = Category(name = "Home", colorHex = 0xFF16A34AL)
        val catPersonal = Category(name = "Personal", colorHex = 0xFF7C3AEDL)

        val car = AssetProfile(
            categoryId = catAuto.id,
            name = "2020 Family Car",
            notes = "Takes full synthetic oil. Check drain plug washer each change.",
            specs = listOf(
                AssetSpec(label = "Oil Type", value = "0W-20 Full Synthetic"),
                AssetSpec(label = "Oil Capacity", value = "5.1 Quarts"),
                AssetSpec(label = "Tire PSI", value = "35 PSI")
            )
        )

        val furnace = AssetProfile(
            categoryId = catHome.id,
            name = "Main Floor Furnace",
            notes = "Arrow on filter points toward the blower.",
            specs = listOf(
                AssetSpec(label = "Filter Size", value = "16 x 25 x 1"),
                AssetSpec(label = "Rating", value = "MERV 11")
            )
        )

        val sizes = AssetProfile(
            categoryId = catPersonal.id,
            name = "My Clothing & Shoe Sizes",
            notes = "Reference profile — no reminders needed.",
            specs = listOf(
                AssetSpec(label = "Running Shoes", value = "10.5 Wide"),
                AssetSpec(label = "Shirt Size", value = "Large")
            )
        )

        val t1Last = today.minusDays(175)
        val t2Last = today.minusDays(92)
        val t3Last = today.minusDays(40)

        val tasks = listOf(
            MaintenanceTask(
                assetId = car.id,
                title = "Oil & Filter Change",
                intervalDays = 180,
                repeatFromCompletion = true,
                lastCompletedIso = t1Last.toString(),
                nextDueIso = t1Last.plusDays(180).toString(),
                notifyEnabled = true,
                notifyDaysBefore = 7,
                history = listOf(
                    CompletionLog(dateIso = t1Last.toString(), note = "51,400 miles - Mobil 1")
                )
            ),
            MaintenanceTask(
                assetId = furnace.id,
                title = "Replace Furnace Filter",
                intervalDays = 90,
                repeatFromCompletion = true,
                lastCompletedIso = t2Last.toString(),
                nextDueIso = t2Last.plusDays(90).toString(),
                notifyEnabled = true,
                notifyDaysBefore = 3,
                history = listOf(
                    CompletionLog(dateIso = t2Last.toString(), note = "Installed Filtrete 16x25x1")
                )
            ),
            MaintenanceTask(
                assetId = car.id,
                title = "Rotate Tires",
                intervalDays = 180,
                repeatFromCompletion = true,
                lastCompletedIso = t3Last.toString(),
                nextDueIso = today.plusDays(12).toString(),
                notifyEnabled = true,
                notifyDaysBefore = 1,
                history = listOf(
                    CompletionLog(dateIso = t3Last.toString(), note = "Done at Discount Tire")
                )
            )
        )

        return AppData(
            categories = listOf(catAuto, catHome, catPersonal),
            assets = listOf(car, furnace, sizes),
            tasks = tasks
        )
    }
}
