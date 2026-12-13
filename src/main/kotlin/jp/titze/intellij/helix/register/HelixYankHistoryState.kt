// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.register

class YankHistoryEntryState {
    var text: String = ""
    var isLinewise: Boolean = false
    var pieces: MutableList<String> = ArrayList()
    var timestamp: Long = 0L
    var sourceKind: String = "YANK"
    var sourceFileName: String? = null
}

class HelixYankHistoryState {
    var entries: MutableList<YankHistoryEntryState> = ArrayList()
}
