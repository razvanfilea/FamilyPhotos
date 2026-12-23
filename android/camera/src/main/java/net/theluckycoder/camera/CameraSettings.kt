package net.theluckycoder.camera

import android.content.Context
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.camera.core.ImageCapture
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.extensions.ExtensionMode
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.enums.enumEntries
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

internal enum class FlashMode(val captureMode: Int, val label: String, @param:DrawableRes val icon: Int) {
    OFF(ImageCapture.FLASH_MODE_OFF, "Flash off", R.drawable.flash_off),
    AUTO(ImageCapture.FLASH_MODE_AUTO, "Flash auto", R.drawable.flash_auto),
    ON(ImageCapture.FLASH_MODE_ON, "Flash on", R.drawable.flash_on),
}

internal enum class PhotoRatio(
    val widthToHeight: Float,
    val label: String,
    private val strategy: AspectRatioStrategy,
) {
    RATIO_4_3(
        3f / 4f,
        "4:3",
        AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
    ),
    RATIO_16_9(
        9f / 16f,
        "16:9",
        AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
    ),
    SQUARE(
        1f,
        "1:1",
        AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
    );

    val previewSelector: ResolutionSelector
        get() = ResolutionSelector.Builder()
            .setAspectRatioStrategy(strategy)
            .build()

    val captureSelector: ResolutionSelector
        get() = ResolutionSelector.Builder()
            .setAspectRatioStrategy(strategy)
            .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
            .build()
}

internal enum class LightMode(val extensionMode: Int?, val label: String) {
    OFF(null, "HDR and night off"),
    HDR(ExtensionMode.HDR, "HDR on"),
    NIGHT(ExtensionMode.NIGHT, "Night on, hold still"),
}

internal enum class GridMode(val label: String) {
    OFF("Off"),
    RULE_OF_THIRDS("3×3"),
    GOLDEN_RATIO("Golden"),
}

internal enum class TimerMode(val seconds: Int, val label: String) {
    OFF(0, "Timer off"),
    THREE_SECONDS(3, "Timer 3 seconds"),
    TEN_SECONDS(10, "Timer 10 seconds"),
}

internal inline fun <reified T : Enum<T>> T.next(): T {
    val entries = enumEntries<T>()
    return entries[(ordinal + 1) % entries.size]
}

private val Context.cameraDataStore by preferencesDataStore("camera_settings")

@Stable
internal class CameraSettings private constructor(
    private val dataStore: DataStore<Preferences>,
    private val stored: Preferences,
) {
    var flash by enumSetting("flash", FlashMode.OFF)
    var ratio by enumSetting("ratio", PhotoRatio.RATIO_4_3)
    var grid by enumSetting("grid", GridMode.OFF)
    var light by enumSetting("light", LightMode.OFF)
    var level by booleanSetting("level", false)
    var mirrorSelfies by booleanSetting("mirror_selfies", false)
    var dateStamp by booleanSetting("date_stamp", true)

    private fun booleanSetting(name: String, default: Boolean): Setting<Boolean, Boolean> {
        val key = booleanPreferencesKey(name)
        return Setting(key, stored[key] ?: default) { it }
    }

    private inline fun <reified T : Enum<T>> enumSetting(
        name: String,
        default: T,
    ): Setting<T, String> {
        val key = stringPreferencesKey(name)
        val initial = enumEntries<T>().firstOrNull { it.name == stored[key] } ?: default
        return Setting(key, initial) { it.name }
    }

    private inner class Setting<T, S>(
        private val key: Preferences.Key<S>,
        initial: T,
        private val serialize: (T) -> S,
    ) : ReadWriteProperty<CameraSettings, T> {
        private var state by mutableStateOf(initial)

        override fun getValue(thisRef: CameraSettings, property: KProperty<*>): T = state

        override fun setValue(thisRef: CameraSettings, property: KProperty<*>, value: T) {
            state = value
            writeScope.launch {
                try {
                    dataStore.edit { it[key] = serialize(value) }
                } catch (e: IOException) {
                    Log.w("CameraSettings", "Failed to save ${key.name}", e)
                }
            }
        }
    }

    companion object {
        private val writeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        suspend fun load(context: Context): CameraSettings {
            val dataStore = context.applicationContext.cameraDataStore
            val stored = try {
                dataStore.data.first()
            } catch (e: IOException) {
                Log.w("CameraSettings", "Failed to load the settings", e)
                emptyPreferences()
            }
            return CameraSettings(dataStore, stored)
        }
    }
}
