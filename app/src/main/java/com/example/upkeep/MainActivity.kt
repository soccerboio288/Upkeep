package com.example.upkeep

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val LightColors = lightColorScheme(
    primary = Color(0xFF1D4ED8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF0F766E),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF0F172A),
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF2DD4BF),
    background = Color(0xFF0F172A),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF1E293B),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF334155),
    onSurfaceVariant = Color(0xFFCBD5E1),
    outline = Color(0xFF475569)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val initialData = MaintenanceStorage.load(this)
        ReminderScheduler.scheduleDailyCheck(this, initialData.notifyHour, initialData.notifyMinute)
        setContent {
            UpkeepRoot()
        }
    }
}

@Composable
fun UpkeepRoot() {
    val context = LocalContext.current
    var appData by remember { mutableStateOf(MaintenanceStorage.load(context)) }

    val useDark = when (appData.themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }

    MaterialTheme(colorScheme = if (useDark) DarkColors else LightColors) {
        UpkeepApp(
            appData = appData,
            onReplaceData = { next ->
                appData = next
                MaintenanceStorage.save(context, next)
                ReminderScheduler.scheduleDailyCheck(context, next.notifyHour, next.notifyMinute)
            },
            onUpdateData = { transform ->
                val next = transform(appData)
                appData = next
                MaintenanceStorage.save(context, next)
                ReminderScheduler.scheduleDailyCheck(context, next.notifyHour, next.notifyMinute)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpkeepApp(
    appData: AppData,
    onReplaceData: (AppData) -> Unit,
    onUpdateData: ((AppData) -> AppData) -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var hasNotifPermission by remember {
        mutableStateOf(ReminderScheduler.hasNotificationPermission(context))
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    fun requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ReminderScheduler.hasNotificationPermission(context)
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(MaintenanceStorage.exportJsonString(appData).toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                scope.launch { snackbarHostState.showSnackbar("Backup exported successfully!") }
            }.onFailure {
                scope.launch { snackbarHostState.showSnackbar("Failed to save backup file.") }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val imported = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { MaintenanceStorage.importJsonString(it) }

            if (imported != null) {
                onReplaceData(imported)
                scope.launch { snackbarHostState.showSnackbar("Backup restored!") }
            } else {
                scope.launch { snackbarHostState.showSnackbar("Could not read that backup file.") }
            }
        }
    }

    var currentTab by remember { mutableIntStateOf(0) }
    var selectedAssetId by remember { mutableStateOf<String?>(null) }

    var isCalendarView by remember { mutableStateOf(true) }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var currentMonth by remember { mutableStateOf(YearMonth.now()) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }

    var taskToComplete by remember { mutableStateOf<MaintenanceTask?>(null) }
    var showTaskDialog by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<MaintenanceTask?>(null) }
    var preselectedAssetForNewTask by remember { mutableStateOf<String?>(null) }
    var showAddAssetDialog by remember { mutableStateOf(false) }
    var pendingNewProfileCatId by remember { mutableStateOf<String?>(null) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var onCategoryCreatedCallback by remember { mutableStateOf<((Category) -> Unit)?>(null) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var addSpecForAssetId by remember { mutableStateOf<String?>(null) }
    var editNotesForAsset by remember { mutableStateOf<AssetProfile?>(null) }
    var editProfileForAsset by remember { mutableStateOf<AssetProfile?>(null) }

    val activeAsset = appData.assets.find { it.id == selectedAssetId }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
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
                            else -> "Profiles"
                        },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    if (activeAsset == null && currentTab == 0) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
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
                        TextButton(onClick = {
                            onCategoryCreatedCallback = null
                            showAddCategoryDialog = true
                        }) {
                            Text("+ Category", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (activeAsset == null) {
                        IconButton(onClick = {
                            onUpdateData { data ->
                                val nextMode = when (data.themeMode) {
                                    "system" -> "dark"
                                    "dark" -> "light"
                                    else -> "system"
                                }
                                data.copy(themeMode = nextMode)
                            }
                        }) {
                            val icon = when (appData.themeMode) {
                                "dark" -> "🌙"
                                "light" -> "☀️"
                                else -> "◐"
                            }
                            Text(icon, fontSize = 17.sp)
                        }

                        IconButton(onClick = { showSettingsDialog = true }) {
                            Text("⚙️", fontSize = 17.sp)
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (activeAsset == null) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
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
                        label = { Text("Profiles") }
                    )
                }
            }
        },
        floatingActionButton = {
            if (activeAsset != null) {
                FloatingActionButton(
                    onClick = {
                        editingTask = null
                        preselectedAssetForNewTask = activeAsset.id
                        showTaskDialog = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Text("+ Reminder", modifier = Modifier.padding(horizontal = 16.dp), fontWeight = FontWeight.Bold)
                }
            } else if (currentTab == 0) {
                FloatingActionButton(
                    onClick = {
                        editingTask = null
                        preselectedAssetForNewTask = appData.assets.firstOrNull()?.id
                        showTaskDialog = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Text("+", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                FloatingActionButton(
                    onClick = {
                        pendingNewProfileCatId = appData.categories.firstOrNull()?.id
                        showAddAssetDialog = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Text("+ Profile", modifier = Modifier.padding(horizontal = 16.dp), fontWeight = FontWeight.Bold)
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
                        onEditProfile = { editProfileForAsset = activeAsset },
                        onEditNotes = { editNotesForAsset = activeAsset },
                        onAddSpec = { addSpecForAssetId = activeAsset.id },
                        onDeleteSpec = { specId ->
                            onUpdateData { data ->
                                data.copy(assets = data.assets.map { a ->
                                    if (a.id == activeAsset.id) {
                                        a.copy(specs = a.specs.filterNot { it.id == specId })
                                    } else a
                                })
                            }
                        },
                        onCompleteTask = { task -> taskToComplete = task },
                        onEditTask = { task ->
                            editingTask = task
                            preselectedAssetForNewTask = task.assetId
                            showTaskDialog = true
                        },
                        onDeleteTask = { taskId ->
                            onUpdateData { data ->
                                data.copy(tasks = data.tasks.filterNot { it.id == taskId })
                            }
                        },
                        onDeleteAsset = {
                            val idToDelete = activeAsset.id
                            selectedAssetId = null
                            onUpdateData { data ->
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
                        onAddCategory = {
                            onCategoryCreatedCallback = null
                            showAddCategoryDialog = true
                        },
                        currentMonth = currentMonth,
                        onMonthChange = { currentMonth = it },
                        selectedDate = selectedDate,
                        onSelectDate = { selectedDate = it },
                        onCompleteTask = { taskToComplete = it },
                        onOpenAsset = { assetId -> selectedAssetId = assetId }
                    )
                }

                else -> {
                    ProfilesScreen(
                        data = appData,
                        onSelectAsset = { selectedAssetId = it }
                    )
                }
            }
        }
    }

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
                onUpdateData { data ->
                    data.copy(tasks = data.tasks.map { t ->
                        if (t.id == task.id) {
                            t.copy(
                                lastCompletedIso = today.toString(),
                                nextDueIso = nextDue.toString(),
                                lastNotifiedIso = null,
                                history = listOf(newLog) + t.history
                            )
                        } else t
                    })
                }
                taskToComplete = null
            }
        )
    }

    if (showTaskDialog) {
        TaskEditorDialog(
            assets = appData.assets,
            initialAssetId = preselectedAssetForNewTask,
            existingTask = editingTask,
            onDismiss = {
                showTaskDialog = false
                editingTask = null
            },
            onSave = { assetId, title, intervalDays, repeatFromCompletion, dueDateIso, notifyEnabled, notifyDaysBefore ->
                if (notifyEnabled) {
                    requestNotifPermissionIfNeeded()
                }
                val currentEditing = editingTask
                if (currentEditing == null) {
                    val newTask = MaintenanceTask(
                        assetId = assetId,
                        title = title,
                        intervalDays = intervalDays,
                        repeatFromCompletion = repeatFromCompletion,
                        lastCompletedIso = null,
                        nextDueIso = dueDateIso,
                        notifyEnabled = notifyEnabled,
                        notifyDaysBefore = notifyDaysBefore
                    )
                    onUpdateData { data -> data.copy(tasks = data.tasks + newTask) }
                } else {
                    onUpdateData { data ->
                        data.copy(tasks = data.tasks.map { t ->
                            if (t.id == currentEditing.id) {
                                t.copy(
                                    assetId = assetId,
                                    title = title,
                                    intervalDays = intervalDays,
                                    repeatFromCompletion = repeatFromCompletion,
                                    nextDueIso = dueDateIso,
                                    notifyEnabled = notifyEnabled,
                                    notifyDaysBefore = notifyDaysBefore,
                                    lastNotifiedIso = null
                                )
                            } else t
                        })
                    }
                }
                showTaskDialog = false
                editingTask = null
            }
        )
    }

    if (showAddAssetDialog) {
        AddProfileDialog(
            categories = appData.categories,
            selectedCatId = pendingNewProfileCatId ?: appData.categories.firstOrNull()?.id.orEmpty(),
            onSelectCat = { pendingNewProfileCatId = it },
            onAddNewCategory = {
                onCategoryCreatedCallback = { created ->
                    pendingNewProfileCatId = created.id
                }
                showAddCategoryDialog = true
            },
            onDismiss = { showAddAssetDialog = false },
            onAdd = { catId, name ->
                val newAsset = AssetProfile(
                    categoryId = catId,
                    name = name
                )
                onUpdateData { data -> data.copy(assets = data.assets + newAsset) }
                showAddAssetDialog = false
                selectedAssetId = newAsset.id
            }
        )
    }

    editProfileForAsset?.let { asset ->
        EditProfileDialog(
            asset = asset,
            categories = appData.categories,
            onDismiss = { editProfileForAsset = null },
            onSave = { newName, newCategoryId ->
                onUpdateData { data ->
                    data.copy(assets = data.assets.map { a ->
                        if (a.id == asset.id) a.copy(name = newName, categoryId = newCategoryId) else a
                    })
                }
                editProfileForAsset = null
            }
        )
    }

    if (showAddCategoryDialog) {
        AddCategoryDialog(
            onDismiss = {
                showAddCategoryDialog = false
                onCategoryCreatedCallback = null
            },
            onAdd = { name, colorHex ->
                val created = Category(name = name, colorHex = colorHex)
                onUpdateData { data ->
                    data.copy(categories = data.categories + created)
                }
                onCategoryCreatedCallback?.invoke(created)
                onCategoryCreatedCallback = null
                showAddCategoryDialog = false
            }
        )
    }

    if (showSettingsDialog) {
        SettingsDialog(
            hour = appData.notifyHour,
            minute = appData.notifyMinute,
            hasPermission = hasNotifPermission || ReminderScheduler.hasNotificationPermission(context),
            onRequestPermission = { requestNotifPermissionIfNeeded() },
            onSendTest = {
                requestNotifPermissionIfNeeded()
                ReminderScheduler.sendTestNotification(context)
            },
            onSaveTime = { h, m ->
                requestNotifPermissionIfNeeded()
                onUpdateData { data -> data.copy(notifyHour = h, notifyMinute = m) }
                showSettingsDialog = false
            },
            onExportBackup = {
                exportLauncher.launch("upkeep-backup-" + LocalDate.now() + ".json")
            },
            onImportBackup = {
                importLauncher.launch(arrayOf("*/*"))
                showSettingsDialog = false
            },
            onDismiss = { showSettingsDialog = false }
        )
    }

    addSpecForAssetId?.let { assetId ->
        AddSpecDialog(
            onDismiss = { addSpecForAssetId = null },
            onAdd = { label, value ->
                onUpdateData { data ->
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
                onUpdateData { data ->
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
            .background(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun ScheduleScreen(
    data: AppData,
    isCalendarView: Boolean,
    selectedCategoryId: String?,
    onSelectCategory: (String?) -> Unit,
    onAddCategory: () -> Unit,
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
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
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
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                        .clickable(onClick = onAddCategory)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "+",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (isCalendarView) {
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

            val selectedIso = selectedDate.toString()
            val dayTasks = filteredTasks.filter { it.nextDueIso == selectedIso }

            item {
                Text(
                    text = "Due on " + DateHelper.formatDisplay(selectedIso),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }

            if (dayTasks.isEmpty()) {
                item {
                    Text(
                        text = "Nothing due on this day.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            val sorted = filteredTasks.sortedBy { it.nextDueIso }
            val overdue = sorted.filter { DateHelper.daysUntil(it.nextDueIso) < 0 }
            val dueSoon = sorted.filter { DateHelper.daysUntil(it.nextDueIso) in 0..14 }
            val upcoming = sorted.filter { DateHelper.daysUntil(it.nextDueIso) > 14 }

            if (sorted.isEmpty()) {
                item {
                    Text(
                        text = "No reminders yet. Tap + to add one!",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }

            if (overdue.isNotEmpty()) {
                item { SectionHeader("Overdue", Color(0xFFEF4444)) }
                items(overdue, key = { "od_" + it.id }) { task ->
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
                item { SectionHeader("Due in Next 14 Days", Color(0xFFF59E0B)) }
                items(dueSoon, key = { "soon_" + it.id }) { task ->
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
                item { SectionHeader("Upcoming Later", MaterialTheme.colorScheme.onSurfaceVariant) }
                items(upcoming, key = { "up_" + it.id }) { task ->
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
            .background(if (selected) color else MaterialTheme.colorScheme.surface)
            .border(
                1.dp,
                if (selected) color else MaterialTheme.colorScheme.outline,
                RoundedCornerShape(20.dp)
            )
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
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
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
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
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
                        fontSize = 17.sp,
                        color = MaterialTheme.colorScheme.onSurface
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

            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat").forEach { day ->
                    Text(
                        text = day,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center
                    )
                }
            }

            val firstDay = month.atDay(1)
            val startOffset = firstDay.dayOfWeek.value % 7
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
                                        date == today -> MaterialTheme.colorScheme.primaryContainer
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
                                        color = when {
                                            date == selectedDate -> MaterialTheme.colorScheme.onPrimary
                                            date == today -> MaterialTheme.colorScheme.onPrimaryContainer
                                            else -> MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        dotColors.forEach { hex ->
                                            Box(
                                                modifier = Modifier
                                                    .size(5.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (date == selectedDate) MaterialTheme.colorScheme.onPrimary
                                                        else Color(hex)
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
        days < 0 -> "Overdue by " + (-days) + "d"
        days == 0 -> "Due today"
        days == 1 -> "Due tomorrow"
        else -> "Due in " + days + "d (" + DateHelper.formatDisplay(task.nextDueIso) + ")"
    }
    val statusColor = when {
        days < 0 -> Color(0xFFEF4444)
        days <= 7 -> Color(0xFFF59E0B)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val catColor = category?.let { Color(it.colorHex) } ?: MaterialTheme.colorScheme.onSurfaceVariant

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .clickable(onClick = onOpenProfile),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(catColor)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = (asset?.name ?: "Profile") + " • " + (category?.name ?: "General"),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (task.notifyEnabled) {
                    Text(
                        text = if (task.notifyDaysBefore == 0) "🔔 Day of"
                        else "🔔 " + task.notifyDaysBefore + "d before",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = task.title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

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
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = spec.label + ": " + spec.value,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    "Last done: " + DateHelper.formatDisplay(task.lastCompletedIso)
                else
                    "Last done: Never logged",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(10.dp))

            Button(
                onClick = onComplete,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier.height(36.dp)
            ) {
                Text("✓ Mark Done", fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun ProfilesScreen(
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
                    text = "No Profiles yet. Tap + Profile to add a car, furnace, or reference info like shoe sizes.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp)
                )
            }
        }

        data.categories.forEach { cat ->
            val catAssets = data.assets.filter { it.categoryId == cat.id }
            if (catAssets.isNotEmpty()) {
                item(key = "cat_" + cat.id) {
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
                            color = MaterialTheme.colorScheme.onBackground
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
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (asset.specs.isNotEmpty()) {
                                    Text(
                                        text = asset.specs.joinToString(" • ") { it.label + ": " + it.value },
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (taskCount > 0) {
                                    val word = if (taskCount == 1) "reminder" else "reminders"
                                    Text(
                                        text = taskCount.toString() + " " + word,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text("›", fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    onEditProfile: () -> Unit,
    onEditNotes: () -> Unit,
    onAddSpec: () -> Unit,
    onDeleteSpec: (String) -> Unit,
    onCompleteTask: (MaintenanceTask) -> Unit,
    onEditTask: (MaintenanceTask) -> Unit,
    onDeleteTask: (String) -> Unit,
    onDeleteAsset: () -> Unit
) {
    var confirmDeleteAsset by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 90.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onEditProfile)
                                .padding(vertical = 4.dp, horizontal = 2.dp)
                        ) {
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
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Edit",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        TextButton(onClick = onAddSpec) {
                            Text("+ Add Spec")
                        }
                    }

                    Text(
                        "Specs & Info",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    if (asset.specs.isEmpty()) {
                        Text(
                            text = "No specs yet (e.g., Oil Type, Shoe Size, Filter Size).",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                    Text(
                                        spec.label,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        spec.value,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                TextButton(onClick = { onDeleteSpec(spec.id) }) {
                                    Text("Remove", fontSize = 12.sp, color = Color(0xFFEF4444))
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Notes",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        TextButton(onClick = onEditNotes) {
                            Text("Edit Notes")
                        }
                    }
                    Text(
                        text = asset.notes.ifBlank { "Tap 'Edit Notes' to add details..." },
                        fontSize = 14.sp,
                        color = if (asset.notes.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        item {
            Text(
                "Reminders & History",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        if (tasks.isEmpty()) {
            item {
                Text(
                    "No reminders",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(tasks, key = { it.id }) { task ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            task.title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { onEditTask(task) }) {
                            Text("Edit", fontSize = 12.sp)
                        }
                        TextButton(onClick = { onDeleteTask(task.id) }) {
                            Text("Delete", color = Color(0xFFEF4444), fontSize = 12.sp)
                        }
                    }
                    Text(
                        text = "Every " + task.intervalDays + " days • Next due: " + DateHelper.formatDisplay(task.nextDueIso),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (task.notifyEnabled) {
                            if (task.notifyDaysBefore == 0) "🔔 Alert on due date"
                            else "🔔 Alert " + task.notifyDaysBefore + " days before"
                        } else {
                            "🔕 Notifications off"
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        Text(
                            "Past Completions:",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        task.history.take(5).forEach { log ->
                            val noteSuffix = if (log.note.isNotBlank()) " — " + log.note else ""
                            Text(
                                text = "• " + DateHelper.formatDisplay(log.dateIso) + noteSuffix,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface,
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
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFEF4444))
            ) {
                Text("Delete This Profile & Reminders")
            }
        }
    }

    if (confirmDeleteAsset) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAsset = false },
            title = { Text("Delete " + asset.name + "?") },
            text = { Text("This will remove this profile, all its specs, and its reminders.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteAsset = false
                    onDeleteAsset()
                }) { Text("Delete", color = Color(0xFFEF4444)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAsset = false }) { Text("Cancel") }
            }
        )
    }
}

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
        title = { Text("Complete: " + task.title) },
        text = {
            Column {
                Text(
                    "Next due date will be " + DateHelper.formatDisplay(nextDate) + ".",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskEditorDialog(
    assets: List<AssetProfile>,
    initialAssetId: String?,
    existingTask: MaintenanceTask?,
    onDismiss: () -> Unit,
    onSave: (
        assetId: String,
        title: String,
        intervalDays: Int,
        repeatFromCompletion: Boolean,
        dueDateIso: String,
        notifyEnabled: Boolean,
        notifyDaysBefore: Int
    ) -> Unit
) {
    var selectedAssetId by remember {
        mutableStateOf(existingTask?.assetId ?: initialAssetId ?: assets.firstOrNull()?.id.orEmpty())
    }
    var title by remember { mutableStateOf(existingTask?.title ?: "") }
    var intervalText by remember { mutableStateOf((existingTask?.intervalDays ?: 90).toString()) }
    var selectedDueDate by remember {
        mutableStateOf(
            existingTask?.let { runCatching { LocalDate.parse(it.nextDueIso) }.getOrNull() }
                ?: LocalDate.now().plusDays(90)
        )
    }
    var showDatePicker by remember { mutableStateOf(false) }
    var repeatFromCompletion by remember { mutableStateOf(existingTask?.repeatFromCompletion ?: true) }
    var notifyEnabled by remember { mutableStateOf(existingTask?.notifyEnabled ?: true) }
    var notifyDaysText by remember { mutableStateOf((existingTask?.notifyDaysBefore ?: 1).toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existingTask == null) "New Reminder" else "Edit Reminder") },
        text = {
            if (assets.isEmpty()) {
                Text("Please add a Profile in the 'Profiles' tab first!")
            } else {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("For Profile:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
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

                    Column {
                        Text(
                            text = if (existingTask == null) "First Due Date:" else "Next Due Date:",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = { showDatePicker = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("📅  " + DateHelper.formatDisplay(selectedDueDate.toString()))
                        }
                    }

                    OutlinedTextField(
                        value = intervalText,
                        onValueChange = { intervalText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Repeat every (days)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(30 to "1 mo", 90 to "3 mo", 180 to "6 mo", 365 to "1 yr").forEach { (d, lbl) ->
                            OutlinedButton(
                                onClick = { intervalText = d.toString() },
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

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Push Notification Alert", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Switch(
                            checked = notifyEnabled,
                            onCheckedChange = { notifyEnabled = it }
                        )
                    }

                    if (notifyEnabled) {
                        OutlinedTextField(
                            value = notifyDaysText,
                            onValueChange = { notifyDaysText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Alert me X days before due date") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(0 to "Day of", 1 to "1d before", 3 to "3d before", 7 to "1 wk before").forEach { (d, lbl) ->
                                OutlinedButton(
                                    onClick = { notifyDaysText = d.toString() },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Text(lbl, fontSize = 11.sp)
                                }
                            }
                        }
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
                        val leadDays = notifyDaysText.toIntOrNull()?.coerceAtLeast(0) ?: 1
                        onSave(
                            selectedAssetId,
                            title.trim(),
                            interval,
                            repeatFromCompletion,
                            selectedDueDate.toString(),
                            notifyEnabled,
                            leadDays
                        )
                    }
                ) { Text("Save") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showDatePicker) {
        val initialMillis = selectedDueDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        selectedDueDate = Instant.ofEpochMilli(millis)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate()
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
fun AddProfileDialog(
    categories: List<Category>,
    selectedCatId: String,
    onSelectCat: (String) -> Unit,
    onAddNewCategory: () -> Unit,
    onDismiss: () -> Unit,
    onAdd: (categoryId: String, name: String) -> Unit
) {
    var name by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Category:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    categories.forEach { cat ->
                        CategoryFilterChip(
                            name = cat.name,
                            color = Color(cat.colorHex),
                            selected = selectedCatId == cat.id,
                            onClick = { onSelectCat(cat.id) }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                            .clickable(onClick = onAddNewCategory)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Profile Name (e.g. Shoes, 2020 Car)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && selectedCatId.isNotBlank(),
                onClick = { onAdd(selectedCatId, name.trim()) }
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun EditProfileDialog(
    asset: AssetProfile,
    categories: List<Category>,
    onDismiss: () -> Unit,
    onSave: (name: String, categoryId: String) -> Unit
) {
    var name by remember { mutableStateOf(asset.name) }
    var selectedCatId by remember { mutableStateOf(asset.categoryId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    label = { Text("Profile Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && selectedCatId.isNotBlank(),
                onClick = { onSave(name.trim(), selectedCatId) }
            ) { Text("Save") }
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
                                    color = if (selectedColor == hex) MaterialTheme.colorScheme.onSurface else Color.Transparent,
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
fun SettingsDialog(
    hour: Int,
    minute: Int,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onSendTest: () -> Unit,
    onSaveTime: (Int, Int) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedHour by remember { mutableIntStateOf(hour) }
    var selectedMinute by remember { mutableIntStateOf(minute) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings & Backup") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Notifications", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                if (!hasPermission) {
                    Text(
                        "Notification permission is currently off.",
                        fontSize = 12.sp,
                        color = Color(0xFFEF4444)
                    )
                    Button(onClick = onRequestPermission, modifier = Modifier.fillMaxWidth()) {
                        Text("Allow Notifications")
                    }
                } else {
                    Text(
                        "Notifications are enabled on this phone.",
                        fontSize = 12.sp,
                        color = Color(0xFF16A34A)
                    )
                }

                Text("Daily alert check time:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                val presets = listOf(
                    (8 to 0) to "8:00 AM",
                    (9 to 0) to "9:00 AM",
                    (12 to 0) to "12:00 PM",
                    (18 to 0) to "6:00 PM"
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { (timePair, label) ->
                        val isSelected = selectedHour == timePair.first && selectedMinute == timePair.second
                        CategoryFilterChip(
                            name = label,
                            color = MaterialTheme.colorScheme.primary,
                            selected = isSelected,
                            onClick = {
                                selectedHour = timePair.first
                                selectedMinute = timePair.second
                            }
                        )
                    }
                }

                OutlinedButton(onClick = onSendTest, modifier = Modifier.fillMaxWidth()) {
                    Text("Send Test Notification Now")
                }

                HorizontalDivider()

                Text("Backup & Restore", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Save all profiles, specs, notes, and reminders to a file on your phone.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onExportBackup, modifier = Modifier.fillMaxWidth()) {
                    Text("Export Backup (.json)")
                }
                OutlinedButton(onClick = onImportBackup, modifier = Modifier.fillMaxWidth()) {
                    Text("Import Backup (.json)")
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSaveTime(selectedHour, selectedMinute) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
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
                    label = { Text("Label (e.g. Oil Type, Shoe Size)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("Value (e.g. 0W-20, 10.5)") },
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
