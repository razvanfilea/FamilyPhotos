package net.theluckycoder.familyphotos.ui.feature.folders

import android.content.ClipData
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import io.nayuki.qrcodegen.QrCode
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.model.db.NetworkFolderEntity
import net.theluckycoder.familyphotos.core.data.model.db.isPublic
import net.theluckycoder.familyphotos.core.data.model.network.UserDto
import net.theluckycoder.familyphotos.core.data.model.sharing.SharedFolderAccess
import net.theluckycoder.familyphotos.core.ui.common.UserAvatar
import net.theluckycoder.familyphotos.core.ui.common.rememberExpandedOnlySheetState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import net.theluckycoder.familyphotos.core.ui.message.SheetSnackbar

private enum class ExpandedCreationMenu {
    None,
    Members,
    Links
}

private enum class SharePermission(
    @param:StringRes val label: Int,
    val canUpload: Boolean,
    val canDelete: Boolean,
) {
    View(R.string.sharing_permission_view, canUpload = false, canDelete = false),
    Upload(R.string.sharing_permission_upload, canUpload = true, canDelete = false),
    UploadAndDelete(R.string.sharing_permission_upload_delete, canUpload = true, canDelete = true);

    companion object {
        fun of(canUpload: Boolean, canDelete: Boolean) = when {
            canUpload && canDelete -> UploadAndDelete
            canUpload -> Upload
            else -> View
        }
    }
}

private enum class ShareExpiry(val days: Int?) {
    Day(1),
    Week(7),
    Month(30),
    ThreeMonths(90),
    Never(null);

    val allowsUpload get() = days != null && days <= MAX_UPLOAD_LINK_DAYS

    fun expiresAt(): Long? = days?.let { System.currentTimeMillis() / 1000 + it * SECONDS_PER_DAY }

    private companion object {
        const val MAX_UPLOAD_LINK_DAYS = 90
        const val SECONDS_PER_DAY = 24 * 60 * 60L
    }
}

private val AvatarSize = 40.dp

private val ExpiryFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

private val SectionPadding =
    Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp)

private val transparentListItemColors: ListItemColors
    @Composable get() = ListItemDefaults.colors(containerColor = Color.Transparent)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderSharingBottomSheet(
    folder: NetworkFolderEntity,
    folderShares: SharedFolderAccess,
    currentUser: UserDto?,
    serverAddress: String,
    onAddMember: (UserDto, expiresAt: Long?) -> Unit,
    onCreateLink: (canUpload: Boolean, expiresAt: Long?) -> Unit,
    onUpdatePermissions: (shareId: Long, canUpload: Boolean, canDelete: Boolean) -> Unit,
    onDeleteShare: (shareId: Long) -> Unit,
    onDismiss: () -> Unit,
) = ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberExpandedOnlySheetState(),
) {
    val isOwner = folder.ownerId == currentUser?.userId
    val canModifyMembers = !folder.isPublic && isOwner
    val canAddMembers = folderShares.availableMembers.isNotEmpty() && canModifyMembers
    val canViewAndModifyLinks = folder.isPublic || isOwner

    var expandedCreationMenu by remember { mutableStateOf(ExpandedCreationMenu.None) }
    fun toggleMenu(menu: ExpandedCreationMenu) {
        expandedCreationMenu = if (expandedCreationMenu == menu) ExpandedCreationMenu.None else menu
    }

    Box {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(key = "title") {
                Text(
                    text = stringResource(R.string.sharing_manage),
                    modifier = Modifier.animateItem().then(SectionPadding),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                )
            }

            item(key = "members_header") {
                SectionHeader(R.string.sharing_members, Modifier.animateItem())
            }

            item(key = "add_member") {
                Column(Modifier.animateItem()) {
                    AnimatedVisibility(canAddMembers && expandedCreationMenu != ExpandedCreationMenu.Members) {
                        AddItem(R.string.sharing_add_member, R.drawable.ic_person_add) {
                            toggleMenu(ExpandedCreationMenu.Members)
                        }
                    }

                    AnimatedVisibility(expandedCreationMenu == ExpandedCreationMenu.Members) {
                        AddMembersPicker(
                            folder = folder,
                            folderShares = folderShares,
                            onAddMember = { user, expiresAt ->
                                onAddMember(user, expiresAt)
                                expandedCreationMenu = ExpandedCreationMenu.None
                            },
                            onCancel = { expandedCreationMenu = ExpandedCreationMenu.None }
                        )
                    }
                }
            }

            item(key = "owner") {
                OwnerItem(folder, folderShares, currentUser, Modifier.animateItem())
            }

            items(folderShares.sharedWith, key = { it.shareId }) { member ->
                FolderMemberItem(
                    member = member,
                    canModify = canModifyMembers,
                    onPermissionChange = {
                        onUpdatePermissions(
                            member.shareId,
                            it.canUpload,
                            it.canDelete
                        )
                    },
                    onRemove = { onDeleteShare(member.shareId) },
                    modifier = Modifier.animateItem()
                )
            }

            if (!canViewAndModifyLinks) {
                return@LazyColumn
            }

            item(key = "links_header") {
                Column(Modifier.animateItem()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    SectionHeader(R.string.sharing_links)
                }
            }

            if (folderShares.links.isEmpty()) {
                item(key = "links_desc") {
                    Text(
                        text = stringResource(R.string.sharing_links_desc),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.animateItem().then(SectionPadding),
                    )
                }
            }

            item(key = "create_link") {
                Column(Modifier.animateItem()) {
                    val isCreatingLink = expandedCreationMenu == ExpandedCreationMenu.Links

                    AnimatedVisibility(!isCreatingLink) {
                        AddItem(R.string.sharing_create_link, R.drawable.ic_action_create_link) {
                            toggleMenu(ExpandedCreationMenu.Links)
                        }
                    }

                    AnimatedVisibility(isCreatingLink) {
                        LinkCreationCard(
                            onCreate = { canUpload, expiresAt ->
                                onCreateLink(canUpload, expiresAt)
                                expandedCreationMenu = ExpandedCreationMenu.None
                            },
                            onCancel = { expandedCreationMenu = ExpandedCreationMenu.None },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                }
            }

            items(folderShares.links, key = { it.sharedId }) { link ->
                FolderShareLink(
                    link = link,
                    serverAddress = serverAddress,
                    onDelete = { onDeleteShare(link.sharedId) },
                    modifier = Modifier.animateItem()
                )
            }
        }

        SheetSnackbar()
    }
}

@Composable
private fun LinkCreationCard(
    onCreate: (canUpload: Boolean, expiresAt: Long?) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) = Card(modifier.fillMaxWidth()) {
    var canUpload by rememberSaveable { mutableStateOf(false) }
    var expiry by rememberSaveable { mutableStateOf(ShareExpiry.Day) }

    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = canUpload,
                    role = Role.Switch,
                    onValueChange = { upload ->
                        canUpload = upload
                        if (upload && !expiry.allowsUpload) expiry = ShareExpiry.Week
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.sharing_link_allow_upload),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    stringResource(R.string.sharing_link_allow_upload_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = canUpload, onCheckedChange = null)
        }

        Text(
            stringResource(R.string.sharing_link_expires),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 8.dp),
        )

        ShareExpiryPicker(
            selected = expiry,
            canUpload = canUpload,
            onSelect = { expiry = it },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.action_cancel))
            }
            Button(onClick = { onCreate(canUpload, expiry.expiresAt()) }) {
                Text(stringResource(R.string.sharing_create_link))
            }
        }
    }
}

@Composable
private fun ShareExpiryPicker(
    selected: ShareExpiry,
    canUpload: Boolean,
    onSelect: (ShareExpiry) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        OutlinedTextField(
            value = selected.label(),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
            ),
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            ShareExpiry.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label()) },
                    enabled = !canUpload || option.allowsUpload,
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun ShareExpiry.label(): String = when (days) {
    null -> stringResource(R.string.sharing_link_no_expiry)
    else -> pluralStringResource(R.plurals.sharing_link_expiry_days, days, days)
}

private fun isExpired(expiresAt: Long?) =
    expiresAt != null && expiresAt <= System.currentTimeMillis() / 1000

@Composable
private fun expiryText(expiresAt: Long): String =
    if (isExpired(expiresAt)) {
        stringResource(R.string.sharing_link_expired)
    } else {
        stringResource(
            R.string.sharing_link_expires_on,
            ExpiryFormatter.format(Instant.ofEpochSecond(expiresAt).atZone(ZoneId.systemDefault()))
        )
    }

@Composable
private fun SectionHeader(@StringRes text: Int, modifier: Modifier = Modifier) = Text(
    text = stringResource(text),
    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
    modifier = modifier.then(SectionPadding),
)

@Composable
private fun AddItem(@StringRes text: Int, @DrawableRes drawable: Int, onClick: () -> Unit) =
    ListItem(
        colors = transparentListItemColors,
        onClick = onClick,
        leadingContent = { CircleIcon(drawable) },
    ) {
        Text(stringResource(text))
    }

@Composable
private fun CircleIcon(
    @DrawableRes drawable: Int,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) = Box(
    modifier = Modifier
        .size(AvatarSize)
        .clip(CircleShape)
        .background(containerColor)
        .clearAndSetSemantics {},
    contentAlignment = Alignment.Center,
) {
    Icon(
        painterResource(drawable),
        contentDescription = null,
        tint = contentColor,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinkIcon(canUpload: Boolean, isExpired: Boolean) = Box {
    if (isExpired) {
        CircleIcon(
            R.drawable.ic_link_off,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
        return@Box
    }

    CircleIcon(R.drawable.ic_link)

    if (canUpload) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 3.dp, y = 3.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .border(2.dp, BottomSheetDefaults.ContainerColor, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_simple_upload),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

@Composable
private fun OwnerItem(
    folder: NetworkFolderEntity,
    folderShares: SharedFolderAccess,
    currentUser: UserDto?,
    modifier: Modifier = Modifier,
) {
    val [name, label] = if (folder.isPublic) {
        stringResource(R.string.sharing_owner_everyone) to R.string.sharing_shared_access
    } else {
        val ownerName =
            folderShares.availableMembers.find { it.userId == folder.ownerId }?.displayName
                ?: currentUser?.displayName.orEmpty()
        ownerName to R.string.sharing_owner
    }

    ListItem(
        colors = transparentListItemColors,
        modifier = modifier,
        supportingContent = { Text(stringResource(label)) },
        leadingContent = { UserAvatar(name, size = AvatarSize) },
    ) {
        Text(name)
    }
}

@Composable
private fun AddMembersPicker(
    folder: NetworkFolderEntity,
    folderShares: SharedFolderAccess,
    onAddMember: (UserDto, expiresAt: Long?) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) = Card(modifier) {
    var expiry by rememberSaveable { mutableStateOf(ShareExpiry.Never) }

    Column(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.sharing_link_expires),
            style = MaterialTheme.typography.titleMedium,
        )
        ShareExpiryPicker(
            selected = expiry,
            canUpload = false,
            onSelect = { expiry = it },
        )
    }

    val existingUsers = folderShares.sharedWith.mapTo(HashSet()) { it.userId }
    folderShares.availableMembers
        .filter { it.userId !in existingUsers && it.userId != folder.ownerId }
        .forEach { user ->
            ListItem(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                colors = transparentListItemColors,
                leadingContent = { UserAvatar(user, size = AvatarSize) },
                trailingContent = {
                    TextButton(onClick = { onAddMember(user, expiry.expiresAt()) }) {
                        Text(
                            stringResource(R.string.action_add)
                        )
                    }
                },
                onClick = { onAddMember(user, expiry.expiresAt()) },
            ) {
                Text(user.displayName)
            }
        }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp), contentAlignment = Alignment.TopEnd
    ) {
        TextButton(onClick = onCancel) {
            Text(stringResource(R.string.action_cancel))
        }
    }
}

@Composable
private fun FolderShareLink(
    link: SharedFolderAccess.Link,
    serverAddress: String,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val isExpired = isExpired(link.expiresAt)
    val url = "${serverAddress.trimEnd('/')}/s/${link.token}"
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }

    if (showDeleteDialog) {
        DeleteLinkDialog(
            onConfirm = {
                showDeleteDialog = false
                onDelete()
            },
            onDismiss = { showDeleteDialog = false },
        )
    }

    if (showQrDialog) {
        QrCodeDialog(
            url = url,
            onDismiss = { showQrDialog = false },
        )
    }

    ListItem(
        colors = transparentListItemColors,
        modifier = modifier,
        onClick = {
            scope.launch {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(url, url)))
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    Toast.makeText(context, R.string.status_link_copied, Toast.LENGTH_SHORT).show()
                }
            }
        },
        supportingContent = {
            Column {
                Text(
                    text = link.expiresAt?.let { expiryText(it) }
                        ?: stringResource(R.string.sharing_link_no_expiry),
                    fontStyle = FontStyle.Italic,
                    color = if (isExpired) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CompactOutlinedButton(R.string.action_share) { shareUrl(context, url) }
                    CompactOutlinedButton(R.string.sharing_link_qr_code) { showQrDialog = true }
                }
            }
        },
        leadingContent = { LinkIcon(link.canUpload, isExpired) },
        trailingContent = {
            IconButton(onClick = { showDeleteDialog = true }) {
                Icon(
                    painterResource(R.drawable.ic_action_delete),
                    contentDescription = stringResource(R.string.cd_delete_link),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    ) {
        Text(
            stringResource(
                if (link.canUpload) R.string.sharing_link_can_view_upload
                else R.string.sharing_link_can_view
            ),
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun CompactOutlinedButton(@StringRes text: Int, onClick: () -> Unit) = OutlinedButton(
    onClick = onClick,
    modifier = Modifier.heightIn(min = 32.dp),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
) {
    Text(stringResource(text), style = MaterialTheme.typography.labelLarge)
}

private fun shareUrl(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, url)
    context.startActivity(Intent.createChooser(intent, null))
}

@Composable
private fun QrCodeDialog(
    url: String,
    onDismiss: () -> Unit,
) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.sharing_link_qr_code)) },
    text = {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            QrCode(
                text = url,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(MaterialTheme.shapes.medium),
            )
            Text(
                text = url,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    },
    confirmButton = {
        TextButton(onClick = onDismiss) {
            Text(stringResource(R.string.action_close))
        }
    },
)

@Composable
private fun QrCode(text: String, modifier: Modifier = Modifier) {
    val qr = remember(text) { QrCode.encodeText(text, QrCode.Ecc.MEDIUM) }
    Canvas(modifier.background(Color.White)) {
        val quietZone = 2
        val cells = qr.size + quietZone * 2
        val cell = size.minDimension / cells
        val moduleSize = Size(cell, cell)
        for (y in 0 until qr.size) {
            for (x in 0 until qr.size) {
                if (qr.getModule(x, y)) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset((x + quietZone) * cell, (y + quietZone) * cell),
                        size = moduleSize,
                    )
                }
            }
        }
    }
}

@Composable
private fun DeleteLinkDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) = AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Icon(painterResource(R.drawable.ic_action_delete), contentDescription = null) },
    title = { Text(stringResource(R.string.cd_delete_link)) },
    text = { Text(stringResource(R.string.sharing_link_delete_confirm)) },
    confirmButton = {
        TextButton(onClick = onConfirm) {
            Text(
                text = stringResource(R.string.action_delete),
                color = MaterialTheme.colorScheme.error,
            )
        }
    },
    dismissButton = {
        TextButton(onClick = onDismiss) {
            Text(stringResource(R.string.action_cancel))
        }
    },
)

@Composable
private fun FolderMemberItem(
    member: SharedFolderAccess.Member,
    canModify: Boolean,
    onPermissionChange: (SharePermission) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val permission = SharePermission.of(member.canUpload, member.canDelete)
    val permissionLabel = stringResource(permission.label)
    val expiresAt = member.expiresAt

    ListItem(
        colors = transparentListItemColors,
        modifier = modifier,
        supportingContent = {
            Text(
                text = if (expiresAt == null) permissionLabel
                else "$permissionLabel · ${expiryText(expiresAt)}",
                fontStyle = FontStyle.Italic,
                color = if (isExpired(expiresAt)) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingContent = { UserAvatar(member.userDisplayName, size = AvatarSize) },
        trailingContent = if (canModify) {
            { MemberMenu(permission, onPermissionChange, onRemove) }
        } else null,
    ) {
        Text(member.userDisplayName, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MemberMenu(
    permission: SharePermission,
    onPermissionChange: (SharePermission) -> Unit,
    onRemove: () -> Unit,
) = Box {
    var expanded by remember { mutableStateOf(false) }

    IconButton(onClick = { expanded = true }) {
        Icon(
            painter = painterResource(R.drawable.ic_more_options_vertical),
            contentDescription = stringResource(R.string.cd_edit_permissions),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false }
    ) {
        SharePermission.entries.forEach { option ->
            DropdownMenuItem(
                text = { Text(stringResource(option.label)) },
                leadingIcon = { RadioButton(selected = option == permission, onClick = null) },
                onClick = {
                    onPermissionChange(option)
                    expanded = false
                }
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        DropdownMenuItem(
            text = {
                Text(
                    stringResource(R.string.sharing_remove_member),
                    color = MaterialTheme.colorScheme.error
                )
            },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_action_delete),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            onClick = {
                onRemove()
                expanded = false
            }
        )
    }
}
