// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.register

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.RoamingType
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import jp.titze.intellij.helix.settings.HelixSettings
import java.util.concurrent.TimeUnit

enum class HelixYankSourceKind(val badge: String?) {
    YANK(null),
    DELETE("[del]"),
    CLIPBOARD("[clip]"),
}

data class HelixYankHistoryEntry(
    val text: String,
    val isLinewise: Boolean = false,
    val pieces: List<String> = listOf(text),
    val timestamp: Long = System.currentTimeMillis(),
    val sourceKind: HelixYankSourceKind = HelixYankSourceKind.YANK,
    val sourceFileName: String? = null,
) {
    val normalizedPieces: List<String> = pieces.ifEmpty { listOf(text) }

    val previewText: String = formatSingleLinePreview()

    val tagText: String? = buildTagText()

    private val textLower: String = text.take(MAX_MATCH_CHARS).lowercase()
    private val fileLower: String = sourceFileName?.lowercase().orEmpty()
    private val tagLower: String = tagText?.lowercase().orEmpty()

    fun toRegisterEntry(): HelixRegisterEntry = HelixRegisterEntry(
        text = text,
        isLinewise = isLinewise,
        pieces = normalizedPieces,
    )

    fun formatPreviewText(): String {
        if (normalizedPieces.size <= 1) {
            return text.replace("\r\n", "\n")
        }
        return normalizedPieces.mapIndexed { idx, piece ->
            val normalized = piece.replace("\r\n", "\n").trimEnd('\n')
            if (normalized.contains('\n')) {
                "[$idx]\n$normalized"
            } else {
                "[$idx] $normalized"
            }
        }.joinToString("\n")
    }

    fun formatRelativeAge(nowMs: Long = System.currentTimeMillis()): String {
        val elapsedMs = (nowMs - timestamp).coerceAtLeast(0L)
        val seconds = TimeUnit.MILLISECONDS.toSeconds(elapsedMs)
        return when {
            seconds < SECONDS_PER_MINUTE -> "${seconds}s ago"
            seconds < SECONDS_PER_HOUR -> "${seconds / SECONDS_PER_MINUTE}m ago"
            seconds < SECONDS_PER_DAY -> "${seconds / SECONDS_PER_HOUR}h ago"
            else -> "${seconds / SECONDS_PER_DAY}d ago"
        }
    }

    fun matches(query: String): Boolean = matchesNormalized(query.trim().lowercase())

    internal fun matchesNormalized(q: String): Boolean {
        if (q.isEmpty()) return true
        if (matchesSingleToken(q)) return true
        val tokens = q.split(' ').filter { it.isNotEmpty() }
        if (tokens.size > 1) {
            return tokens.all { matchesSingleToken(it) }
        }
        return isFuzzyMatch(textLower, q)
    }

    private fun matchesSingleToken(token: String): Boolean =
        textLower.contains(token) || fileLower.contains(token) || tagLower.contains(token)

    private fun isFuzzyMatch(target: String, pattern: String): Boolean {
        var patternIdx = 0
        for (i in target.indices) {
            if (target[i] == pattern[patternIdx]) {
                patternIdx++
                if (patternIdx == pattern.length) return true
            }
        }
        return false
    }

    private fun formatSingleLinePreview(): String {
        val cleaned = text.trim()
            .replace("\r\n", " ")
            .replace("\n", "⏎ ")
            .replace("\t", " ")
        return cleaned.ifEmpty {
            "(whitespace: ${text.length} chars)"
        }
    }

    private fun buildTagText(): String? {
        val parts = mutableListOf<String>()
        if (normalizedPieces.size > 1) {
            parts.add("[${normalizedPieces.size} sel]")
        } else if (isLinewise) {
            parts.add("[L]")
        }
        sourceKind.badge?.let { parts.add(it) }
        return if (parts.isEmpty()) null else parts.joinToString(" ")
    }

    companion object {
        private const val MAX_MATCH_CHARS = 2000
        private const val SECONDS_PER_MINUTE = 60L
        private const val SECONDS_PER_HOUR = 3600L
        private const val SECONDS_PER_DAY = 86400L
    }
}

@Service(Service.Level.APP)
@State(
    name = "jp.titze.intellij.helix.register.HelixYankHistoryService",
    storages = [Storage("helix_yank_history.xml", roamingType = RoamingType.DISABLED)],
)
class HelixYankHistoryService : PersistentStateComponent<HelixYankHistoryState> {

    private val entries = mutableListOf<HelixYankHistoryEntry>()

    @Synchronized
    fun record(
        text: String,
        isLinewise: Boolean = false,
        pieces: List<String> = emptyList(),
        sourceKind: HelixYankSourceKind = HelixYankSourceKind.YANK,
        sourceFileName: String? = null,
        timestamp: Long = System.currentTimeMillis(),
    ) {
        if (text.isEmpty() || HelixYankSecretFilter.shouldSkipHistory(text, sourceFileName)) return
        val normalizedPieces = pieces.ifEmpty { listOf(text) }.toList()
        entries.removeAll { existing ->
            existing.text == text &&
                existing.isLinewise == isLinewise &&
                existing.normalizedPieces == normalizedPieces
        }
        entries.add(
            0,
            HelixYankHistoryEntry(
                text = text,
                isLinewise = isLinewise,
                pieces = normalizedPieces,
                timestamp = timestamp,
                sourceKind = sourceKind,
                sourceFileName = sourceFileName,
            ),
        )
        trimToCapacityLocked()
    }

    @Synchronized
    fun getEntries(): List<HelixYankHistoryEntry> = entries.toList()

    @Synchronized
    fun getEntry(index: Int): HelixYankHistoryEntry? = entries.getOrNull(index)

    @Synchronized
    fun size(): Int = entries.size

    @Synchronized
    fun isEmpty(): Boolean = entries.isEmpty()

    @Synchronized
    fun findIndex(entry: HelixRegisterEntry): Int {
        val targetPieces = entry.pieces.ifEmpty { listOf(entry.text) }
        val exactIdx = entries.indexOfFirst {
            it.text == entry.text &&
                it.isLinewise == entry.isLinewise &&
                it.normalizedPieces == targetPieces
        }
        if (exactIdx >= 0) return exactIdx
        return entries.indexOfFirst { it.text == entry.text }
    }

    @Synchronized
    fun filter(query: String): List<IndexedValue<HelixYankHistoryEntry>> {
        val qLower = query.trim().lowercase()
        return if (qLower.isEmpty()) {
            entries.withIndex().toList()
        } else {
            entries.withIndex().filter { it.value.matchesNormalized(qLower) }
        }
    }

    @Synchronized
    fun removeAt(index: Int): Boolean {
        if (index !in entries.indices) return false
        entries.removeAt(index)
        return true
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    @Synchronized
    fun trimToCapacity() {
        trimToCapacityLocked()
    }

    @Synchronized
    fun purgeSkippedEntries() {
        entries.removeAll { HelixYankSecretFilter.shouldSkipHistory(it.text, it.sourceFileName) }
    }

    private fun trimToCapacityLocked() {
        val maxEntries = HelixSettings.instance.yankHistoryMaxEntries
        while (entries.size > maxEntries) {
            entries.removeAt(entries.lastIndex)
        }
    }

    @Synchronized
    override fun getState(): HelixYankHistoryState {
        val state = HelixYankHistoryState()
        if (!HelixSettings.instance.yankHistoryPersistToDisk) {
            return state
        }
        for (entry in entries) {
            state.entries.add(
                YankHistoryEntryState().apply {
                    text = entry.text
                    isLinewise = entry.isLinewise
                    pieces = entry.normalizedPieces.toMutableList()
                    timestamp = entry.timestamp
                    sourceKind = entry.sourceKind.name
                    sourceFileName = entry.sourceFileName
                },
            )
        }
        return state
    }

    @Synchronized
    override fun loadState(state: HelixYankHistoryState) {
        entries.clear()
        val settings = HelixSettings.instance
        if (!settings.yankHistoryPersistToDisk) return
        val maxEntries = settings.yankHistoryMaxEntries
        val loaded = state.entries
            .asSequence()
            .filter { it.text.isNotEmpty() }
            .filterNot { HelixYankSecretFilter.shouldSkipHistory(it.text, it.sourceFileName) }
            .take(maxEntries)
        for (raw in loaded) {
            val kind = try {
                HelixYankSourceKind.valueOf(raw.sourceKind)
            } catch (_: Exception) {
                HelixYankSourceKind.YANK
            }
            val loadedPieces = if (raw.pieces.isEmpty()) listOf(raw.text) else raw.pieces.toList()
            entries.add(
                HelixYankHistoryEntry(
                    text = raw.text,
                    isLinewise = raw.isLinewise,
                    pieces = loadedPieces,
                    timestamp = raw.timestamp,
                    sourceKind = kind,
                    sourceFileName = raw.sourceFileName,
                ),
            )
        }
    }

    companion object {
        val instance: HelixYankHistoryService
            get() = instanceOrNull() ?: HelixYankHistoryService()

        fun instanceOrNull(): HelixYankHistoryService? {
            val app = ApplicationManager.getApplication() ?: return null
            if (app.isDisposed) return null
            return app.getService(HelixYankHistoryService::class.java)
        }
    }
}
