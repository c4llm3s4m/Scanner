package com.siam.perpradarscanner.data.rule

import com.siam.perpradarscanner.data.model.ScannerRowState

class TelemetryHistoryBuffer {
    private val buffers = HashMap<Pair<String, String>, ArrayDeque<ScannerRowState>>()

    @Synchronized
    fun record(row: ScannerRowState) {
        val key = row.symbol to row.timeframe
        val deque = buffers.getOrPut(key) { ArrayDeque(MAX_HISTORY_SCANS + 1) }
        deque.addLast(row)
        while (deque.size > MAX_HISTORY_SCANS) {
            deque.removeFirst()
        }
    }

    @Synchronized
    fun latest(symbol: String, timeframe: String): ScannerRowState? =
        buffers[symbol to timeframe]?.lastOrNull()

    @Synchronized
    fun scansAgo(symbol: String, timeframe: String, scansBack: Int): ScannerRowState? {
        if (scansBack < 0) return null
        val deque = buffers[symbol to timeframe] ?: return null
        val targetIndex = deque.size - 1 - scansBack
        if (targetIndex < 0 || targetIndex >= deque.size) return null
        return deque[targetIndex]
    }

    @Synchronized
    fun history(symbol: String, timeframe: String): List<ScannerRowState> =
        buffers[symbol to timeframe]?.toList() ?: emptyList()

    @Synchronized
    fun clear() {
        buffers.clear()
    }

    companion object {
        const val MAX_HISTORY_SCANS = 10
    }
}
