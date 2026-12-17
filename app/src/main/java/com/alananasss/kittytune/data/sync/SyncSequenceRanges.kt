package com.alananasss.kittytune.data.sync

data class SyncSeqRange(val first: Long, val last: Long)

internal fun syncSequenceRanges(events: List<Pair<String, Long>>): Map<String, List<SyncSeqRange>> =
    events.groupBy({ it.first }, { it.second }).mapValues { (_, values) ->
        val result = ArrayList<SyncSeqRange>()
        for (seq in values.filter { it > 0 }.distinct().sorted()) {
            val tail=result.lastOrNull()
            if (tail != null && tail.last < Long.MAX_VALUE && seq == tail.last + 1) result[result.lastIndex]=tail.copy(last=seq)
            else result.add(SyncSeqRange(seq,seq))
        }
        result
    }

internal fun syncRangeContains(ranges: List<SyncSeqRange>?, seq: Long): Boolean =
    ranges.orEmpty().any { it.first > 0 && it.last >= it.first && seq >= it.first && seq <= it.last }
