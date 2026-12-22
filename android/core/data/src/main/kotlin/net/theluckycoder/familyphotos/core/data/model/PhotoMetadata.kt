package net.theluckycoder.familyphotos.core.data.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class PhotoMetadata(
    @SerialName("width") val width: Int? = null,
    @SerialName("height") val height: Int? = null,
    @SerialName("megapixels") val megapixels: Float? = null,
    @SerialName("camera_model") val cameraModel: String? = null,
    @SerialName("lens_model") val lensModel: String? = null,
    @SerialName("f_number") val fNumber: Float? = null,
    @SerialName("exposure") val exposure: String? = null,
    @SerialName("focal_length_mm") val focalLengthMm: Float? = null,
    @SerialName("iso") val iso: Long? = null,
    @SerialName("gps") val gps: GpsLocation? = null,
)

@Immutable
@Serializable
data class GpsLocation(
    @SerialName("lat") val latitude: Double,
    @SerialName("lon") val longitude: Double,
)
