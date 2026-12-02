// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.editor

import com.intellij.openapi.Disposable
import com.intellij.openapi.components.Service
import com.intellij.openapi.project.Project
import jp.titze.intellij.helix.config.HelixConfigLoader

/**
 * Application-level service managing plugin lifecycle and dynamic unloading.
 *
 * When the plugin is unloaded without restarting the IDE, [dispose] restores
 * original editor action handlers, raw typed action handler, event dispatchers,
 * and deactivates any active Helix editor states.
 */
@Service(Service.Level.APP)
class HelixPluginLifecycle : Disposable {

    init {
        HelixConfigLoader.loadConfig()
    }

    override fun dispose() {
        HelixEventDispatcher.uninstall()
        HelixTypedActionHandler.uninstall()
        HelixEditorActionHandler.uninstall()
        HelixEditorEligibility.deactivateAll()
    }
}

/**
 * Project-level service acting as the [Disposable] parent for project-scoped Helix resources,
 * ensuring project configuration is unloaded when the project closes or the plugin unloads.
 */
@Service(Service.Level.PROJECT)
class HelixProjectLifecycle(private val project: Project) : Disposable {
    override fun dispose() {
        HelixConfigLoader.unloadProjectConfig(project)
    }
}
