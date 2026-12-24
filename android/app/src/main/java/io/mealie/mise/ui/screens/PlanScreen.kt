package io.mealie.mise.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import io.mealie.mise.data.api.SmartFillSuggestionDto
import io.mealie.mise.data.local.CachedMealPlanEntity
import io.mealie.mise.data.local.CachedRecipeEntity
import io.mealie.mise.ui.MiseViewModel
import io.mealie.mise.ui.rememberToday
import io.mealie.mise.ui.theme.MiseCard
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.roundToInt

// ───────────────────────────── Model ─────────────────────────────

private enum class PlanView(val label: String) { Day("Day"), Week("Week"), Month("Month") }

/** Weeks run Sunday → Saturday everywhere in the planner (month grid, week columns, mini-month). */
private val WEEK_START: DayOfWeek = DayOfWeek.SUNDAY
private val SUNDAY_WEEKS: WeekFields = WeekFields.of(WEEK_START, 1)

private val MEAL_TYPES = listOf("breakfast", "lunch", "dinner", "side", "snack", "dessert", "drink")

private fun mealTypeRank(type: String): Int = MEAL_TYPES.indexOf(type.lowercase()).let { if (it < 0) 99 else it }

private fun LocalDate.startOfWeek(): LocalDate {
    val offset = (dayOfWeek.value - WEEK_START.value + 7) % 7
    return minusDays(offset.toLong())
}

private fun YearMonth.gridStart(): LocalDate = atDay(1).startOfWeek()
private fun YearMonth.gridWeeks(): List<LocalDate> {
    val last = atEndOfMonth()
    val weeks = mutableListOf<LocalDate>()
    var start = gridStart()
    while (!start.isAfter(last)) {
        weeks += start
        start = start.plusWeeks(1)
    }
    return weeks
}

private fun visibleRange(view: PlanView, anchor: LocalDate): Pair<LocalDate, LocalDate> = when (view) {
    PlanView.Day -> anchor to anchor
    PlanView.Week -> anchor.startOfWeek().let { it to it.plusDays(6) }
    PlanView.Month -> YearMonth.from(anchor).let { it.atDay(1) to it.atEndOfMonth() }
}

private val fmtMonthTitle = DateTimeFormatter.ofPattern("MMMM yyyy")
private val fmtDayTitle = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")
private val fmtMonthDay = DateTimeFormatter.ofPattern("MMM d")
private val fmtShortDay = DateTimeFormatter.ofPattern("EEE, MMM d")

private fun rangeTitle(view: PlanView, anchor: LocalDate): String = when (view) {
    PlanView.Day -> anchor.format(fmtDayTitle)
    PlanView.Month -> anchor.format(fmtMonthTitle)
    PlanView.Week -> {
        val start = anchor.startOfWeek()
        val end = start.plusDays(6)
        if (start.month == end.month) "${start.format(fmtMonthDay)} – ${end.dayOfMonth}"
        else "${start.format(fmtMonthDay)} – ${end.format(fmtMonthDay)}"
    }
}

private fun dayLabel(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "Today · ${day.format(fmtShortDay)}"
    today.plusDays(1) -> "Tomorrow · ${day.format(fmtShortDay)}"
    else -> day.format(fmtShortDay)
}

private fun weekdayShort(day: DayOfWeek): String = day.getDisplayName(TextStyle.SHORT, Locale.getDefault()).uppercase()

// ─────────────────────────── Drag & drop ───────────────────────────

private sealed interface PlanDragPayload {
    val title: String
    val recipeId: String?
    val image: String?

    data class Queue(val recipe: CachedRecipeEntity) : PlanDragPayload {
        override val title get() = recipe.name
        override val recipeId get() = recipe.id
        override val image get() = recipe.imageVersion
    }

    data class Planned(val entry: CachedMealPlanEntity) : PlanDragPayload {
        override val title get() = entry.title
        override val recipeId get() = entry.recipeId
        override val image get() = entry.recipeImage
    }
}

private class OffsetRef(var value: Offset = Offset.Zero)

/**
 * One drag at a time, hoisted to the planner root. Every day cell / column / mini-month day registers
 * its window bounds as a drop target; the pointer is tracked in window coordinates and hit-tested
 * against those bounds, so the source and target can live in different scroll containers.
 */
@Stable
private class PlanDragState {
    var payload by mutableStateOf<PlanDragPayload?>(null)
        private set
    var pointer by mutableStateOf(Offset.Zero)
    private val targets = HashMap<String, Pair<LocalDate, Rect>>()

    val hoverDate: LocalDate? by derivedStateOf {
        val p = pointer
        if (payload == null) null
        else targets.values.firstOrNull { (_, rect) -> rect.contains(p) }?.first
    }

    fun isHovering(date: LocalDate): Boolean = payload != null && hoverDate == date

    fun register(key: String, date: LocalDate, rect: Rect) {
        targets[key] = date to rect
    }

    fun unregister(key: String) {
        targets.remove(key)
    }

    fun start(p: PlanDragPayload, at: Offset) {
        pointer = at
        payload = p
    }

    fun drop(onDrop: (PlanDragPayload, LocalDate) -> Unit) {
        val p = payload
        val d = hoverDate
        payload = null
        if (p != null && d != null) onDrop(p, d)
    }

    fun cancel() {
        payload = null
    }
}

/** Registers this node as a drop target for [date]; bounds are removed when it leaves composition. */
@Composable
private fun Modifier.planDropTarget(drag: PlanDragState, zone: String, date: LocalDate): Modifier {
    val k = "$zone:$date"
    DisposableEffect(k) { onDispose { drag.unregister(k) } }
    return this.onGloballyPositioned { drag.register(k, date, it.boundsInWindow()) }
}

/** Long-press then drag; taps and scrolling on the parent keep working because nothing starts before the long press. */
@Composable
private fun Modifier.planDragSource(
    drag: PlanDragState,
    id: String,
    payload: PlanDragPayload,
    onDrop: (PlanDragPayload, LocalDate) -> Unit,
): Modifier {
    val origin = remember { OffsetRef() }
    val currentPayload by rememberUpdatedState(payload)
    val currentOnDrop by rememberUpdatedState(onDrop)
    val haptic = LocalHapticFeedback.current
    return this
        .onGloballyPositioned { origin.value = it.positionInWindow() }
        .pointerInput(id) {
            detectDragGesturesAfterLongPress(
                onDragStart = { offset ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    drag.start(currentPayload, origin.value + offset)
                },
                onDragEnd = { drag.drop(currentOnDrop) },
                onDragCancel = { drag.cancel() },
                onDrag = { change, amount ->
                    change.consume()
                    drag.pointer += amount
                },
            )
        }
}

private class PlanActions(
    val today: LocalDate,
    val drag: PlanDragState,
    val imageUrl: (String?, String?) -> String?,
    val openMeal: (CachedMealPlanEntity) -> Unit,
    val deleteMeal: (CachedMealPlanEntity) -> Unit,
    val checkIn: (CachedMealPlanEntity) -> Unit,
    val openDay: (LocalDate) -> Unit,
    val addOn: (LocalDate) -> Unit,
    val onDrop: (PlanDragPayload, LocalDate) -> Unit,
)

// ───────────────────────────── Screen ─────────────────────────────

@Composable
fun PlanScreen(
    viewModel: MiseViewModel,
    isExpanded: Boolean = false,
) {
    val mealPlans by viewModel.mealPlans.collectAsState()
    val recipes by viewModel.recipes.collectAsState()
    val smartFillResult by viewModel.smartFillResult.collectAsState()
    val smartFillLoading by viewModel.smartFillLoading.collectAsState()

    val today = rememberToday()
    var view by rememberSaveable { mutableStateOf(PlanView.Week) }
    var anchor by rememberSaveable { mutableStateOf(today) }
    var miniMonth by remember { mutableStateOf(YearMonth.from(today)) }
    LaunchedEffect(anchor) { miniMonth = YearMonth.from(anchor) }
    var calendarOpen by rememberSaveable { mutableStateOf(false) }

    var addDate by remember { mutableStateOf<LocalDate?>(null) }
    var assignRecipe by remember { mutableStateOf<CachedRecipeEntity?>(null) }
    var checkInMeal by remember { mutableStateOf<CachedMealPlanEntity?>(null) }
    var showSmartFill by remember { mutableStateOf(false) }

    val queue = remember(recipes) { recipes.filter { it.wantToTry } }
    val mealsByDate = remember(mealPlans) {
        mealPlans.groupBy { it.date }.mapValues { (_, list) ->
            list.sortedWith(compareBy({ mealTypeRank(it.entryType) }, { it.id }))
        }
    }

    // Make sure whatever the planner shows (incl. the month grid's spill-over days) is loaded.
    val (rangeStart, rangeEnd) = visibleRange(view, anchor)
    val fetchStart = if (view == PlanView.Month) YearMonth.from(anchor).gridStart() else rangeStart
    val fetchEnd = if (view == PlanView.Month) YearMonth.from(anchor).gridWeeks().last().plusDays(6) else rangeEnd
    LaunchedEffect(fetchStart, fetchEnd) { viewModel.ensureMealPlanRange(fetchStart, fetchEnd) }
    LaunchedEffect(miniMonth) {
        viewModel.ensureMealPlanRange(miniMonth.gridStart(), miniMonth.gridWeeks().last().plusDays(6))
    }

    val drag = remember { PlanDragState() }
    DisposableEffect(Unit) { onDispose { drag.cancel() } }

    val actions = PlanActions(
        today = today,
        drag = drag,
        imageUrl = { id, v -> viewModel.imageUrl(id, v) },
        openMeal = { e -> e.recipeSlug?.takeIf { it.isNotBlank() }?.let { viewModel.openRecipe(it) } },
        deleteMeal = { e -> viewModel.deleteMealPlan(e.id) },
        checkIn = { e -> checkInMeal = e },
        openDay = { d ->
            anchor = d
            view = PlanView.Day
        },
        addOn = { d -> addDate = d },
        onDrop = { p, d ->
            when (p) {
                is PlanDragPayload.Queue -> viewModel.planFromQueue(p.recipe, d.toString(), "dinner")
                is PlanDragPayload.Planned -> viewModel.moveMealPlan(p.entry, d.toString())
            }
        },
    )

    fun step(dir: Long) {
        anchor = when (view) {
            PlanView.Day -> anchor.plusDays(dir)
            PlanView.Week -> anchor.plusWeeks(dir)
            PlanView.Month -> anchor.plusMonths(dir)
        }
    }

    // ── Dialogs ──
    checkInMeal?.let { meal ->
        CookedCheckInDialog(
            meal = meal,
            onDismiss = { checkInMeal = null },
            onSave = { rating, note ->
                viewModel.markMealPlanCooked(meal.id, meal.recipeSlug, rating, note)
                checkInMeal = null
            },
        )
    }
    addDate?.let { date ->
        AddToPlanDialog(
            initialDate = date,
            recipes = recipes,
            imageUrl = actions.imageUrl,
            onDismiss = { addDate = null },
            onAdd = { d, type, rec ->
                viewModel.addMealPlan(d.toString(), type, rec.id, rec.name)
                addDate = null
            },
        )
    }
    assignRecipe?.let { rec ->
        QueueAssignDialog(
            recipe = rec,
            initialDate = anchor,
            today = today,
            onDismiss = { assignRecipe = null },
            onOpen = {
                assignRecipe = null
                viewModel.openRecipe(rec.slug)
            },
            onAssign = { d, type ->
                viewModel.planFromQueue(rec, d.toString(), type)
                assignRecipe = null
            },
        )
    }
    if (showSmartFill) {
        SmartFillDialog(
            loading = smartFillLoading,
            suggestions = smartFillResult?.suggestions.orEmpty(),
            onAdd = { date, recipeId, name -> viewModel.addMealPlan(date, "dinner", recipeId, name) },
            onDismiss = { showSmartFill = false },
        )
    }

    // ── Layout ──
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootOrigin = it.positionInWindow() },
    ) {
        // Z Fold unfolded portrait leaves ~600dp after the nav rail, so size the sidebar and pick
        // the toolbar / month density from the space actually available, not just isExpanded.
        val sidebarWidth = if (maxWidth >= 840.dp) 300.dp else 248.dp
        val mainWidth = if (isExpanded) maxWidth - sidebarWidth - 12.dp else maxWidth
        val singleRowToolbar = isExpanded && maxWidth >= 860.dp
        val compactMonth = mainWidth / 7 < 88.dp
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PlanToolbar(
                singleRow = singleRowToolbar,
                title = rangeTitle(view, anchor),
                view = view,
                calendarOpen = calendarOpen,
                onToday = { anchor = today },
                onPrev = { step(-1) },
                onNext = { step(1) },
                onTitle = { calendarOpen = !calendarOpen },
                onView = { view = it },
                onAdd = { addDate = anchor },
                onSmartFill = {
                    showSmartFill = true
                    viewModel.runSmartFill()
                },
            )

            val miniCalendar: @Composable (Modifier) -> Unit = { mod ->
                MiniMonthCalendar(
                    modifier = mod,
                    month = miniMonth,
                    onMonthChange = { miniMonth = it },
                    selection = rangeStart to rangeEnd,
                    singleDay = if (view == PlanView.Day) anchor else null,
                    mealDates = mealsByDate.keys,
                    actions = actions,
                    onPickDay = { d ->
                        anchor = d
                        view = PlanView.Day
                        if (!isExpanded) calendarOpen = false
                    },
                    onPickWeek = { d ->
                        anchor = d
                        view = PlanView.Week
                        if (!isExpanded) calendarOpen = false
                    },
                )
            }

            val mainContent: @Composable (Modifier) -> Unit = { mod ->
                Box(modifier = mod) {
                    when (view) {
                        PlanView.Day -> DayView(
                            day = anchor,
                            meals = mealsByDate[anchor.toString()].orEmpty(),
                            recipes = recipes,
                            isExpanded = isExpanded,
                            actions = actions,
                            onQuickAdd = { type, rec -> viewModel.addMealPlan(anchor.toString(), type, rec.id, rec.name) },
                        )
                        PlanView.Week -> if (isExpanded) {
                            WeekColumns(anchor.startOfWeek(), mealsByDate, actions)
                        } else {
                            WeekAgenda(anchor.startOfWeek(), mealsByDate, actions)
                        }
                        PlanView.Month -> MonthGrid(YearMonth.from(anchor), mealsByDate, compact = compactMonth, actions = actions)
                    }
                }
            }

            if (isExpanded) {
                Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(
                        modifier = Modifier
                            .width(sidebarWidth)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        miniCalendar(Modifier.fillMaxWidth())
                        UnassignedQueueSidebar(
                            queue = queue,
                            anchor = anchor,
                            actions = actions,
                            onAssign = { assignRecipe = it },
                            onQuickAssign = { rec -> viewModel.planFromQueue(rec, anchor.toString(), "dinner") },
                            onRemove = { rec -> viewModel.toggleWantToTry(rec.slug, true) },
                        )
                    }
                    mainContent(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                AnimatedVisibility(visible = calendarOpen, enter = expandVertically(), exit = shrinkVertically()) {
                    miniCalendar(Modifier.fillMaxWidth())
                }
                if (queue.isNotEmpty()) {
                    UnassignedQueueStrip(
                        queue = queue,
                        actions = actions,
                        onAssign = { assignRecipe = it },
                    )
                }
                mainContent(Modifier.fillMaxWidth().weight(1f))
            }
        }

        // Drag ghost, drawn above everything and offset from the finger so the target stays visible.
        drag.payload?.let { p ->
            val density = LocalDensity.current
            val dx = with(density) { 24.dp.toPx() }
            val dy = with(density) { 72.dp.toPx() }
            val hover = drag.hoverDate
            Surface(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (drag.pointer.x - rootOrigin.x - dx).roundToInt(),
                            (drag.pointer.y - rootOrigin.y - dy).roundToInt(),
                        )
                    }
                    .widthIn(max = 240.dp),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                shadowElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlanThumb(actions.imageUrl(p.recipeId, p.image), p.title, 36.dp)
                    Column {
                        MonoLabel(
                            text = if (hover != null) "→ ${hover.format(fmtShortDay).uppercase()}" else "DROP ON A DAY",
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            p.title,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Toolbar ─────────────────────────────

@Composable
private fun PlanToolbar(
    singleRow: Boolean,
    title: String,
    view: PlanView,
    calendarOpen: Boolean,
    onToday: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onTitle: () -> Unit,
    onView: (PlanView) -> Unit,
    onAdd: () -> Unit,
    onSmartFill: () -> Unit,
) {
    val compactPad = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
    val nav: @Composable () -> Unit = {
        OutlinedButton(onClick = onToday, contentPadding = compactPad, shape = RoundedCornerShape(8.dp)) {
            Text("Today", style = MaterialTheme.typography.labelLarge)
        }
        IconButton(onClick = onPrev, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous")
        }
        IconButton(onClick = onNext, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Outlined.ChevronRight, contentDescription = "Next")
        }
    }
    val addButton: @Composable (String) -> Unit = { label ->
        Button(onClick = onAdd, contentPadding = compactPad, shape = RoundedCornerShape(8.dp)) {
            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
    val smartFillButton: @Composable () -> Unit = {
        FilledTonalButton(onClick = onSmartFill, contentPadding = compactPad, shape = RoundedCornerShape(8.dp)) {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Smart Fill", style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }

    if (singleRow) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            nav()
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            ViewToggle(view, onView)
            addButton("Add to Plan")
            smartFillButton()
        }
    } else {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 480.dp
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                nav()
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onTitle)
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Icon(
                        if (calendarOpen) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (calendarOpen) "Hide calendar" else "Show calendar",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (wide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ViewToggle(view, onView, Modifier.weight(1f), fill = true)
                    addButton("Add to Plan")
                    smartFillButton()
                }
            } else {
                ViewToggle(view, onView, Modifier.fillMaxWidth(), fill = true)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onAdd,
                        contentPadding = compactPad,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add to Plan", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                    }
                    FilledTonalButton(
                        onClick = onSmartFill,
                        contentPadding = compactPad,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Smart Fill", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                    }
                }
            }
            }
        }
    }
}

/** Hand-rolled Day | Week | Month segmented toggle (flat, 1dp outline, Persimmon selection). */
@Composable
private fun ViewToggle(view: PlanView, onView: (PlanView) -> Unit, modifier: Modifier = Modifier, fill: Boolean = false) {
    val outline = MaterialTheme.colorScheme.outline
    Row(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, outline, RoundedCornerShape(8.dp)),
    ) {
        PlanView.entries.forEachIndexed { idx, v ->
            val selected = v == view
            if (idx > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(outline))
            Box(
                modifier = Modifier
                    .then(if (fill) Modifier.weight(1f) else Modifier.widthIn(min = 56.dp))
                    .fillMaxHeight()
                    .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable { onView(v) }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    v.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

// ─────────────────────────── Mini-month ───────────────────────────

@Composable
private fun MiniMonthCalendar(
    modifier: Modifier,
    month: YearMonth,
    onMonthChange: (YearMonth) -> Unit,
    selection: Pair<LocalDate, LocalDate>,
    singleDay: LocalDate?,
    mealDates: Set<String>,
    actions: PlanActions,
    onPickDay: (LocalDate) -> Unit,
    onPickWeek: (LocalDate) -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    MiseCard(modifier = modifier, padding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonoLabel(
                text = month.atDay(1).format(fmtMonthTitle).uppercase(),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            IconButton(onClick = { onMonthChange(month.minusMonths(1)) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous month", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { onMonthChange(month.plusMonths(1)) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Outlined.ChevronRight, contentDescription = "Next month", modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth()) {
            Box(Modifier.width(22.dp))
            (0..6).forEach { i ->
                Text(
                    WEEK_START.plus(i.toLong()).getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        month.gridWeeks().forEach { weekStart ->
            key(weekStart) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val weekSelected = !selection.first.isAfter(weekStart) && !selection.second.isBefore(weekStart.plusDays(6)) &&
                        selection.first != selection.second
                    Box(
                        modifier = Modifier
                            .width(22.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { onPickWeek(weekStart) }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            weekStart.get(SUNDAY_WEEKS.weekOfWeekBasedYear()).toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            color = if (weekSelected) primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                    }
                    (0..6).forEach { i ->
                        val day = weekStart.plusDays(i.toLong())
                        key(day) {
                            MiniDay(
                                day = day,
                                inMonth = YearMonth.from(day) == month,
                                inRange = !day.isBefore(selection.first) && !day.isAfter(selection.second),
                                isSingle = day == singleDay,
                                hasMeals = day.toString() in mealDates,
                                actions = actions,
                                onClick = { onPickDay(day) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.MiniDay(
    day: LocalDate,
    inMonth: Boolean,
    inRange: Boolean,
    isSingle: Boolean,
    hasMeals: Boolean,
    actions: PlanActions,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val hovering = actions.drag.isHovering(day)
    val isToday = day == actions.today
    Box(
        modifier = Modifier
            .weight(1f)
            .aspectRatio(1f)
            .planDropTarget(actions.drag, "mini", day)
            .background(
                when {
                    hovering -> primary.copy(alpha = 0.28f)
                    inRange && !isSingle -> primary.copy(alpha = 0.12f)
                    else -> Color.Transparent
                },
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (isSingle) primary else Color.Transparent)
                .then(if (isToday && !isSingle) Modifier.border(1.dp, primary, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                day.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isToday || isSingle) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    isSingle -> MaterialTheme.colorScheme.onPrimary
                    isToday -> primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.alpha(if (inMonth) 1f else 0.4f),
            )
        }
        if (hasMeals) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 2.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(if (isSingle) primary else primary.copy(alpha = if (inMonth) 1f else 0.5f)),
            )
        }
    }
}

// ─────────────────────────── Unassigned queue ───────────────────────────

@Composable
private fun UnassignedQueueSidebar(
    queue: List<CachedRecipeEntity>,
    anchor: LocalDate,
    actions: PlanActions,
    onAssign: (CachedRecipeEntity) -> Unit,
    onQuickAssign: (CachedRecipeEntity) -> Unit,
    onRemove: (CachedRecipeEntity) -> Unit,
) {
    MiseCard(modifier = Modifier.fillMaxWidth(), padding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonoLabel("UNASSIGNED (${queue.size})", color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            MonoLabel("HOLD & DRAG", bold = false)
        }
        Spacer(Modifier.height(6.dp))
        if (queue.isEmpty()) {
            Text(
                "Mark recipes as Want to Try and they'll queue here, ready to drop onto a day.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val quickLabel = "+ ${anchor.format(fmtMonthDay)}"
        queue.forEach { rec ->
            key(rec.id) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onAssign(rec) }
                        .planDragSource(actions.drag, "queue-${rec.id}", PlanDragPayload.Queue(rec), actions.onDrop)
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlanThumb(actions.imageUrl(rec.id, rec.imageVersion), rec.name, 36.dp)
                    Text(
                        rec.name,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                        color = Color.Transparent,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onQuickAssign(rec) },
                    ) {
                        Text(
                            quickLabel,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(onClick = { onRemove(rec) }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Remove from queue", modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun UnassignedQueueStrip(
    queue: List<CachedRecipeEntity>,
    actions: PlanActions,
    onAssign: (CachedRecipeEntity) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonoLabel("UNASSIGNED (${queue.size})", color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            MonoLabel("TAP TO PLAN · HOLD TO DRAG", bold = false)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(queue, key = { it.id }) { rec ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .width(150.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onAssign(rec) }
                        .planDragSource(actions.drag, "queue-${rec.id}", PlanDragPayload.Queue(rec), actions.onDrop),
                ) {
                    Row(
                        modifier = Modifier.padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PlanThumb(actions.imageUrl(rec.id, rec.imageVersion), rec.name, 36.dp)
                        Text(
                            rec.name,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Day view ─────────────────────────────

@Composable
private fun DayView(
    day: LocalDate,
    meals: List<CachedMealPlanEntity>,
    recipes: List<CachedRecipeEntity>,
    isExpanded: Boolean,
    actions: PlanActions,
    onQuickAdd: (String, CachedRecipeEntity) -> Unit,
) {
    var search by remember(day) { mutableStateOf("") }
    var mealType by remember { mutableStateOf("dinner") }
    val matches = remember(recipes, search) {
        if (search.isBlank()) emptyList() else recipes.filter { it.name.contains(search.trim(), ignoreCase = true) }.take(6)
    }
    val hovering = actions.drag.isHovering(day)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .planDropTarget(actions.drag, "day", day)
            .clip(RoundedCornerShape(12.dp))
            .then(
                if (hovering) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier,
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonoLabel(
                    dayLabel(day, actions.today).uppercase(),
                    color = if (day == actions.today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                MonoLabel("${meals.size} PLANNED", bold = false)
            }
        }
        item {
            MiseCard(modifier = Modifier.fillMaxWidth(), padding = 10.dp) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("+ Add a meal") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (search.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    MealTypeChips(mealType) { mealType = it }
                    Spacer(Modifier.height(4.dp))
                    if (matches.isEmpty()) {
                        Text(
                            "No recipes match “${search.trim()}”",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(4.dp),
                        )
                    }
                    matches.forEach { rec ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    onQuickAdd(mealType, rec)
                                    search = ""
                                }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PlanThumb(actions.imageUrl(rec.id, rec.imageVersion), rec.name, 32.dp)
                            Text(rec.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.Outlined.Add, contentDescription = "Add", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        if (meals.isEmpty()) {
            item {
                MiseCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Nothing planned. Search above, tap + Add to Plan, or drag a recipe from the queue onto this day.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(meals, key = { it.id }) { entry ->
            DayMealCard(entry, imageHeight = if (isExpanded) 200.dp else 160.dp, actions = actions)
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun DayMealCard(entry: CachedMealPlanEntity, imageHeight: Dp, actions: PlanActions) {
    val img = actions.imageUrl(entry.recipeId, entry.recipeImage)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !entry.recipeSlug.isNullOrBlank()) { actions.openMeal(entry) }
            .planDragSource(actions.drag, "meal-${entry.id}", PlanDragPayload.Planned(entry), actions.onDrop),
    ) {
        Column {
            if (img != null) {
                AsyncImage(
                    model = img,
                    contentDescription = entry.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(imageHeight),
                )
            }
            Row(
                modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    MonoLabel(entry.entryType.uppercase() + if (entry.cooked) " · COOKED" else "", color = MaterialTheme.colorScheme.primary)
                    Text(
                        entry.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { actions.checkIn(entry) }) {
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = "Mark cooked",
                        tint = if (entry.cooked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { actions.deleteMeal(entry) }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Remove from plan")
                }
            }
        }
    }
}

// ───────────────────────────── Week view ─────────────────────────────

/** Unfolded: seven side-by-side day columns, each a drop target. */
@Composable
private fun WeekColumns(
    weekStart: LocalDate,
    mealsByDate: Map<String, List<CachedMealPlanEntity>>,
    actions: PlanActions,
) {
    val outline = MaterialTheme.colorScheme.outline
    val primary = MaterialTheme.colorScheme.primary
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    // Columns never get narrower than 112dp; on a narrow unfolded screen the week scrolls sideways
    // (off-screen columns are clipped out of hit-testing by boundsInWindow).
    val minCol = 112.dp
    val scrolls = (maxWidth - 36.dp) / 7 < minCol
    Row(
        modifier = Modifier
            .fillMaxSize()
            .then(if (scrolls) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        (0..6).forEach { i ->
            val day = weekStart.plusDays(i.toLong())
            key(day) {
                val meals = mealsByDate[day.toString()].orEmpty()
                val hovering = actions.drag.isHovering(day)
                val isToday = day == actions.today
                Column(
                    modifier = Modifier
                        .then(if (scrolls) Modifier.width(minCol) else Modifier.weight(1f))
                        .fillMaxHeight()
                        .planDropTarget(actions.drag, "week", day)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (hovering) primary.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface)
                        .border(
                            if (hovering) 2.dp else 1.dp,
                            if (hovering) primary else outline,
                            RoundedCornerShape(10.dp),
                        ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { actions.openDay(day) }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        MonoLabel(weekdayShort(day.dayOfWeek), color = if (isToday) primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(if (isToday) primary else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                day.dayOfMonth.toString(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(outline))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(5.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        meals.forEach { entry ->
                            key(entry.id) { WeekMealTile(entry, actions) }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { actions.addOn(day) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Outlined.Add,
                                contentDescription = "Add meal on ${day.format(fmtShortDay)}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun WeekMealTile(entry: CachedMealPlanEntity, actions: PlanActions) {
    val img = actions.imageUrl(entry.recipeId, entry.recipeImage)
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = !entry.recipeSlug.isNullOrBlank()) { actions.openMeal(entry) }
            .planDragSource(actions.drag, "meal-${entry.id}", PlanDragPayload.Planned(entry), actions.onDrop),
    ) {
        Column {
            Box {
                if (img != null) {
                    AsyncImage(
                        model = img,
                        contentDescription = entry.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    )
                } else {
                    Box(Modifier.fillMaxWidth().height(22.dp))
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                        .clickable { actions.deleteMeal(entry) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Remove from plan", modifier = Modifier.size(12.dp))
                }
            }
            Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp)) {
                MonoLabel(
                    entry.entryType.uppercase() + if (entry.cooked) " ✓" else "",
                    color = MaterialTheme.colorScheme.primary,
                    size = 9.sp,
                )
                Text(
                    entry.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Folded: a clean agenda of the week's seven days, each card a drop target. */
@Composable
private fun WeekAgenda(
    weekStart: LocalDate,
    mealsByDate: Map<String, List<CachedMealPlanEntity>>,
    actions: PlanActions,
) {
    val days = remember(weekStart) { (0..6).map { weekStart.plusDays(it.toLong()) } }
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(days, key = { it.toString() }) { day ->
            val meals = mealsByDate[day.toString()].orEmpty()
            val hovering = actions.drag.isHovering(day)
            val primary = MaterialTheme.colorScheme.primary
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (hovering) primary.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(if (hovering) 2.dp else 1.dp, if (hovering) primary else MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth().planDropTarget(actions.drag, "agenda", day),
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { actions.openDay(day) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MonoLabel(
                                weekdayShort(day.dayOfWeek),
                                color = if (day == actions.today) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                if (day == actions.today) "Today · ${day.format(fmtMonthDay)}" else day.format(fmtMonthDay),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (day == actions.today) primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        TextButton(onClick = { actions.addOn(day) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text("+ Add")
                        }
                    }
                    if (meals.isEmpty()) {
                        Text(
                            "Nothing planned",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    meals.forEach { entry ->
                        key(entry.id) { PlannedMealRow(entry, actions) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun PlannedMealRow(entry: CachedMealPlanEntity, actions: PlanActions) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = !entry.recipeSlug.isNullOrBlank()) { actions.openMeal(entry) }
            .planDragSource(actions.drag, "meal-${entry.id}", PlanDragPayload.Planned(entry), actions.onDrop)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PlanThumb(actions.imageUrl(entry.recipeId, entry.recipeImage), entry.title, 48.dp, corner = 6.dp)
        Column(modifier = Modifier.weight(1f)) {
            MonoLabel(entry.entryType.uppercase(), color = MaterialTheme.colorScheme.primary)
            Text(entry.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = { actions.checkIn(entry) }, modifier = Modifier.size(36.dp)) {
            Icon(
                Icons.Outlined.CheckCircle,
                contentDescription = "Mark cooked",
                tint = if (entry.cooked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = { actions.deleteMeal(entry) }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Outlined.Close, contentDescription = "Remove from plan")
        }
    }
}

// ───────────────────────────── Month view ─────────────────────────────

@Composable
private fun MonthGrid(
    month: YearMonth,
    mealsByDate: Map<String, List<CachedMealPlanEntity>>,
    compact: Boolean,
    actions: PlanActions,
) {
    val outline = MaterialTheme.colorScheme.outline
    val weeks = remember(month) { month.gridWeeks() }
    val cellHeight = if (compact) 78.dp else 112.dp
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, outline, RoundedCornerShape(10.dp)),
        ) {
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)) {
                (0..6).forEach { i ->
                    val dow = WEEK_START.plus(i.toLong())
                    Text(
                        if (compact) dow.getDisplayName(TextStyle.NARROW, Locale.getDefault()) else weekdayShort(dow),
                        modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            weeks.forEach { weekStart ->
                key(weekStart) {
                    Row(Modifier.fillMaxWidth().height(cellHeight)) {
                        (0..6).forEach { i ->
                            val day = weekStart.plusDays(i.toLong())
                            key(day) {
                                MonthCell(
                                    day = day,
                                    inMonth = YearMonth.from(day) == month,
                                    meals = mealsByDate[day.toString()].orEmpty(),
                                    compact = compact,
                                    actions = actions,
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        MonoLabel(
            "TAP A DATE FOR DAY VIEW · TAP EMPTY SPACE TO ADD · HOLD A MEAL TO MOVE IT",
            bold = false,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun RowScope.MonthCell(
    day: LocalDate,
    inMonth: Boolean,
    meals: List<CachedMealPlanEntity>,
    compact: Boolean,
    actions: PlanActions,
) {
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    val hovering = actions.drag.isHovering(day)
    val isToday = day == actions.today
    val isPast = day.isBefore(actions.today)
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .planDropTarget(actions.drag, "month", day)
            .background(
                when {
                    hovering -> primary.copy(alpha = 0.14f)
                    !inMonth -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    else -> MaterialTheme.colorScheme.surface
                },
            )
            .border(if (hovering) 2.dp else 0.5.dp, if (hovering) primary else outline)
            .clickable { actions.addOn(day) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp)
                .alpha(if (inMonth) (if (isPast) 0.75f else 1f) else 0.45f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 22.dp else 24.dp)
                    .clip(CircleShape)
                    .background(if (isToday) primary else Color.Transparent)
                    .clickable { actions.openDay(day) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    day.dayOfMonth.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
            }
            if (compact) {
                // Phone: thumbnails only (like the web's compact month), up to 4 then +n.
                val shown = meals.take(4)
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    shown.take(2).forEach { e -> key(e.id) { MonthThumbChip(e, actions) } }
                }
                if (shown.size > 2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                        shown.drop(2).forEach { e -> key(e.id) { MonthThumbChip(e, actions) } }
                        if (meals.size > 4) MonoLabel("+${meals.size - 4}", size = 8.sp)
                    }
                }
            } else {
                meals.take(3).forEach { e -> key(e.id) { MonthLineChip(e, actions) } }
                if (meals.size > 3) {
                    MonoLabel(
                        "+${meals.size - 3} MORE",
                        size = 9.sp,
                        color = primary,
                        modifier = Modifier.clickable { actions.openDay(day) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthLineChip(entry: CachedMealPlanEntity, actions: PlanActions) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(5.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
            .clickable(enabled = !entry.recipeSlug.isNullOrBlank()) { actions.openMeal(entry) }
            .planDragSource(actions.drag, "meal-${entry.id}", PlanDragPayload.Planned(entry), actions.onDrop)
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PlanThumb(actions.imageUrl(entry.recipeId, entry.recipeImage), entry.title, 16.dp, corner = 3.dp)
        Text(
            entry.title,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDecoration = if (entry.cooked) TextDecoration.LineThrough else null,
        )
    }
}

@Composable
private fun MonthThumbChip(entry: CachedMealPlanEntity, actions: PlanActions) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .planDragSource(actions.drag, "meal-${entry.id}", PlanDragPayload.Planned(entry), actions.onDrop),
    ) {
        PlanThumb(actions.imageUrl(entry.recipeId, entry.recipeImage), entry.title, 20.dp, corner = 4.dp)
    }
}

// ───────────────────────────── Dialogs ─────────────────────────────

@Composable
private fun MealTypeChips(selected: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MEAL_TYPES.take(6).forEach { mt ->
            FilterChip(
                selected = selected == mt,
                onClick = { onSelect(mt) },
                label = { Text(mt.replaceFirstChar { it.uppercase() }) },
            )
        }
    }
}

/** ‹ Thu, Dec 10 › stepper plus a Today shortcut, so any target date (e.g. from the month grid) is shown exactly. */
@Composable
private fun DateStepper(date: LocalDate, today: LocalDate, onChange: (LocalDate) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(date.minusDays(1)) }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous day")
        }
        Text(
            dayLabel(date, today),
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.labelLarge,
        )
        IconButton(onClick = { onChange(date.plusDays(1)) }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Outlined.ChevronRight, contentDescription = "Next day")
        }
    }
    if (date != today) {
        TextButton(onClick = { onChange(today) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
            Text("Jump to today")
        }
    }
}

@Composable
private fun AddToPlanDialog(
    initialDate: LocalDate,
    recipes: List<CachedRecipeEntity>,
    imageUrl: (String?, String?) -> String?,
    onDismiss: () -> Unit,
    onAdd: (LocalDate, String, CachedRecipeEntity) -> Unit,
) {
    val today = rememberToday()
    var date by remember(initialDate) { mutableStateOf(initialDate) }
    var mealType by remember { mutableStateOf("dinner") }
    var search by remember { mutableStateOf("") }
    val matches = remember(recipes, search) {
        if (search.isBlank()) recipes.take(30) else recipes.filter { it.name.contains(search.trim(), ignoreCase = true) }.take(30)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to Plan") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DateStepper(date, today) { date = it }
                MealTypeChips(mealType) { mealType = it }
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search recipes…") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(modifier = Modifier.height(240.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(matches, key = { it.id }) { rec ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onAdd(date, mealType, rec) }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PlanThumb(imageUrl(rec.id, rec.imageVersion), rec.name, 32.dp)
                            Text(rec.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.Outlined.Add, contentDescription = "Add", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
private fun QueueAssignDialog(
    recipe: CachedRecipeEntity,
    initialDate: LocalDate,
    today: LocalDate,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onAssign: (LocalDate, String) -> Unit,
) {
    var date by remember(initialDate) { mutableStateOf(initialDate) }
    var mealType by remember { mutableStateOf("dinner") }
    val quickDays = remember(today) { (0..6).map { today.plusDays(it.toLong()) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(recipe.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MonoLabel("1-TAP PLAN", color = MaterialTheme.colorScheme.primary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    quickDays.forEachIndexed { idx, d ->
                        val lbl = when (idx) {
                            0 -> "Today"
                            1 -> "Tmrw"
                            else -> d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) + " ${d.dayOfMonth}"
                        }
                        OutlinedButton(
                            onClick = { onAssign(d, mealType) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(8.dp),
                        ) { Text(lbl) }
                    }
                }
                MealTypeChips(mealType) { mealType = it }
                MonoLabel("OR PICK A DATE")
                DateStepper(date, today) { date = it }
            }
        },
        confirmButton = {
            Button(onClick = { onAssign(date, mealType) }) { Text("Add to ${date.format(fmtMonthDay)}") }
        },
        dismissButton = { TextButton(onClick = onOpen) { Text("Open recipe") } },
    )
}

@Composable
private fun CookedCheckInDialog(
    meal: CachedMealPlanEntity,
    onDismiss: () -> Unit,
    onSave: (Int, String?) -> Unit,
) {
    // 0 = no rating picked; only a star the user taps is saved, so a check-in never overwrites a rating.
    var rating by remember(meal.id) { mutableIntStateOf(0) }
    var note by remember(meal.id) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Cooked: ${meal.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..5).forEach { star ->
                        FilterChip(
                            selected = rating == star,
                            onClick = { rating = if (rating == star) 0 else star },
                            label = { Text("★ $star") },
                        )
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Quick tasting note (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { Button(onClick = { onSave(rating, note.takeIf { it.isNotBlank() }) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SmartFillDialog(
    loading: Boolean,
    suggestions: List<SmartFillSuggestionDto>,
    onAdd: (date: String, recipeId: String, name: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val added = remember { mutableStateOf(setOf<String>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Smart Fill") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    loading -> Text("Analyzing leftover ingredients from your planned meals…")
                    suggestions.isEmpty() -> Text("No open days or leftover matches right now.")
                    else -> suggestions.forEach { sug ->
                        val k = "${sug.date}:${sug.recipeId}"
                        MiseCard(modifier = Modifier.fillMaxWidth(), padding = 10.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    MonoLabel(sug.date, color = MaterialTheme.colorScheme.primary)
                                    Text(sug.recipeName, fontWeight = FontWeight.SemiBold)
                                    if (sug.reason.isNotBlank()) {
                                        Text(sug.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                FilledTonalButton(
                                    enabled = k !in added.value,
                                    onClick = {
                                        onAdd(sug.date, sug.recipeId, sug.recipeName)
                                        added.value = added.value + k
                                    },
                                ) { Text(if (k in added.value) "Added" else "Add") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

// ───────────────────────────── Primitives ─────────────────────────────

@Composable
private fun MonoLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    size: TextUnit = 10.sp,
    bold: Boolean = true,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = size,
        fontFamily = FontFamily.Monospace,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        letterSpacing = 0.6.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun PlanThumb(url: String?, label: String, size: Dp, corner: Dp = 6.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                label.take(1).uppercase(),
                fontFamily = FontFamily.Monospace,
                fontSize = (size.value * 0.45f).sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
