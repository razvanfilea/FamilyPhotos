package net.theluckycoder.familyphotos.ui.composables

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.model.TimelineLayout
import net.theluckycoder.familyphotos.utils.buildDateString
import java.time.format.TextStyle
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

@Composable
fun BoxScope.MonthScrollIndicator(
    isDragging: MutableState<Boolean>,
    gridState: LazyGridState,
    timelineLayout: TimelineLayout,
    onScrollToGridIndex: (gridIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 32.dp,
) {
    if (timelineLayout.monthSummaries.size <= 5 || timelineLayout.totalItemCount < 500) return

    val hapticFeedback = LocalHapticFeedback.current
    val density = LocalDensity.current

    var isVisible by remember { mutableStateOf(false) }
    val trackHeight = remember { mutableIntStateOf(0) }
    var lastScrolledMonthIndex by remember { mutableIntStateOf(-1) }
    var labelMonthIndex by remember { mutableIntStateOf(-1) }

    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    val thumbHeightPx = with(density) { 56.dp.toPx() }
    val maxScrollPx = maxOf(0f, trackHeight.intValue.toFloat() - thumbHeightPx)
    val currentMaxScroll by rememberUpdatedState(maxScrollPx)

    LaunchedEffect(gridState, isDragging.value) {
        if (isDragging.value) {
            isVisible = true
        } else {
            snapshotFlow { gridState.isScrollInProgress }
                .collectLatest { isScrolling ->
                    if (isScrolling) {
                        isVisible = true
                    } else {
                        delay(2500.milliseconds)
                        isVisible = false
                    }
                }
        }
    }

    val monthCount = timelineLayout.monthSummaries.size

    val gridProgressState = remember(gridState, timelineLayout) {
        computedStateOf {
            if (!gridState.canScrollBackward) return@computedStateOf 0f
            if (!gridState.canScrollForward) return@computedStateOf 1f
            val layoutInfo = gridState.layoutInfo
            val anchorY = (layoutInfo.viewportSize.height * SCROLL_TARGET_POSITION).toInt()
            val index = layoutInfo.visibleItemsInfo.lastOrNull { it.offset.y <= anchorY }?.index
                ?: gridState.firstVisibleItemIndex
            val cumulative = timelineLayout.monthCumulativeCounts
            if (index <= cumulative[0]) return@computedStateOf 0f

            val search = cumulative.binarySearch(index)
            val month = (if (search >= 0) search else -(search + 1) - 1).coerceIn(0, monthCount - 1)
            val within =
                (index - cumulative[month]).toFloat() / (cumulative[month + 1] - cumulative[month])
            (month + within) / monthCount
        }
    }

    val yearStarts = remember(timelineLayout) {
        val zone = TimeZone.currentSystemDefault()
        timelineLayout.monthSummaries
            .mapIndexed { i, summary ->
                Instant.fromEpochSeconds(summary.timeCreated).toLocalDateTime(zone).year to i
            }
            .distinctBy { it.first }
    }

    val currentGridProgress by rememberUpdatedState(gridProgressState)
    val currentLayout by rememberUpdatedState(timelineLayout)
    val currentOnScrollToGridIndex by rememberUpdatedState(onScrollToGridIndex)

    fun monthIndexAt(offsetY: Float): Int {
        val fraction = if (currentMaxScroll > 0) offsetY / currentMaxScroll else 0f
        val months = currentLayout.monthSummaries.size
        return (fraction * months).toInt().coerceIn(0, months - 1)
    }

    val thumbOffsetY = remember { Animatable(0f) }
    LaunchedEffect(thumbOffsetY) {
        var first = true
        snapshotFlow {
            if (isDragging.value) dragOffsetY to true else currentGridProgress.value * currentMaxScroll to false
        }.collectLatest { (target, dragging) ->
            if (first || dragging) thumbOffsetY.snapTo(target)
            else thumbOffsetY.animateTo(target, tween(150))
            first = false
        }
    }

    AnimatedVisibility(
        visible = isVisible || isDragging.value,
        enter = slideInHorizontally { it } + fadeIn(),
        exit = slideOutHorizontally { it } + fadeOut(),
        modifier = modifier
            .align(Alignment.TopEnd)
            .padding(top = 128.dp, bottom = bottomPadding)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .onSizeChanged { trackHeight.intValue = it.height },
        ) {
            if (isDragging.value) {
                YearMarkers(
                    yearStarts = yearStarts,
                    monthCount = monthCount,
                    maxScrollPx = maxScrollPx,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 64.dp),
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(x = 0, y = thumbOffsetY.value.toInt()) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                timelineLayout.monthSummaries.getOrNull(labelMonthIndex)?.let { summary ->
                    AnimatedVisibility(isDragging.value, enter = fadeIn(), exit = fadeOut()) {
                        Text(
                            text = remember(summary.timeCreated) {
                                buildDateString(
                                    summary.timeCreated,
                                    TextStyle.SHORT
                                )
                            },
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(8.dp)
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .testTag("month_scroll_indicator")
                        .padding(start = 16.dp)
                        .size(width = 44.dp, height = 56.dp)
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragStart = {
                                    isDragging.value = true
                                    dragOffsetY = thumbOffsetY.value
                                    labelMonthIndex = monthIndexAt(dragOffsetY)
                                    lastScrolledMonthIndex = labelMonthIndex
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                },
                                onDragEnd = { isDragging.value = false },
                                onDragCancel = { isDragging.value = false },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffsetY =
                                        (dragOffsetY + dragAmount).coerceIn(0f, currentMaxScroll)

                                    val monthIndex = monthIndexAt(dragOffsetY)

                                    // ONLY trigger the scroll and haptics if we crossed into a new month
                                    if (monthIndex != lastScrolledMonthIndex) {
                                        hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                                        // Get the grid index of the month's header to snap to it
                                        val targetGridIndex =
                                            currentLayout.monthCumulativeCounts
                                                .getOrNull(monthIndex) ?: 0

                                        currentOnScrollToGridIndex(targetGridIndex)
                                        lastScrolledMonthIndex = monthIndex
                                        labelMonthIndex = monthIndex
                                    }
                                }
                            )
                        },
                    shape = RoundedCornerShape(topStartPercent = 90, bottomStartPercent = 90),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrows_vertical),
                        contentDescription = stringResource(R.string.cd_scroll_timeline),
                        modifier = Modifier
                            .size(22.dp)
                            .padding(start = 4.dp)
                            .wrapContentSize(Alignment.Center),
                    )
                }
            }
        }
    }
}

@Composable
private fun YearMarkers(
    yearStarts: List<Pair<Int, Int>>,
    monthCount: Int,
    maxScrollPx: Float,
    modifier: Modifier = Modifier,
) {
    val minGapPx = with(LocalDensity.current) { 28.dp.toPx() }
    val monthPx = maxScrollPx / monthCount
    Box(modifier) {
        var lastShownY = Float.NEGATIVE_INFINITY
        yearStarts.forEach { (year, monthIndex) ->
            val y = monthIndex * monthPx
            if (y - lastShownY < minGapPx) return@forEach
            lastShownY = y
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(x = 0, y = y.roundToInt()) }
                    .height(56.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = year.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}
