package net.theluckycoder.familyphotos.core.data.repository

import android.util.Log
import dagger.Lazy
import dagger.Reusable
import net.theluckycoder.familyphotos.core.data.local.datastore.SharedActivityStore
import net.theluckycoder.familyphotos.core.data.model.network.CreateLinkShareRequest
import net.theluckycoder.familyphotos.core.data.model.network.CreateUserShareRequest
import net.theluckycoder.familyphotos.core.data.model.network.SharedNetworkFolderDto
import net.theluckycoder.familyphotos.core.data.model.network.UpdateShareRequest
import net.theluckycoder.familyphotos.core.data.model.network.UserDto
import net.theluckycoder.familyphotos.core.data.model.sharing.SharedFolderAccess
import net.theluckycoder.familyphotos.core.data.remote.SharingService
import net.theluckycoder.familyphotos.core.data.remote.UserService
import retrofit2.Response
import java.io.IOException
import javax.inject.Inject

@Reusable
class SharingRepository @Inject internal constructor(
    private val sharingService: Lazy<SharingService>,
    private val userService: Lazy<UserService>,
    private val sharedActivityStore: SharedActivityStore,
) {

    private var cachedMembers: List<UserDto> = emptyList()

    suspend fun getFolderShares(folderId: Long): SharedFolderAccess {
        val availableMembers = getAvailableMembers()
            ?: return SharedFolderAccess.EMPTY

        val response = request("Failed to get folder shares") {
            sharingService.get().getFolderShares(folderId)
        } ?: return SharedFolderAccess.EMPTY.copy(folderId = folderId)
        if (!response.isSuccessful) {
            Log.e(TAG, "Failed to get folder shares: ${response.errorBody()?.string()}")
            return SharedFolderAccess.EMPTY.copy(folderId = folderId)
        }
        val folderShares =
            response.body() ?: return SharedFolderAccess.EMPTY.copy(folderId = folderId)

        return SharedFolderAccess(
            folderId = folderId,
            sharedWith = folderShares.mapNotNull {
                val userId = it.granteeId ?: return@mapNotNull null
                val name = availableMembers.find { member -> member.userId == userId }?.displayName
                    ?: userId
                SharedFolderAccess.Member(
                    shareId = it.id,
                    userId = userId,
                    userDisplayName = name,
                    canUpload = it.canUpload,
                    canDelete = it.canDelete,
                    expiresAt = it.expiresAt,
                )
            },
            links = folderShares.mapNotNull {
                SharedFolderAccess.Link(
                    sharedId = it.id,
                    token = it.token ?: return@mapNotNull null,
                    canUpload = it.canUpload,
                    expiresAt = it.expiresAt
                )
            },
            availableMembers = availableMembers,
        )
    }

    suspend fun createUserShare(
        folderId: Long,
        granteeId: String,
        canUpload: Boolean = false,
        canDelete: Boolean = false,
        expiresAt: Long? = null,
    ): SharedNetworkFolderDto? {
        val response = request("Failed to create user share") {
            sharingService.get().createUserShare(
                CreateUserShareRequest(
                    folderId = folderId,
                    granteeId = granteeId,
                    canUpload = canUpload,
                    canDelete = canDelete,
                    expiresAt = expiresAt,
                )
            )
        } ?: return null
        if (!response.isSuccessful) {
            Log.e(TAG, "Failed to create user share: ${response.errorBody()?.string()}")
            return null
        }
        return response.body()
    }

    suspend fun createLinkShare(
        folderId: Long,
        canUpload: Boolean = false,
        expiresAt: Long?,
    ): SharedNetworkFolderDto? {
        val response = request("Failed to create link share") {
            sharingService.get().createLinkShare(
                CreateLinkShareRequest(
                    folderId = folderId,
                    canUpload = canUpload,
                    expiresAt = expiresAt,
                )
            )
        } ?: return null
        if (!response.isSuccessful) {
            Log.e(TAG, "Failed to create link share: ${response.errorBody()?.string()}")
            return null
        }
        return response.body()
    }

    suspend fun updateShare(
        shareId: Long,
        canUpload: Boolean,
        canDelete: Boolean,
    ): SharedNetworkFolderDto? {
        val response = request("Failed to update share") {
            sharingService.get().updateShare(
                shareId,
                UpdateShareRequest(
                    canUpload = canUpload,
                    canDelete = canDelete,
                )
            )
        } ?: return null
        if (!response.isSuccessful) {
            Log.e(TAG, "Failed to update share: ${response.errorBody()?.string()}")
            return null
        }
        return response.body()
    }

    suspend fun revokeShare(shareId: Long): Boolean {
        val response = request("Failed to revoke share") {
            sharingService.get().revokeShare(shareId)
        } ?: return false
        if (!response.isSuccessful) {
            Log.e(TAG, "Failed to revoke share: ${response.errorBody()?.string()}")
        }
        return response.isSuccessful
    }

    private suspend fun getAvailableMembers(): List<UserDto>? {
        cachedMembers.ifEmpty { null }?.let { return it }

        val response = request("Failed to get members") {
            userService.get().getMembersList()
        } ?: return null
        if (!response.isSuccessful) {
            Log.e(TAG, "Failed to get members: ${response.errorBody()?.string()}")
            return null
        }
        val members = response.body() ?: emptyList()
        cachedMembers = members
        // Notifications are built in the background, where the members can't be fetched
        sharedActivityStore.saveMembers(members)
        return members
    }

    // TODO Add a screen to manage all the shared links
    private suspend fun getMyShares(): List<SharedNetworkFolderDto>? {
        val response = request("Failed to get my shares") {
            sharingService.get().getMyShares()
        } ?: return null
        if (!response.isSuccessful) {
            Log.e(TAG, "Failed to get my shares: ${response.errorBody()?.string()}")
            return null
        }
        return response.body()
    }

    private suspend fun <T> request(
        errorMessage: String,
        call: suspend () -> Response<T>,
    ): Response<T>? = try {
        call()
    } catch (e: IOException) {
        Log.e(TAG, errorMessage, e)
        null
    }

    companion object {
        private const val TAG = "SharingRepository"
    }
}