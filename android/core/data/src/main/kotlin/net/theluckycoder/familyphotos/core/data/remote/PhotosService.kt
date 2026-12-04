package net.theluckycoder.familyphotos.core.data.remote

import net.theluckycoder.familyphotos.core.data.model.network.CheckHashesRequest
import net.theluckycoder.familyphotos.core.data.model.network.CheckHashesResponse
import net.theluckycoder.familyphotos.core.data.model.network.ExifFieldDto
import net.theluckycoder.familyphotos.core.data.model.network.NetworkPhotoDto
import net.theluckycoder.familyphotos.core.data.model.network.StorageStatisticsDto
import net.theluckycoder.familyphotos.core.data.model.network.UpdatePhotosDateRequest
import okhttp3.MultipartBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

internal interface PhotosService {

    @Streaming
    @GET("/api/download/{id}")
    suspend fun downloadPhoto(
        @Path("id") id: Long
    ): ResponseBody?

    @GET("/api/exif/{id}")
    suspend fun getPhotoExif(
        @Path("id") id: Long
    ): Response<List<ExifFieldDto>>

    @GET("/api/duplicates")
    suspend fun getDuplicates(): Response<List<List<Long>>>

    @Multipart
    @POST("/api/upload")
    suspend fun uploadPhoto(
        @Query("time_created") timeCreated: String,
        @Query("folder_id") folderId: Long?,
        @Query("make_public") makePublic: Boolean?,
        @Query("hash") hash: String?,
        @Part file: MultipartBody.Part,
    ): Response<NetworkPhotoDto>

    @POST("/api/upload/check-hashes")
    suspend fun checkHashes(
        @Body request: CheckHashesRequest,
    ): Response<CheckHashesResponse>

    @POST("/api/trash")
    suspend fun trashPhotos(
        @Body photoIds: List<Long>,
    ): Response<List<NetworkPhotoDto>>

    @POST("/api/trash/restore")
    suspend fun restorePhotos(
        @Body photoIds: List<Long>,
    ): Response<List<NetworkPhotoDto>>

    @DELETE("/api/delete/{photo_id}")
    suspend fun deletePhoto(
        @Path("photo_id") photoId: Long,
    ): Response<Void>

    @POST("/api/move")
    suspend fun movePhotos(
        @Query("make_public") makePublic: Boolean?,
        @Query("target_folder_id") targetFolderId: Long?,
        @Body photoId: List<Long>,
    ): Response<List<NetworkPhotoDto>>

    @POST("/api/photos/date")
    suspend fun updatePhotosDate(
        @Body request: UpdatePhotosDateRequest,
    ): Response<List<NetworkPhotoDto>>

    @GET("/api/favorite")
    suspend fun getFavorites(): Response<List<Long>>

    @POST("/api/favorite/{photo_id}")
    suspend fun addFavorite(@Path("photo_id") photoId: Long): Response<Void>

    @DELETE("/api/favorite/{photo_id}")
    suspend fun removeFavorite(@Path("photo_id") photoId: Long): Response<Void>

    @GET("/api/stats")
    suspend fun getStorageStatistics(): Response<StorageStatisticsDto>
}
