package net.theluckycoder.familyphotos.core.data.remote

import net.theluckycoder.familyphotos.core.data.model.network.CreateLinkShareRequest
import net.theluckycoder.familyphotos.core.data.model.network.CreateUserShareRequest
import net.theluckycoder.familyphotos.core.data.model.network.SharedNetworkFolderDto
import net.theluckycoder.familyphotos.core.data.model.network.UpdateShareRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

internal interface SharingService {

    @GET("/api/sharing")
    suspend fun getMyShares(): Response<List<SharedNetworkFolderDto>>

    @GET("/api/sharing/folder/{folder_id}")
    suspend fun getFolderShares(@Path("folder_id") folderId: Long): Response<List<SharedNetworkFolderDto>>

    @POST("/api/sharing")
    suspend fun createUserShare(@Body body: CreateUserShareRequest): Response<SharedNetworkFolderDto>

    @POST("/api/sharing")
    suspend fun createLinkShare(@Body body: CreateLinkShareRequest): Response<SharedNetworkFolderDto>

    @PUT("/api/sharing/{share_id}")
    suspend fun updateShare(
        @Path("share_id") shareId: Long,
        @Body body: UpdateShareRequest
    ): Response<SharedNetworkFolderDto>

    @DELETE("/api/sharing/{share_id}")
    suspend fun revokeShare(@Path("share_id") shareId: Long): Response<Void>
}