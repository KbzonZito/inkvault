package dev.martinvergara.pizarra.editor

import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent

/**
 * Development aid: how long pen samples wait between the touchscreen and the app, per stroke.
 * Each sample's age is measured when the app handles it (batched samples are older). Ink draws
 * a sample on the front buffer as soon as it is handled, so this is most of the latency the app
 * controls; the display's own refresh adds the rest, which only a camera can measure.
 */
class LatencyProbe {
    private val ages = ArrayList<Long>(512)
    private var batches = 0

    /** Last stroke's summary, shown on the canvas in development builds. */
    var summary: String? = null
        private set

    fun start() { ages.clear(); batches = 0 }

    fun sample(ev: MotionEvent) {
        val now = SystemClock.uptimeMillis()
        for (h in 0 until ev.historySize) ages.add(now - ev.getHistoricalEventTime(h))
        ages.add(now - ev.eventTime)
        batches++
    }

    fun finish() {
        if (ages.size < 5) return
        val sorted = ages.sorted()
        val avg = ages.average()
        val p95 = sorted[(sorted.size * 0.95).toInt().coerceAtMost(sorted.size - 1)]
        val perBatch = ages.size.toDouble() / batches
        summary = "input→app: avg %.1f ms · p95 %d ms · %d samples · %.1f per event".format(avg, p95, ages.size, perBatch)
        Log.i(TAG, summary!!)
    }

    companion object {
        const val TAG = "InkvaultLatency"
    }
}
