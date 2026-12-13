// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.TransactionGuard
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.util.Computable
import com.intellij.openapi.util.ThrowableComputable

object HelixReadAction {

    internal var writingAllowedOverride: (() -> Boolean)? = null

    inline fun <T> compute(crossinline block: () -> T): T = ApplicationManager.getApplication().runReadAction(
        Computable {
            block()
        },
    )

    inline fun run(crossinline block: () -> Unit) {
        ApplicationManager.getApplication().runReadAction { block() }
    }

    @Suppress("UnstableApiUsage")
    fun <T> runWriteIntent(block: () -> T): T {
        val app = ApplicationManager.getApplication()
        if (app == null || app.isReadAccessAllowed) {
            return block()
        }
        // IdeEventQueue preprocessors run without a read/write-intent lock on 2025.1+.
        // Editor dispatch needs WriteIntent (ReadAction alone breaks WriteCommandAction).
        // Use Application.runWriteIntentReadAction (stable across 251-263; WriteIntentReadAction.compute
        // was renamed in 261+) and keep this method non-inline so @Suppress("UnstableApiUsage") stays isolated.
        return app.runWriteIntentReadAction(
            ThrowableComputable {
                block()
            },
        )
    }

    fun runWriteSafe(editor: Editor, block: () -> Unit) {
        val app = ApplicationManager.getApplication()
        val guard = if (app != null && !app.isDisposed) TransactionGuard.getInstance() else null
        val isWritingAllowed = writingAllowedOverride?.invoke() ?: (guard?.isWritingAllowed ?: true)
        if (app == null || guard == null || isWritingAllowed) {
            runWriteIntent(block)
            return
        }
        val componentModality = ModalityState.stateForComponent(editor.contentComponent)
        val targetModality = if (guard.isWriteSafeModality(componentModality)) {
            componentModality
        } else {
            ModalityState.nonModal()
        }
        app.invokeLater(
            {
                if (!editor.isDisposed) {
                    runWriteIntent(block)
                }
            },
            targetModality,
        )
    }
}
