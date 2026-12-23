package com.example.freestride.location

import com.example.freestride.data.model.RecordedPoint

/**
 * Append-only list of recorded points. [add] returns a read-only view without copying, so a long
 * workout does not copy its whole track on every GPS fix. Start over with a new instance: views
 * that were already handed out must never change.
 */
class TrackPointLog(initial: List<RecordedPoint> = emptyList()) {
    private var points = arrayOfNulls<RecordedPoint>(maxOf(256, initial.size * 2))
    private var size = 0

    init {
        initial.forEach { points[size++] = it }
    }

    fun add(point: RecordedPoint): List<RecordedPoint> {
        if (size == points.size) points = points.copyOf(size * 2)
        points[size++] = point
        return View(points, size)
    }

    private class View(
        private val points: Array<RecordedPoint?>,
        override val size: Int
    ) : AbstractList<RecordedPoint>(), RandomAccess {
        override fun get(index: Int): RecordedPoint {
            if (index !in 0 until size) throw IndexOutOfBoundsException("index $index, size $size")
            return points[index]!!
        }
    }
}
