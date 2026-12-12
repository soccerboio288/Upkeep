package com.example.upkeep

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF1D4ED8),
                    secondary = Color(0xFF0F766E),
                    background = Color(0xFFF8FAFC),
                    surface = Color.White,
                    surfaceVariant = Color(0xFFF1F5F9)
                )
            ) {
                UpkeepApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpkeepApp() {
    val context = LocalContext.current
    var appData by remember { mutableStateOf(MaintenanceStorage.load(context)) }

    fun updateData(transform: (AppData) -> AppData) {
        val next = transform(appData)
        appData = next
        MaintenanceStorage.save(context, next)
    }

    var currentTab by remember { mutableIntStateOf(0) } // 0 = Schedule, 1 = Things
    var selectedAssetId by remember { mutableStateOf<String?>(null) }

    // Schedule states
    var isCalendarView by remember { mutableStateOf(true) }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var currentMonth by remember { mutableStateOf(YearMonth.now()) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }

    // Dialog states
    var taskToComplete by remember { mutableStateOf<MaintenanceTask?>(null) }
    var showAddTaskDialog by remember { mutableStateOf(false) }
    var preselectedAssetForNewTask by remember { mutableStateOf<String?>(null) }
    var showAddAssetDialog by remember { mutableStateOf(false) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var addSpecForAssetId by remember { mutableStateOf<String?>(null) }
    var editNotesForAsset by remember { mutableStateOf<AssetProfile?>(null) }

    val activeAsset = appData.assets.find { it.id == selectedAssetId }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.White
                ),
                navigationIcon = {
                    if (activeAsset != null) {
                        TextButton(onClick = { selectedAssetId = null }) {
                            Text("‹ Back", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                },
                title = {
                    Text(
                        text = when {
                            activeAsset != null -> activeAsset.name
                            currentTab == 0 -> "Schedule"
                            else -> "Things & Profiles"
                        },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    if (activeAsset == null && currentTab == 0) {
                        // Calendar / List Toggle Button
                        Row(
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color(0xFFE2E8F0))
                                .padding(3.dp)
                        ) {
                            TogglePill(
                                label = "Calendar",
                                selected = isCalendarView,
                                onClick = { isCalendarView = true }
                            )
                            TogglePill(
                                label = "List",
                                selected = !isCalendarView,
                                onClick = { isCalendarView = false }
                            )
                        }
                    } else if (activeAsset == null && currentTab == 1) {
                        TextButton(onClick = { showAddCategoryDialog = true }) {
                            Text("+ Category", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (activeAsset == null) {
                NavigationBar(containerColor = Color.White) {
                    NavigationBarItem(
                        selected = currentTab == 0,
                        onClick = { currentTab = 0 },
                        icon = { Text("📅", fontSize = 18.sp) },
                        label = { Text("Schedule") }
                    )
                    NavigationBarItem(
                        selected = currentTab == 1,
                        onClick = { currentTab = 1 },
                        icon = { Text("🔧", fontSize = 18.sp) },
                        label = { Text("Things") }
                    )
                }
            }
        },
        floatingActionButton = {
            if (activeAsset != null) {
                FloatingActionButton(
                    onClick = {
                        preselectedAssetForNewTask = activeAsset.id
                        showAddTaskDialog = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White
                ) {
                    Text("+ Task", modifier = Modifier.padding(horizontal = 16.dp), fontWeight = FontWeight.Bold)
                }
            } else if (currentTab == 0) {
                FloatingActionButton(
                    onClick = {
                        preselectedAssetForNewTask = appData.assets.firstOrNull()?.id
                        showAddTaskDialog = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White
                ) {
                    Text("+", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                FloatingActionButton(
                    onClick = { showAddAssetDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White
                ) {
                    Text("+ Thing", modifier = Modifier.padding(horizontal = 16.dp), fontWeight = FontWeight.Bold)
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                activeAsset != null -> {
                    AssetDetailScreen(
                        asset = activeAsset,
                        category = appData.categories.find { it.id == activeAsset.categoryId },
                        tasks = appData.tasks.filter { it.assetId == activeAsset.id },
                        onEditNotes = { editNotesForAsset = activeAsset },
                        onAddSpec = { addSpecForAssetId = activeAsset.id },
                        onDeleteSpec = { specId ->
                            updateData { data ->
                                data.copy(assets = data.assets.map { a ->
                                    if (a.id == activeAsset.id) {
                                        a.copy(specs = a.specs.filterNot { it.id == specId })
                                    } else a
                                })
                            }
                        },
                        onCompleteTask = { task -> taskToComplete = task },
                        onDeleteTask = { taskId ->
                            updateData { data ->
                                data.copy(tasks = data.tasks.filterNot { it.id == taskId })
                            }
                        },
                        onDeleteAsset = {
                            val idToDelete = activeAsset.id
                            selectedAssetId = null
                            updateData { data ->
                                data.copy(
                                    assets = data.assets.filterNot { it.id == idToDelete },
                                    tasks = data.tasks.filterNot { it.assetId == idToDelete }
                                )
                            }
                        }
                    )
                }

                currentTab == 0 -> {
                    ScheduleScreen(
                        data = appData,
                        isCalendarView = isCalendarView,
                        selectedCategoryId = selectedCategoryId,
                        onSelectCategory = { selectedCategoryId = it },
                        currentMonth = currentMonth,
                        onMonthChange = { currentMonth = it },
                        selectedDate = selectedDate,
                        onSelectDate = { selectedDate = it },
                        onCompleteTask = { taskToComplete = it },
                        onOpenAsset = { assetId -> selectedAssetId = assetId }
                    )
                }

                else -> {
                    ThingsScreen(
                        data = appData,
                        onSelectAsset = { selectedAssetId = it }
                    )
                }
            }
        }
    }

    // --- DIALOGS ---

    taskToComplete?.let { task ->
        CompleteTaskDialog(
            task = task,
            onDismiss = { taskToComplete = null },
            onConfirm = { note ->
                val today = LocalDate.now()
                val nextDue = if (task.repeatFromCompletion) {
                    today.plusDays(task.intervalDays.toLong())
                } else {
                    LocalDate.parse(task.nextDueIso).plusDays(task.intervalDays.toLong())
                }
                val newLog = CompletionLog(dateIso = today.toString(), note = note.trim())
                updateData { data ->
                    data.copy(tasks = data.tasks.map { t ->
                        if (t.id == task.id) {
                            t.copy(
                                lastCompletedIso = today.toString(),
                                nextDueIso = nextDue.toString(),
                                history = listOf(newLog) + t.history
                            )
                        } else t
                    })
                }
                taskToComplete = null
            }
        )
    }

    if (showAddTaskDialog) {
        AddTaskDialog(
            assets = appData.assets,
            initialAssetId = preselectedAssetForNewTask,
            onDismiss = { showAddTaskDialog = false },
            onAdd = { assetId, title, intervalDays, repeatFromCompletion, firstDueDays ->
                val due = LocalDate.now().plusDays(firstDueDays.toLong())
                val newTask = MaintenanceTask(
                    assetId = assetId,
                    title = title,
                    intervalDays = intervalDays,
                    repeatFromCompletion = repeatFromCompletion,
                    lastCompletedIso = null,
                    nextDueIso = due.toString()
                )
                updateData { data -> data.copy(tasks = data.tasks + newTask) }
                showAddTaskDialog = false
            }
        )
    }

    if (showAddAssetDialog) {
        AddAssetDialog(
            categories = appData.categories,
            onDismiss = { showAddAssetDialog = false },
            onAdd = { catId, name, notes ->
                val newAsset = AssetProfile(
                    categoryId = catId,
                    name = name,
                    notes = notes
                )
                updateData { data -> data.copy(assets = data.assets + newAsset) }
                showAddAssetDialog = false
                selectedAssetId = newAsset.id
            }
        )
    }

    if (showAddCategoryDialog) {
        AddCategoryDialog(
            onDismiss = { showAddCategoryDialog = false },
            onAdd = { name, colorHex ->
                updateData { data ->
                    data.copy(categories = data.categories + Category(name = name, colorHex = colorHex))
                }
                showAddCategoryDialog = false
            }
        )
    }

    addSpecForAssetId?.let { assetId ->
        AddSpecDialog(
            onDismiss = { addSpecForAssetId = null },
            onAdd = { label, value ->
                updateData { data ->
                    data.copy(assets = data.assets.map { a ->
                        if (a.id == assetId) {
                            a.copy(specs = a.specs + AssetSpec(label = label, value = value))
                        } else a
                    })
                }
                addSpecForAssetId = null
            }
        )
    }

    editNotesForAsset?.let { asset ->
        EditNotesDialog(
            initialNotes = asset.notes,
            onDismiss = { editNotesForAsset = null },
            onSave = { updatedNotes ->
                updateData { data ->
                    data.copy(assets = data.assets.map { a ->
                        if (a.id == asset.id) a.copy(notes = updatedNotes) else a
                    })
                }
                editNotesForAsset = null
            }
        )
    }
}

@Composable
fun TogglePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color(0xFF0F172A) else Color(0xFF475569)
        )
    }
}

@Composable
fun ScheduleScreen(
    data: AppData,
    isCalendarView: Boolean,
    selectedCategoryId: String?,
    onSelectCategory: (String?) -> Unit,
    currentMonth: YearMonth,
    onMonthChange: (YearMonth) -> Unit,
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    onCompleteTask: (MaintenanceTask) -> Unit,
    onOpenAsset: (String) -> Unit
) {
    val assetMap = data.assets.associateBy { it.id }
    val categoryMap = data.categories.associateBy { it.id }

    val filteredTasks = data.tasks.filter { task ->
        if (selectedCategoryId == null) true
        else assetMap[task.assetId]?.categoryId == selectedCategoryId
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        // Category Filter Bar
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CategoryFilterChip(
                    name = "All",
                    color = MaterialTheme.colorScheme.primary,
                    selected = selectedCategoryId == null,
                    onClick = { onSelectCategory(null) }
                )
                data.categories.forEach { cat ->
                    CategoryFilterChip(
                        name = cat.name,
                        color = Color(cat.colorHex),
                        selected = selectedCategoryId == cat.id,
                        onClick = {
                            onSelectCategory(if (selectedCategoryId == cat.id) null else cat.id)
                        }
                    )
                }
            }
        }

        if (isCalendarView) {
            // Calendar Grid
            item {
                CalendarMonthCard(
                    month = currentMonth,
                    selectedDate = selectedDate,
                    tasks = filteredTasks,
                    assetMap = assetMap,
                    categoryMap = categoryMap,
                    onMonthChange = onMonthChange,
                    onSelectDate = onSelectDate
                )
            }

            // Tasks for selected date
            val selectedIso = selectedDate.toString()
            val dayTasks = filteredTasks.filter { it.nextDueIso == selectedIso }

            item {
                Text(
                    text = "Due on ${DateHelper.formatDisplay(selectedIso)}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }

            if (dayTasks.isEmpty()) {
                item {
                    Text(
                        text = "Nothing due on this day.",
                        color = Color(0xFF64748B),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            } else {
                items(dayTasks, key = { it.id }) { task ->
                    val asset = assetMap[task.assetId]
                    val cat = asset?.let { categoryMap[it.categoryId] }
                    TaskCard(
                        task = task,
                        asset = asset,
                        category = cat,
                        onComplete = { onCompleteTask(task) },
                        onOpenProfile = { asset?.let { onOpenAsset(it.id) } }
                    )
                }
            }
        } else {
            // List View grouped by urgency
            val sorted = filteredTasks.sortedBy { it.nextDueIso }
            val overdue = sorted.filter { DateHelper.daysUntil(it.nextDueIso) < 0 }
            val dueSoon = sorted.filter { DateHelper.daysUntil(it.nextDueIso) in 0..14 }
            val upcoming = sorted.filter { DateHelper.daysUntil(it.nextDueIso) > 14 }

            if (sorted.isEmpty()) {
                item {
                    Text(
                        text = "No reminders yet. Tap + to add one!",
                        color = Color(0xFF64748B),
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }

            if (overdue.isNotEmpty()) {
                item { SectionHeader("Overdue", Color(0xFFDC2626)) }
                items(overdue, key = { "od_${it.id}" }) { task ->
                    val asset = assetMap[task.assetId]
                    TaskCard(
                        task = task,
                        asset = asset,
                        category = asset?.let { categoryMap[it.categoryId] },
                        onComplete = { onCompleteTask(task) },
                        onOpenProfile = { asset?.let { onOpenAsset(it.id) } }
                    )
                }
            }

            if (dueSoon.isNotEmpty()) {
                item { SectionHeader("Due in Next 14 Days", Color(0xFFD97706)) }
                items(dueSoon, key = { "soon_${it.id}" }) { task ->
                    val asset = assetMap[task.assetId]
                    TaskCard(
                        task = task,
                        asset = asset,
                        category = asset?.let { categoryMap[it.categoryId] },
                        onComplete = { onCompleteTask(task) },
                        onOpenProfile = { asset?.let { onOpenAsset(it.id) } }
                    )
                }
            }

            if (upcoming.isNotEmpty()) {
                item { SectionHeader("Upcoming Later", Color(0xFF334155)) }
                items(upcoming, key = { "up_${it.id}" }) { task ->
                    val asset = assetMap[task.assetId]
                    TaskCard(
                        task = task,
                        asset = asset,
                        category = asset?.let { categoryMap[it.categoryId] },
                        onComplete = { onCompleteTask(task) },
                        onOpenProfile = { asset?.let { onOpenAsset(it.id) } }
                    )
                }
            }
        }
    }
}

@Composable
fun CategoryFilterChip(name: String, color: Color, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) color else Color.White)
            .border(1.dp, if (selected) color else Color(0xFFCBD5E1), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        if (!selected) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = name,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Color.White else Color(0xFF1E293B)
        )
    }
}

@Composable
fun CalendarMonthCard(
    month: YearMonth,
    selectedDate: LocalDate,
    tasks: List<MaintenanceTask>,
    assetMap: Map<String, AssetProfile>,
    categoryMap: Map<String, Category>,
    onMonthChange: (YearMonth) -> Unit,
    onSelectDate: (LocalDate) -> Unit
) {
    val monthFormatter = DateTimeFormatter.ofPattern("MMMM yyyy")
    val tasksByDate = tasks.groupBy { it.nextDueIso }
    val today = LocalDate.now()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Month Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { onMonthChange(month.minusMonths(1)) }) {
                    Text("‹", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = month.format(monthFormatter),
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                    if (month != YearMonth.now()) {
                        Text(
                            text = "Jump to Today",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable {
                                onMonthChange(YearMonth.now())
                                onSelectDate(LocalDate.now())
                            }
                        )
                    }
                }
                TextButton(onClick = { onMonthChange(month.plusMonths(1)) }) {
                    Text("›", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Weekday Labels
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat").forEach { day ->
                    Text(
                        text = day,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF64748B),
                        modifier = Modifier.weight(1f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }

            // Days Grid
            val firstDay = month.atDay(1)
            val startOffset = firstDay.dayOfWeek.value % 7 // Sunday = 0
            val totalDays = month.lengthOfMonth()
            val cells = mutableListOf<LocalDate?>()
            repeat(startOffset) { cells.add(null) }
            for (d in 1..totalDays) {
                cells.add(month.atDay(d))
            }
            while (cells.size % 7 != 0) {
                cells.add(null)
            }

            cells.chunked(7).forEach { week ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    week.forEach { date ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .padding(2.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        date == selectedDate -> MaterialTheme.colorScheme.primary
                                        date == today -> Color(0xFFE0E7FF)
                                        else -> Color.Transparent
                                    }
                                )
                                .clickable(enabled = date != null) {
                                    if (date != null) onSelectDate(date)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (date != null) {
                                val dayTasks = tasksByDate[date.toString()].orEmpty()
                                val dotColors = dayTasks.mapNotNull { t ->
                                    assetMap[t.assetId]?.categoryId?.let { categoryMap[it]?.colorHex }
                                }.distinct().take(3)

                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = date.dayOfMonth.toString(),
                                        fontSize = 14.sp,
                                        fontWeight = if (date == selectedDate || date == today) FontWeight.Bold else FontWeight.Normal,
                                        color = if (date == selectedDate) Color.White else Color(0xFF0F172A)
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        dotColors.forEach { hex ->
                                            Box(
                                                modifier = Modifier
                                                    .size(5.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (date == selectedDate) Color.White else Color(hex)
                                                    )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SectionHeader(title: String, color: Color) {
    Text(
        text = title,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        color = color,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
    )
}

@Composable
fun TaskCard(
    task: MaintenanceTask,
    asset: AssetProfile?,
    category: Category?,
    onComplete: () -> Unit,
    onOpenProfile: () -> Unit
) {
    val days = DateHelper.daysUntil(task.nextDueIso)
    val statusText = when {
        days < 0 -> "Overdue by ${-days}d"
        days == 0 -> "Due today"
        days == 1 -> "Due tomorrow"
        else -> "Due in ${days}d (${DateHelper.formatDisplay(task.nextDueIso)})"
    }
    val statusColor = when {
        days < 0 -> Color(0xFFDC2626)
        days <= 7 -> Color(0xFFD97706)
        else -> Color(0xFF475569)
    }
    val catColor = category?.let { Color(it.colorHex) } ?: Color(0xFF64748B)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(catColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${asset?.name ?: "Item"} • ${category?.name ?: "General"}",
                    fontSize = 12.sp,
                    color = Color(0xFF64748B),
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = task.title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F172A)
            )

            // Quick Specs Preview (e.g. Oil Type / Filter Size)
            if (asset != null && asset.specs.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    asset.specs.take(2).forEach { spec ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFFF1F5F9))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "${spec.label}: ${spec.value}",
                                fontSize = 11.sp,
                                color = Color(0xFF334155),
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = statusText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = statusColor
            )
            Text(
                text = if (task.lastCompletedIso != null)
                    "Last done: ${DateHelper.formatDisplay(task.lastCompletedIso)}"
                else
                    "Last done: Never logged",
                fontSize = 12.sp,
                color = Color(0xFF64748B)
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onComplete,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text("✓ Mark Done", fontSize = 13.sp)
                }
                OutlinedButton(
                    onClick = onOpenProfile,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text("Profile ›", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun ThingsScreen(
    data: AppData,
    onSelectAsset: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        if (data.assets.isEmpty()) {
            item {
                Text(
                    text = "No Things yet. Tap + Thing to add a car, furnace, appliance, etc.",
                    color = Color(0xFF64748B),
                    modifier = Modifier.padding(24.dp)
                )
            }
        }

        data.categories.forEach { cat ->
            val catAssets = data.assets.filter { it.categoryId == cat.id }
            if (catAssets.isNotEmpty()) {
                item(key = "cat_${cat.id}") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color(cat.colorHex))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = cat.name,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1E293B)
                        )
                    }
                }

                items(catAssets, key = { it.id }) { asset ->
                    val taskCount = data.tasks.count { it.assetId == asset.id }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 5.dp)
                            .clickable { onSelectAsset(asset.id) },
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = asset.name,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (asset.specs.isNotEmpty()) {
                                    Text(
                                        text = asset.specs.joinToString(" • ") { "${it.label}: ${it.value}" },
                                        fontSize = 12.sp,
                                        color = Color(0xFF475569),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "$taskCount reminder${if (taskCount == 1) "" else "s"}",
                                    fontSize = 12.sp,
                                    color = Color(0xFF64748B)
                                )
                            }
                            Text("›", fontSize = 22.sp, color = Color(0xFF94A3B8))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AssetDetailScreen(
    asset: AssetProfile,
    category: Category?,
    tasks: List<MaintenanceTask>,
    onEditNotes: () -> Unit,
    onAddSpec: () -> Unit,
    onDeleteSpec: (String) -> Unit,
    onCompleteTask: (MaintenanceTask) -> Unit,
    onDeleteTask: (String) -> Unit,
    onDeleteAsset: () -> Unit
) {
    var confirmDeleteAsset by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 90.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Category Pill + Specs Card
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(category?.let { Color(it.colorHex) } ?: Color.Gray)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = category?.name ?: "General",
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF475569)
                            )
                        }
                        TextButton(onClick = onAddSpec) {
                            Text("+ Add Spec")
                        }
                    }

                    Text("Specs & Info", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Spacer(modifier = Modifier.height(6.dp))

                    if (asset.specs.isEmpty()) {
                        Text(
                            text = "No specs yet (e.g., Oil Type, Filter Size, Model #).",
                            fontSize = 13.sp,
                            color = Color(0xFF64748B)
                        )
                    } else {
                        asset.specs.forEach { spec ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(spec.label, fontSize = 12.sp, color = Color(0xFF64748B))
                                    Text(spec.value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                }
                                TextButton(onClick = { onDeleteSpec(spec.id) }) {
                                    Text("Remove", fontSize = 12.sp, color = Color(0xFFDC2626))
                                }
                            }
                            HorizontalDivider(color = Color(0xFFF1F5F9))
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Notes", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        TextButton(onClick = onEditNotes) {
                            Text("Edit Notes")
                        }
                    }
                    Text(
                        text = asset.notes.ifBlank { "Tap 'Edit Notes' to add details..." },
                        fontSize = 14.sp,
                        color = if (asset.notes.isBlank()) Color(0xFF94A3B8) else Color(0xFF334155)
                    )
                }
            }
        }

        // Tasks Section
        item {
            Text("Reminders & History", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }

        if (tasks.isEmpty()) {
            item {
                Text("No reminders for this item yet. Tap + Task below.", color = Color(0xFF64748B))
            }
        }

        items(tasks, key = { it.id }) { task ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(task.title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        TextButton(onClick = { onDeleteTask(task.id) }) {
                            Text("Delete", color = Color(0xFFDC2626), fontSize = 12.sp)
                        }
                    }
                    Text(
                        text = "Every ${task.intervalDays} days • Next due: ${DateHelper.formatDisplay(task.nextDueIso)}",
                        fontSize = 13.sp,
                        color = Color(0xFF475569)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { onCompleteTask(task) },
                        modifier = Modifier.height(36.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                    ) {
                        Text("✓ Mark Done Today", fontSize = 13.sp)
                    }

                    if (task.history.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Past Completions:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B))
                        task.history.take(5).forEach { log ->
                            val noteSuffix = if (log.note.isNotBlank()) " — ${log.note}" else ""
                            Text(
                                text = "• ${DateHelper.formatDisplay(log.dateIso)}$noteSuffix",
                                fontSize = 12.sp,
                                color = Color(0xFF334155),
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = { confirmDeleteAsset = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFDC2626))
            ) {
                Text("Delete This Thing & Its Reminders")
            }
        }
    }

    if (confirmDeleteAsset) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAsset = false },
            title = { Text("Delete ${asset.name}?") },
            text = { Text("This will remove this profile, all its specs, and its reminders.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteAsset = false
                    onDeleteAsset()
                }) { Text("Delete", color = Color(0xFFDC2626)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAsset = false }) { Text("Cancel") }
            }
        )
    }
}

// --- DIALOG COMPONENTS ---

@Composable
fun CompleteTaskDialog(
    task: MaintenanceTask,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var note by remember { mutableStateOf("") }
    val nextDate = LocalDate.now().plusDays(task.intervalDays.toLong()).toString()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Complete: ${task.title}") },
        text = {
            Column {
                Text(
                    "Next due date will be ${DateHelper.formatDisplay(nextDate)}.",
                    fontSize = 13.sp,
                    color = Color(0xFF475569)
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Optional Note (mileage, brand, cost)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(note) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AddTaskDialog(
    assets: List<AssetProfile>,
    initialAssetId: String?,
    onDismiss: () -> Unit,
    onAdd: (assetId: String, title: String, intervalDays: Int, repeatFromCompletion: Boolean, firstDueDays: Int) -> Unit
) {
    var selectedAssetId by remember { mutableStateOf(initialAssetId ?: assets.firstOrNull()?.id.orEmpty()) }
    var title by remember { mutableStateOf("") }
    var intervalText by remember { mutableStateOf("90") }
    var dueInText by remember { mutableStateOf("90") }
    var repeatFromCompletion by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Reminder") },
        text = {
            if (assets.isEmpty()) {
                Text("Please add a Thing (like a Car or Furnace) in the 'Things' tab first!")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("For:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        assets.forEach { asset ->
                            CategoryFilterChip(
                                name = asset.name,
                                color = MaterialTheme.colorScheme.primary,
                                selected = selectedAssetId == asset.id,
                                onClick = { selectedAssetId = asset.id }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Reminder (e.g. Oil Change)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = intervalText,
                            onValueChange = { intervalText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Repeat (days)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = dueInText,
                            onValueChange = { dueInText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("First due (days)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(30 to "1 mo", 90 to "3 mo", 180 to "6 mo", 365 to "1 yr").forEach { (d, lbl) ->
                            OutlinedButton(
                                onClick = {
                                    intervalText = d.toString()
                                    dueInText = d.toString()
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text(lbl, fontSize = 11.sp)
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = repeatFromCompletion,
                            onCheckedChange = { repeatFromCompletion = it }
                        )
                        Text("Restart timer from day completed", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            if (assets.isNotEmpty()) {
                Button(
                    enabled = title.isNotBlank() && selectedAssetId.isNotBlank(),
                    onClick = {
                        val interval = intervalText.toIntOrNull()?.coerceAtLeast(1) ?: 30
                        val dueIn = dueInText.toIntOrNull() ?: interval
                        onAdd(selectedAssetId, title.trim(), interval, repeatFromCompletion, dueIn)
                    }
                ) { Text("Add") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AddAssetDialog(
    categories: List<Category>,
    onDismiss: () -> Unit,
    onAdd: (categoryId: String, name: String, notes: String) -> Unit
) {
    var selectedCatId by remember { mutableStateOf(categories.firstOrNull()?.id.orEmpty()) }
    var name by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Thing / Profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Category:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        CategoryFilterChip(
                            name = cat.name,
                            color = Color(cat.colorHex),
                            selected = selectedCatId == cat.id,
                            onClick = { selectedCatId = cat.id }
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (e.g. Basement Dehumidifier)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && selectedCatId.isNotBlank(),
                onClick = { onAdd(selectedCatId, name.trim(), notes.trim()) }
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AddCategoryDialog(
    onDismiss: () -> Unit,
    onAdd: (String, Long) -> Unit
) {
    val swatches = listOf(0xFF2563EBL, 0xFF16A34AL, 0xFFD97706L, 0xFFDC2626L, 0xFF7C3AEDL, 0xFF0891B2L)
    var name by remember { mutableStateOf("") }
    var selectedColor by remember { mutableLongStateOf(swatches.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Category") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Category Name (e.g. Pets)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    swatches.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (selectedColor == hex) 3.dp else 0.dp,
                                    color = if (selectedColor == hex) Color.Black else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = hex }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = { onAdd(name.trim(), selectedColor) }
            ) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AddSpecDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit
) {
    var label by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Spec") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label (e.g. Oil Type, Filter Size)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("Value (e.g. 0W-20, 16x25x1)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = label.isNotBlank() && value.isNotBlank(),
                onClick = { onAdd(label.trim(), value.trim()) }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun EditNotesDialog(
    initialNotes: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var notes by remember { mutableStateOf(initialNotes) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Notes") },
        text = {
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onSave(notes.trim()) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
