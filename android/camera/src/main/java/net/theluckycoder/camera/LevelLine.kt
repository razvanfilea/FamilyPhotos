package net.theluckycoder.camera

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val LEVEL_TOLERANCE_DEGREES = 1f
private const val MIN_UPRIGHT_GRAVITY = 4f
private const val SMOOTHING = 0.2f

@Composable
internal fun LevelLine(modifier: Modifier = Modifier) {
    val angle = rememberHorizonAngle() ?: return
    val straightAngle = (angle / 90f).roundToInt() * 90f
    val isLevel = abs(angle - straightAngle) <= LEVEL_TOLERANCE_DEGREES
    val lineColor = if (isLevel) MaterialTheme.colorScheme.primary else Color.White

    Canvas(modifier.fillMaxSize()) {
        val halfLine = 56.dp.toPx()
        val markStart = halfLine + 8.dp.toPx()
        val markEnd = markStart + 20.dp.toPx()
        val stroke = 2.dp.toPx()
        val outline = 4.dp.toPx()
        val outlineColor = Color.Black.copy(alpha = 0.35f)

        fun drawSegment(color: Color, from: Float, to: Float) {
            val start = Offset(center.x + from, center.y)
            val end = Offset(center.x + to, center.y)
            drawLine(outlineColor, start, end, outline, StrokeCap.Round)
            drawLine(color, start, end, stroke, StrokeCap.Round)
        }

        rotate(straightAngle) {
            drawSegment(lineColor, -markEnd, -markStart)
            drawSegment(lineColor, markStart, markEnd)
        }
        rotate(if (isLevel) straightAngle else angle) {
            drawSegment(lineColor, -halfLine, halfLine)
        }
    }
}

@Composable
private fun rememberHorizonAngle(): Float? {
    val context = LocalContext.current
    var angle by remember { mutableStateOf<Float?>(null) }

    LifecycleResumeEffect(context) {
        val sensorManager = context.getSystemService(SensorManager::class.java)
        val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            private var x = 0f
            private var y = 0f
            private var hasReading = false

            override fun onSensorChanged(event: SensorEvent) {
                val weight = if (hasReading) SMOOTHING else 1f
                hasReading = true
                x += (event.values[0] - x) * weight
                y += (event.values[1] - y) * weight
                angle = if (hypot(x, y) < MIN_UPRIGHT_GRAVITY) {
                    null
                } else {
                    Math.toDegrees(atan2(x, y).toDouble()).toFloat()
                }
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        if (sensor != null) {
            sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        }
        onPauseOrDispose { sensorManager.unregisterListener(listener) }
    }

    return angle
}
