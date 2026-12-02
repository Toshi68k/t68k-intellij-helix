// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.editor

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import jp.titze.intellij.helix.config.HelixConfigLoader
import jp.titze.intellij.helix.settings.HelixUpgradeNotices

/**
 * Ensures the global [HelixEventDispatcher] is installed as soon as a project opens,
 * loads project-local configuration (.helix/intellij.toml), and ensures project-scoped cleanup.
 */
class HelixStartupActivity : ProjectActivity {
    override suspend fun execute(project: Project) {
        val app = ApplicationManager.getApplication() ?: return
        app.invokeLater {
            if (project.isDisposed) return@invokeLater
            val lifecycle = app.getService(HelixPluginLifecycle::class.java)
            HelixEventDispatcher.install(lifecycle)
            project.getService(HelixProjectLifecycle::class.java)
            HelixConfigLoader.loadProjectConfig(project)
            HelixUpgradeNotices.showPending(project)
        }
    }
}
