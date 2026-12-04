package net.theluckycoder.familyphotos.ui.screen

import android.app.Activity
import android.content.res.Configuration
import android.provider.MediaStore
import android.text.format.DateUtils
import android.text.format.Formatter
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.model.FreeUpSpaceSettings
import net.theluckycoder.familyphotos.core.data.model.FreeUpSpaceSettings.Cutoff
import net.theluckycoder.familyphotos.core.data.model.FreeUpSpaceSettings.KeepMediaType
import net.theluckycoder.familyphotos.core.data.model.LocalFolder
import net.theluckycoder.familyphotos.core.data.model.LocalPhoto
import net.theluckycoder.familyphotos.ui.LocalNavBackStack
import net.theluckycoder.familyphotos.ui.PhotoViewerListNav
import net.theluckycoder.familyphotos.ui.composables.NavBackTopAppBar
import net.theluckycoder.familyphotos.ui.composables.PhotoListItem
import net.theluckycoder.familyphotos.ui.viewmodel.FreeUpSpaceState
import net.theluckycoder.familyphotos.ui.viewmodel.FreeUpSpaceViewModel
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

private val CUTOFF_DAYS = listOf(30, 60, 90, 365, 730, 1095)

private enum class Step { Cutoff, Keep, Review }

@Composable
fun FreeUpSpaceScreen(
    viewModel: FreeUpSpaceViewModel = viewModel(),
) {
    val backStack = LocalNavBackStack.current
    val settings = viewModel.settings.collectAsState().value
    val folders by viewModel.folders.collectAsState()
    val state by viewModel.state.collectAsState()
    var step by rememberSaveable { mutableStateOf(Step.Cutoff) }
    var showConfirmation by rememberSaveable { mutableStateOf(false) }

    val trashLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            viewModel.onTrashResult(it.resultCode == Activity.RESULT_OK)
        }
    val contentResolver = LocalContext.current.contentResolver
    LaunchedEffect(viewModel) {
        viewModel.trashRequests.collect { uris ->
            try {
                val pendingIntent = MediaStore.createTrashRequest(contentResolver, uris, true)
                trashLauncher.launch(
                    IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                )
            } catch (e: Exception) {
                Log.e("FreeUpSpaceScreen", "Failed to request moving to trash", e)
                viewModel.onTrashResult(false)
            }
        }
    }

    val isBusy = state is FreeUpSpaceState.Working || state is FreeUpSpaceState.Trashing
    val goBack: () -> Unit = {
        when (step) {
            Step.Cutoff -> backStack.removeLastOrNull()
            Step.Keep -> step = Step.Cutoff
            Step.Review -> when {
                state is FreeUpSpaceState.Done -> backStack.removeLastOrNull()
                !isBusy -> step = Step.Keep
            }
        }
    }
    BackHandler(enabled = step != Step.Cutoff, onBack = goBack)

    Scaffold(
        topBar = {
            NavBackTopAppBar(
                title = stringResource(R.string.title_free_up_space),
                subtitle = stringResource(
                    R.string.free_up_space_step,
                    step.ordinal + 1,
                    Step.entries.size
                ),
                navIconOnClick = goBack,
            )
        },
        bottomBar = {
            if (settings == null) return@Scaffold
            when (step) {
                Step.Cutoff -> BottomButtons(
                    primary = stringResource(R.string.action_next),
                    primaryEnabled = settings.cutoff != null,
                    onPrimary = { step = Step.Keep },
                )

                Step.Keep -> BottomButtons(
                    primary = stringResource(R.string.free_up_space_scan),
                    onPrimary = {
                        step = Step.Review
                        viewModel.scanIfNeeded()
                    },
                    onBack = { step = Step.Cutoff },
                )

                Step.Review -> ReviewButtons(
                    state = state,
                    onBack = { step = Step.Keep },
                    onMoveToTrash = { showConfirmation = true },
                    onRetry = viewModel::scan,
                    onDone = { backStack.removeLastOrNull() },
                )
            }
        },
    ) { paddingValues ->
        if (settings == null) return@Scaffold
        val modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues)
        when (step) {
            Step.Cutoff -> CutoffStep(settings.cutoff, viewModel::setCutoff, modifier)
            Step.Keep -> KeepStep(settings, folders, viewModel, modifier)
            Step.Review -> ReviewStep(state, modifier)
        }
    }

    val scanned = state as? FreeUpSpaceState.Scanned
    if (showConfirmation && scanned != null) {
        ConfirmationDialog(
            count = scanned.photos.size,
            bytes = scanned.totalBytes,
            onConfirm = {
                showConfirmation = false
                viewModel.moveToTrash()
            },
            onDismiss = { showConfirmation = false },
        )
    }
}

@Composable
private fun StepHeader(title: String, description: String) =
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }

@Composable
private fun BottomButtons(
    primary: String,
    onPrimary: () -> Unit,
    primaryEnabled: Boolean = true,
    onBack: (() -> Unit)? = null,
) = Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.action_previous)) }
        }
        Spacer(Modifier.weight(1f))
        Button(onClick = onPrimary, enabled = primaryEnabled) { Text(primary) }
    }
}

@Composable
private fun SectionHeader(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CutoffStep(
    cutoff: Cutoff?,
    onCutoff: (Cutoff) -> Unit,
    modifier: Modifier,
) = LazyColumn(modifier) {
    item {
        StepHeader(
            stringResource(R.string.free_up_space_cutoff_title),
            stringResource(R.string.free_up_space_description),
        )
    }

    items(CUTOFF_DAYS) { days ->
        CutoffOption(
            label = if (days < 365) pluralStringResource(R.plurals.free_up_space_days, days, days)
            else pluralStringResource(R.plurals.free_up_space_years, days / 365, days / 365),
            selected = cutoff == Cutoff.OlderThanDays(days),
            onClick = { onCutoff(Cutoff.OlderThanDays(days)) },
        )
    }

    item {
        var showDatePicker by rememberSaveable { mutableStateOf(false) }
        val takenBefore = cutoff as? Cutoff.TakenBefore
        CutoffOption(
            label = if (takenBefore != null) stringResource(
                R.string.free_up_space_before_date,
                DateUtils.formatDateTime(
                    LocalContext.current,
                    LocalDate.ofEpochDay(takenBefore.epochDay)
                        .atStartOfDay(ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli(),
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH
                )
            ) else stringResource(R.string.free_up_space_custom_date),
            selected = takenBefore != null,
            onClick = { showDatePicker = true },
        )

        if (showDatePicker) {
            val dateState = rememberDatePickerState(
                initialSelectedDateMillis = takenBefore?.let { TimeUnit.DAYS.toMillis(it.epochDay) },
                selectableDates = PastDates,
            )
            DatePickerDialog(
                onDismissRequest = { showDatePicker = false },
                confirmButton = {
                    TextButton(
                        enabled = dateState.selectedDateMillis != null,
                        onClick = {
                            dateState.selectedDateMillis?.let { millis ->
                                onCutoff(Cutoff.TakenBefore(Math.floorDiv(millis, DAY_MILLIS)))
                            }
                            showDatePicker = false
                        },
                    ) { Text(stringResource(R.string.action_ok)) }
                },
                dismissButton = {
                    TextButton(onClick = { showDatePicker = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            ) {
                DatePicker(state = dateState)
            }
        }
    }
}

@Composable
private fun CutoffOption(label: String, selected: Boolean, onClick: () -> Unit) = ListItem(
    leadingContent = { RadioButton(selected = selected, onClick = onClick) },
    onClick = onClick,
) { Text(label) }

private val DAY_MILLIS = TimeUnit.DAYS.toMillis(1)

@OptIn(ExperimentalMaterial3Api::class)
private object PastDates : SelectableDates {
    override fun isSelectableDate(utcTimeMillis: Long) =
        Math.floorDiv(utcTimeMillis, DAY_MILLIS) < LocalDate.now().toEpochDay()
}

@Composable
private fun KeepStep(
    settings: FreeUpSpaceSettings,
    folders: List<LocalFolder>,
    viewModel: FreeUpSpaceViewModel,
    modifier: Modifier,
) = LazyColumn(modifier) {
    item(key = "header") {
        StepHeader(
            stringResource(R.string.free_up_space_keep_title),
            stringResource(R.string.free_up_space_keep_description),
        )
    }

    item(key = "keep_favorites") {
        ListItem(
            supportingContent = { Text(stringResource(R.string.free_up_space_keep_favorites_summary)) },
            trailingContent = {
                Switch(
                    checked = settings.keepFavorites,
                    onCheckedChange = viewModel::setKeepFavorites,
                )
            },
            onClick = { viewModel.setKeepFavorites(!settings.keepFavorites) },
        ) { Text(stringResource(R.string.free_up_space_keep_favorites)) }
    }

    item(key = "keep_type") {
        val options = listOf(
            KeepMediaType.None to R.string.free_up_space_keep_none,
            KeepMediaType.Photos to R.string.free_up_space_keep_photos,
            KeepMediaType.Videos to R.string.free_up_space_keep_videos,
        )
        Column {
            HorizontalDivider()
            SectionHeader(stringResource(R.string.free_up_space_keep_type))
            SingleChoiceSegmentedButtonRow(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp)
            ) {
                options.forEachIndexed { index, (type, label) ->
                    SegmentedButton(
                        selected = settings.keepMediaType == type,
                        onClick = { viewModel.setKeepMediaType(type) },
                        shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    ) {
                        Text(stringResource(label))
                    }
                }
            }
        }
    }

    keptFolders(settings, folders, viewModel)
}

private fun LazyListScope.keptFolders(
    settings: FreeUpSpaceSettings,
    folders: List<LocalFolder>,
    viewModel: FreeUpSpaceViewModel,
) {
    item(key = "keep_folders_title") {
        Column {
            HorizontalDivider(Modifier.padding(top = 8.dp))
            SectionHeader(stringResource(R.string.free_up_space_keep_folders))
        }
    }

    items(folders, key = { "folder_" + it.name }) { folder ->
        val kept = folder.name in settings.keptFolders
        ListItem(
            supportingContent = {
                Text(pluralStringResource(R.plurals.items_photos, folder.count, folder.count))
            },
            trailingContent = {
                Checkbox(
                    checked = kept,
                    onCheckedChange = { viewModel.setKeepFolder(folder.name, it) },
                )
            },
            onClick = { viewModel.setKeepFolder(folder.name, !kept) },
        ) { Text(folder.name) }
    }
}

@Composable
private fun ReviewStep(
    state: FreeUpSpaceState,
    modifier: Modifier,
) {
    val context = LocalContext.current
    when (state) {
        is FreeUpSpaceState.Scanned if state.photos.isNotEmpty() -> PhotosGrid(
            photos = state.photos,
            modifier = modifier,
        ) {
            StepHeader(
                pluralStringResource(
                    R.plurals.free_up_space_found,
                    state.photos.size,
                    state.photos.size,
                    Formatter.formatShortFileSize(context, state.totalBytes)
                ),
                stringResource(R.string.free_up_space_found_description),
            )
        }

        is FreeUpSpaceState.Working -> CenteredStatus(modifier) {
            Text(
                when (state.step) {
                    FreeUpSpaceState.Step.Syncing -> stringResource(R.string.free_up_space_syncing)
                    FreeUpSpaceState.Step.Checking ->
                        stringResource(R.string.free_up_space_checking, state.done, state.total)

                    FreeUpSpaceState.Step.Refreshing -> stringResource(R.string.free_up_space_refreshing)
                },
                textAlign = TextAlign.Center,
            )
            if (state.total > 0) {
                LinearProgressIndicator(
                    progress = { state.done.toFloat() / state.total },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }

        is FreeUpSpaceState.Trashing -> CenteredStatus(modifier) {
            Text(
                stringResource(R.string.free_up_space_trashing, state.trashed, state.total),
                textAlign = TextAlign.Center,
            )
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        is FreeUpSpaceState.Done -> CenteredStatus(modifier) {
            Text(
                if (state.count == 0) stringResource(R.string.free_up_space_nothing_moved)
                else pluralStringResource(
                    R.plurals.free_up_space_moved,
                    state.count,
                    state.count,
                    Formatter.formatShortFileSize(context, state.bytes)
                ),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            if (state.count != 0) {
                Text(
                    stringResource(R.string.free_up_space_empty_trash_hint),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }

        FreeUpSpaceState.Failed -> CenteredStatus(modifier) {
            Text(
                stringResource(R.string.free_up_space_failed),
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }

        is FreeUpSpaceState.Scanned, FreeUpSpaceState.Idle -> CenteredStatus(modifier) {
            Text(
                stringResource(R.string.free_up_space_nothing_found),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ReviewButtons(
    state: FreeUpSpaceState,
    onBack: () -> Unit,
    onMoveToTrash: () -> Unit,
    onRetry: () -> Unit,
    onDone: () -> Unit,
) = when (state) {
    is FreeUpSpaceState.Scanned if state.photos.isNotEmpty() -> BottomButtons(
        primary = stringResource(R.string.duplicates_move_to_trash),
        onPrimary = onMoveToTrash,
        onBack = onBack,
    )

    FreeUpSpaceState.Failed -> BottomButtons(
        primary = stringResource(R.string.free_up_space_retry),
        onPrimary = onRetry,
        onBack = onBack,
    )

    is FreeUpSpaceState.Working, is FreeUpSpaceState.Trashing -> Unit

    else -> BottomButtons(
        primary = stringResource(R.string.free_up_space_done),
        onPrimary = onDone,
        onBack = onBack.takeIf { state !is FreeUpSpaceState.Done },
    )
}

@Composable
private fun CenteredStatus(
    modifier: Modifier,
    content: @Composable () -> Unit,
) = Box(modifier.padding(32.dp), contentAlignment = Alignment.Center) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) { content() }
}

@Composable
private fun PhotosGrid(
    photos: List<LocalPhoto>,
    modifier: Modifier,
    header: @Composable () -> Unit,
) {
    val backStack = LocalNavBackStack.current
    val selectedPhotoIds = remember { mutableStateSetOf<Long>() }
    val columnCount =
        if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT) 3 else 6

    LazyVerticalGrid(
        modifier = modifier,
        columns = GridCells.Fixed(columnCount),
        contentPadding = PaddingValues(bottom = 8.dp),
    ) {
        item(key = "header", span = { GridItemSpan(columnCount) }, contentType = "header") {
            header()
        }

        itemsIndexed(photos, key = { _, photo -> photo.id }) { index, photo ->
            PhotoListItem(
                modifier = Modifier
                    .aspectRatio(1f)
                    .padding(0.5.dp),
                photo = photo,
                inSelectionMode = false,
                selectedPhotoIds = selectedPhotoIds,
                openPhoto = { backStack.add(PhotoViewerListNav.around(photos, index)) },
            )
        }
    }
}

@Composable
private fun ConfirmationDialog(
    count: Int,
    bytes: Long,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) = AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Icon(painterResource(R.drawable.ic_free_up_space), contentDescription = null) },
    title = { Text(stringResource(R.string.duplicates_move_to_trash)) },
    text = {
        Text(
            pluralStringResource(
                R.plurals.free_up_space_confirm,
                count,
                count,
                Formatter.formatShortFileSize(LocalContext.current, bytes)
            )
        )
    },
    confirmButton = {
        TextButton(onClick = onConfirm) {
            Text(stringResource(R.string.duplicates_move_to_trash))
        }
    },
    dismissButton = {
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
    },
)
