package com.jarvis.assistant.ui.orb

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A unit-sphere point produced via Fibonacci lattice distribution. */
data class SpherePoint(
    val x: Float,
    val y: Float,
    val z: Float
)

/** Projected 2D dot ready for Canvas rendering. */
data class ProjectedDot(
    val screenX: Float,
    val screenY: Float,
    val depth: Float,      // normalized -1 (back) .. +1 (front)
    val perspective: Float
)

/** Generates 700 evenly spaced points on a unit sphere and projects them to 2D. */
class FibonacciSphere(pointCount: Int = DEFAULT_POINT_COUNT) {

    val points: Array<SpherePoint> = Array(pointCount) { i ->
        val goldenAngle = PI * (3.0 - sqrt(5.0))
        val y = 1.0 - (i.toDouble() / (pointCount - 1).coerceAtLeast(1)) * 2.0
        val radius = sqrt((1.0 - y * y).coerceAtLeast(0.0))
        val theta = goldenAngle * i
        SpherePoint(
            x = (cos(theta) * radius).toFloat(),
            y = y.toFloat(),
            z = (sin(theta) * radius).toFloat()
        )
    }

    /**
     * Rotates points around Y and X axes and applies radial spread + perspective projection:
     * perspective = 2.8f / (2.8f - z2 * 0.6f)
     */
    fun project(
        rotY: Float,
        rotX: Float,
        radialScale: Float,
        centerX: Float,
        centerY: Float,
        baseRadius: Float,
        out: Array<ProjectedDot>
    ) {
        val cosY = cos(rotY)
        val sinY = sin(rotY)
        val cosX = cos(rotX)
        val sinX = sin(rotX)

        for (i in points.indices) {
            val p = points[i]
            val px = p.x * radialScale
            val py = p.y * radialScale
            val pz = p.z * radialScale

            // Rotate around Y axis
            val x1 = px * cosY + pz * sinY
            val z1 = -px * sinY + pz * cosY

            // Rotate around X axis
            val y2 = py * cosX - z1 * sinX
            val z2 = py * sinX + z1 * cosX

            val persp = 2.8f / (2.8f - z2 * 0.6f)
            val sx = centerX + x1 * baseRadius * persp
            val sy = centerY + y2 * baseRadius * persp
            val depth = (z2 / radialScale.coerceAtLeast(0.001f)).coerceIn(-1f, 1f)

            out[i] = ProjectedDot(
                screenX = sx,
                screenY = sy,
                depth = depth,
                perspective = persp
            )
        }
    }

    companion object {
        const val DEFAULT_POINT_COUNT = 700
    }
}
