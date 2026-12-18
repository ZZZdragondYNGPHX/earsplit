package com.earsplit.core.monitor

import com.earsplit.model.*

const val STARTED = 2
const val PAUSED = 3
const val AAUDIO = 13

fun playerName(type: Int) = when (type) {
    1 -> "AudioTrack"
    2 -> "MediaPlayer"
    3 -> "SoundPool"
    AAUDIO -> "AAudio"
    else -> "Player($type)"
}

object DumpsysAudioParser {
    private val id = Regex("""(?i)^\s*(?:\(not logged\)\s*)?(?:AudioPlaybackConfiguration\s+)?(?:piid|ID)\s*[:=]\s*(\d+)""")
    private val client = Regex("""u/pid:\s*(\d+)\s*/\s*(\d+)""")
    private val state = Regex("""(?i)\bstate:\s*(\w+)""")
    private val session = Regex("""(?i)\bsession(?:Id)?\s*[:=]\s*(-?\d+)""")
    private val usage = Regex("""(?i)\busage\s*[:=]\s*(?:USAGE_)?(\w+)""")
    private val type = Regex("""(?i)\btype:\s*([\w.]+)""")
    private val states = mapOf("released" to 0, "idle" to 1, "started" to STARTED, "paused" to PAUSED, "stopped" to 4)
    private val usages = mapOf("UNKNOWN" to 0, "MEDIA" to 1, "VOICE_COMMUNICATION" to 2,
        "VOICE_COMMUNICATION_SIGNALLING" to 3, "ALARM" to 4, "NOTIFICATION" to 5,
        "NOTIFICATION_RINGTONE" to 6, "ASSISTANCE_NAVIGATION_GUIDANCE" to 12, "GAME" to 14)
    private fun Regex.field(line: String) = find(line)?.groupValues?.get(1).orEmpty()

    fun parseAudio(text: String) = text.lineSequence().mapNotNull(::parseAudioLine).toList()

    private fun parseAudioLine(line: String): PlaybackStreamSnapshot? {
        val piid = id.field(line).toIntOrNull() ?: return null
        val (_, uid, pid) = client.find(line)?.groupValues ?: return null
        val kind = type.field(line).substringAfterLast('.').lowercase()
        val player = when (kind) {
            "audiotrack" -> 1
            "mediaplayer" -> 2
            "soundpool" -> 3
            "aaudio" -> AAUDIO
            else -> kind.toIntOrNull() ?: -1
        }
        val status = state.field(line).lowercase()
        val attr = usage.field(line).uppercase()
        return PlaybackStreamSnapshot(piid, uid.toIntOrNull() ?: return null,
            pid.toIntOrNull() ?: return null, session.field(line).toIntOrNull() ?: -1,
            states[status] ?: status.toIntOrNull() ?: -1, player,
            usages[attr] ?: attr.toIntOrNull() ?: if (attr.isEmpty()) 0 else -1)
    }

    private val track = Regex("""^(?:(F\d+)\s+)?(?:[SP?]\s+)?\d+\s+yes\s+(\d+)(?:\s*/\s*(\d+))?\s+(-?\d+)\s+""", RegexOption.IGNORE_CASE)
    private val inactive = Regex("""^(?:(?:F\d+|[SP?])\s+)*\d+\s+NO\s+""")
    private val mmap = Regex("""^(\d+)(?:\s*/\s*(\d+))?\s+(-?\d+)\s+""")
    private val flag = Regex("""FAST|DIRECT|OFFLOAD|MMAP|SPATIALIZER""")
    private val outputBits = Regex("""(?i)flags\s*[:=]?\s*0x([0-9a-f]+)""")
    private val space = Regex("""\s+""")

    fun parseAudioFlinger(text: String): List<TrackDiagnostic> = buildList {
        forEachTrack(text) { track, _, _, _ -> add(track) }
    }

    private fun forEachTrack(text: String, accept: (TrackDiagnostic, List<String>, String, String) -> Unit) {
        var thread = mutableListOf<String>()
        var header = ""
        var input = false
        var columns = emptyList<String>()
        var flags = emptySet<String>()
        for (raw in text.lineSequence()) {
            val line = raw.trim().uppercase()
            if (line.startsWith("OUTPUT THREAD") || line.startsWith("INPUT THREAD")) {
                input = line.startsWith("INPUT")
                thread = mutableListOf(raw)
                flags = namedFlags(line)
                columns = emptyList()
                header = ""
            } else if (input) continue
            else if ("SESSION" in line && "FLAGS" in line) {
                header = raw
                columns = if ("SOURCE" in line) emptyList() else line.split(space)
            } else if (columns.isEmpty()) {
                val output = line.startsWith("AUDIOSTREAMOUT:") || line.startsWith("OUTPUT FLAGS") ||
                    line.startsWith("FLAGS")
                if (header.isEmpty() && thread.isNotEmpty() &&
                    (output || line.startsWith("CHANNEL MASK:") || line.startsWith("DEVICE:") ||
                        line.startsWith("OUTPUT DEVICE"))) {
                    thread += raw
                }
                if (output) flags = flags + namedFlags(line) + outputFlags(outputBits.field(line))
            } else {
                val row = line.split(space)
                fun column(name: String) = row.getOrNull(columns.indexOf(name))
                // AOSP 的 Flags 为控制块或属性位，不能当作 AUDIO_OUTPUT_FLAG_*。
                val match = track.find(line)
                val mm = if (columns.first().startsWith("CLIENT") && "ACTIVE" !in columns) mmap.find(line) else null
                val diagnostic = when {
                    inactive.containsMatchIn(line) -> continue
                    match != null -> {
                        val (_, fast, pid, uid, sid) = match.groupValues
                        TrackDiagnostic(sid.toIntOrNull() ?: continue, uid.toIntOrNull() ?: -1,
                            pid.toIntOrNull() ?: continue, flags + namedFlags(line) +
                                if (fast.isNotEmpty()) setOf("FAST") else emptySet())
                    }
                    mm != null -> {
                        val (_, pid, uid, sid) = mm.groupValues
                        TrackDiagnostic(sid.toIntOrNull() ?: continue, uid.toIntOrNull() ?: -1,
                            pid.toIntOrNull() ?: continue, flags + "MMAP")
                    }
                    "TYPE" !in columns && column("SESSION")?.toIntOrNull() != null -> {
                        if (column("ACTIVE") in listOf("NO", "0", "FALSE")) continue
                        val pid = column("PID") ?: column("CLNT") ?: column("CLIENT")
                        TrackDiagnostic(column("SESSION")!!.toInt(), column("UID")?.toIntOrNull() ?: -1,
                            pid?.toIntOrNull() ?: -1, flags + namedFlags(line))
                    }
                    else -> {
                        columns = emptyList()
                        continue
                    }
                }
                accept(diagnostic, thread, header, raw)
            }
        }
    }

    private val chainHeader = Regex("""(?i)^(?:\d+\s+)?(Orphan\s+)?Effect Chains?\s*:?\s*$""")
    private val chainSession = Regex(
        """(?i)^(?:(?:\d+\s+)?effects?(?:\s+chain)?\s+(?:for\s+)?)?session(?:\s*id)?[\s:=#]+(-?\d+)\b""",
    )

    fun diagnosticDump(audio: String, flinger: String, uids: Set<Int>, sessionIds: Set<Int>): String {
        val sessions = sessionIds.filterTo(mutableSetOf()) { it > 0 }
        val result = StringBuilder()
        var remaining = 16 * 1024
        fun append(raw: String) {
            val size = raw.toByteArray().size + 1
            if (size <= remaining) {
                result.appendLine(raw)
                remaining -= size
            }
        }
        fun matches(uid: Int, sid: Int) = (uid >= 0 && uid in uids) || sid in sessions

        for (raw in audio.lineSequence()) {
            val player = parseAudioLine(raw) ?: continue
            if (matches(player.uid, player.sessionId)) {
                append(raw)
                if (player.sessionId > 0) sessions += player.sessionId
            }
        }
        var lastThread: List<String>? = null
        var lastHeader = ""
        forEachTrack(flinger) { track, thread, header, raw ->
            if (matches(track.uid, track.sessionId)) {
                if (lastThread !== thread) {
                    thread.forEach(::append)
                    lastThread = thread
                    lastHeader = ""
                }
                if (lastHeader != header) append(header)
                lastHeader = header
                append(raw)
                if (track.sessionId > 0) sessions += track.sessionId
            }
        }

        // AOSP: N Effect Chains → N effects for session X → Effect ID / 状态表 → Local log。
        var currentThread: String? = lastThread?.firstOrNull()
        var threadLine: String? = null
        var header: String? = null
        var selected = false
        var input = false
        var orphan = false
        for (raw in flinger.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("Input thread", true) || line.startsWith("Output thread", true)) {
                input = line.startsWith("Input", true)
                threadLine = if (input) null else raw
                header = null
                selected = false
            } else if (chainHeader.matches(line)) {
                orphan = line.contains("Orphan", ignoreCase = true)
                if (orphan) threadLine = null
                header = if (input && !orphan) null else raw
                selected = false
            } else if (header != null) {
                val sid = chainSession.field(line).toIntOrNull()
                if (sid != null) {
                    selected = sid in sessions || (!orphan && sid == 0)
                    if (selected && header.isNotEmpty()) {
                        if (!orphan && threadLine != null && threadLine != currentThread) {
                            append(threadLine)
                            currentThread = threadLine
                        }
                        if (orphan) currentThread = null
                        append(header)
                        header = ""
                    }
                } else if (line.isBlank()) {
                    selected = false
                } else if (line.startsWith("Local log", true) ||
                    (raw.firstOrNull()?.isWhitespace() == false && line.endsWith(':'))) {
                    header = null
                    selected = false
                }
                if (selected) append(raw)
            }
        }
        return result.toString()
    }

    private fun namedFlags(text: String) = flag.findAll(text).map { it.value }.toSet()
    private fun outputFlags(hex: String) = buildSet {
        val bits = hex.toIntOrNull(16) ?: return@buildSet
        if (bits and 1 != 0) add("DIRECT")
        if (bits and 4 != 0) add("FAST")
        if (bits and 0x10 != 0) add("OFFLOAD")
        if (bits and 0x4000 != 0) add("MMAP")
        if (bits and 0x40000 != 0) add("SPATIALIZER")
    }
}

fun PlaybackStreamSnapshot.matches(track: TrackDiagnostic) =
    (track.uid == uid || track.uid < 0 && track.pid == pid) &&
        (track.pid < 0 || track.pid == pid) && (sessionId <= 0 || sessionId == track.sessionId)
