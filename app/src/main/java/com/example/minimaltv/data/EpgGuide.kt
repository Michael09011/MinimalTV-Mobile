package com.example.minimaltv.data

import com.example.minimaltv.data.model.Channel
import com.example.minimaltv.data.model.EpgProgram
import com.example.minimaltv.data.parser.EpgSchedule
import java.text.Normalizer
import java.util.Locale

data class ChannelGuide(val current: EpgProgram?, val next: EpgProgram?, val progress: Float)

class EpgGuide(schedule: EpgSchedule) {
    private val programs = schedule.programs.groupBy { it.channelId }
        .mapValues { (_, rows) -> rows.sortedBy { it.startTime } }
    private val ids = schedule.names.keys + programs.keys
    private val aliases = ids.flatMap { id -> (schedule.names[id].orEmpty() + id).map { it to id } }
    private val exact = index(::normalized)
    private val quality = index { normalized(it).replace(qualitySuffix, "").trim() }

    private fun index(key: (String) -> String) = aliases.groupBy({ key(it.first) }, { it.second })
        .mapValues { (_, ids) -> ids.distinct().singleOrNull() }

    fun lookup(channel: Channel, now: Long): ChannelGuide? {
        val names = listOf(channel.tvgName, channel.name).map(::normalized).filter { it.isNotEmpty() }
        val id = channel.tvgId.takeIf { it in ids }
            ?: names.firstNotNullOfOrNull { exact[it] }
            ?: names.firstNotNullOfOrNull { name ->
                if (exact.containsKey(name)) null else quality[name.replace(qualitySuffix, "").trim()]
            } ?: return null
        val rows = programs[id].orEmpty()
        val current = rows.lastOrNull { it.startTime <= now && now < it.endTime }
        val next = rows.firstOrNull { it.startTime > now && (current == null || it.startTime >= current.endTime) }
        if (current == null && next == null) return null
        val progress = current?.let { (now - it.startTime).toFloat() / (it.endTime - it.startTime) } ?: 0f
        return ChannelGuide(current, next, progress)
    }

    private fun normalized(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT).trim().replace(spaces, " ")

    private companion object {
        val spaces = Regex("""\s+""")
        val qualitySuffix = Regex("""(?:\s+|\s*\()(?:hd|sd|fhd|uhd|4k)\)?$""")
    }
}
