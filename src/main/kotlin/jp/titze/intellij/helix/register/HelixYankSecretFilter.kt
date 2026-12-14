// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.register

import jp.titze.intellij.helix.settings.HelixSettings

object HelixYankSecretFilter {

    const val MAX_ENTRY_CHARS = 65_536
    private const val MIN_SECRET_VALUE_LENGTH = 6
    private const val MAX_ASSIGNMENT_SCAN_LINES = 200

    private val SAFE_TEMPLATE_FILES = setOf(
        ".env.example",
        ".env.sample",
        ".env.template",
        ".env.dist",
        ".env.schema",
    )

    private val SAFE_SUFFIXES = listOf(".example", ".sample", ".template", ".dist", ".pub")

    private val SENSITIVE_EXACT_NAMES = setOf(
        ".netrc",
        ".npmrc",
        ".pypirc",
        ".dockercfg",
        ".git-credentials",
        ".pgpass",
        ".my.cnf",
        "kubeconfig",
        "id_rsa",
        "id_ed25519",
        "id_ecdsa",
        "id_dsa",
    )

    private val SENSITIVE_KEY_EXTENSIONS = setOf("pem", "key", "p12", "pfx", "jks", "keystore", "kdbx")

    private val CONFIG_DATA_EXTENSIONS = setOf(
        "",
        "env",
        "json",
        "yml",
        "yaml",
        "toml",
        "properties",
        "ini",
        "conf",
        "cfg",
        "xml",
        "txt",
    )

    private val NON_SECRET_KEY_SUFFIXES = listOf(
        "validator",
        "policy",
        "field",
        "label",
        "hint",
        "prompt",
        "header",
        "name",
        "path",
        "file",
        "url",
        "enabled",
        "required",
        "length",
        "min",
        "max",
        "provider",
        "service",
        "manager",
        "handler",
        "controller",
        "type",
    )

    private val PLACEHOLDER_OR_TYPE_WORDS = setOf(
        "changeme",
        "change_me",
        "change-me",
        "placeholder",
        "example",
        "sample",
        "dummy",
        "secret",
        "password",
        "passwd",
        "your_api_key",
        "your_token",
        "your_secret",
        "none",
        "null",
        "nil",
        "true",
        "false",
        "undefined",
        "string",
        "boolean",
        "number",
        "integer",
        "int",
        "object",
        "any",
        "chararray",
        "bytearray",
        "charsequence",
        "todo",
        "redacted",
        "hidden",
    )

    private val PEM_PRIVATE_KEY_REGEX = Regex("-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----")

    private val KNOWN_TOKEN_REGEX = Regex(
        """(?:\b(?:AKIA|ASIA)[0-9A-Z]{16}\b""" +
            """|\b(?:ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9_]{20,}\b""" +
            """|\bgithub_pat_[A-Za-z0-9_]{20,}\b""" +
            """|\bxox[baprs]-[A-Za-z0-9-]{10,}\b""" +
            """|\b[rs]k_live_[A-Za-z0-9]{16,}\b""" +
            """|\bAIza[0-9A-Za-z\-_]{35}\b""" +
            """|\bBearer\s+[A-Za-z0-9\-_]{10,}\.[A-Za-z0-9\-_]{10,}\.[A-Za-z0-9\-_]{10,}\b""" +
            """|\beyJ[A-Za-z0-9\-_]{10,}\.[A-Za-z0-9\-_]{10,}\.[A-Za-z0-9\-_]{10,}\b)""",
    )

    private val URI_CREDENTIALS_REGEX = Regex(
        """(?i)[a-z][a-z0-9+.-]*://([^\s/:@]+):([^\s/@]+)@[^\s/]+""",
    )

    private val SECRET_ASSIGNMENT_REGEX = Regex(
        """(?i)(?:^|[\s,{'"`])([a-z0-9_.-]*(?:password|passwd|pwd|secret|api[_-]?key|apikey|""" +
            """access[_-]?token|auth[_-]?token|private[_-]?key|client[_-]?secret|jwt[_-]?secret|""" +
            """signing[_-]?key)[a-z0-9_.-]*)\s*['"`]?\s*[:=]\s*['"`]?([^\s,'"`}{)(\]]+)""",
    )

    fun shouldSkipHistory(
        text: String,
        fileName: String? = null,
        checkSecrets: Boolean = HelixSettings.instance.yankHistorySkipSecrets,
    ): Boolean {
        if (isTooLarge(text)) return true
        if (!checkSecrets) return false
        return isSensitiveFile(fileName) || containsSecretPattern(text)
    }

    fun isTooLarge(text: String): Boolean = text.length > MAX_ENTRY_CHARS

    fun isSensitiveFile(fileName: String?): Boolean {
        val base = fileName?.trim()
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.lowercase()
            .orEmpty()
        if (base.isEmpty() || isSafeTemplateOrPublicFile(base)) return false
        if (base == ".env" || base.startsWith(".env.")) return true
        if (base in SENSITIVE_EXACT_NAMES) return true

        val ext = base.substringAfterLast('.', "")
        if (ext in SENSITIVE_KEY_EXTENSIONS) return true
        return isSensitiveConfigName(base, ext)
    }

    fun containsSecretPattern(text: String): Boolean {
        if (text.isEmpty() || isTooLarge(text)) return false
        if (PEM_PRIVATE_KEY_REGEX.containsMatchIn(text)) return true
        if (KNOWN_TOKEN_REGEX.containsMatchIn(text)) return true
        if (hasUriCredentials(text)) return true
        return hasSecretAssignment(text)
    }

    private fun isSafeTemplateOrPublicFile(baseName: String): Boolean =
        baseName in SAFE_TEMPLATE_FILES || SAFE_SUFFIXES.any { baseName.endsWith(it) }

    private fun isSensitiveConfigName(baseName: String, ext: String): Boolean {
        if (ext !in CONFIG_DATA_EXTENSIONS) return false
        return baseName.contains("secret") || baseName.contains("credential")
    }

    private fun hasUriCredentials(text: String): Boolean = URI_CREDENTIALS_REGEX.findAll(text).any { match ->
        !isPlaceholderValue(match.groupValues[2])
    }

    private fun hasSecretAssignment(text: String): Boolean {
        val lines = text.lineSequence().take(MAX_ASSIGNMENT_SCAN_LINES)
        for (line in lines) {
            for (match in SECRET_ASSIGNMENT_REGEX.findAll(line)) {
                val key = match.groupValues[1]
                val value = match.groupValues[2]
                val nextIndex = match.range.last + 1
                val followedByCall = nextIndex < line.length && line[nextIndex] == '('
                if (!followedByCall && !hasNonSecretKeySuffix(key) && !isPlaceholderValue(value)) {
                    return true
                }
            }
        }
        return false
    }

    private fun hasNonSecretKeySuffix(key: String): Boolean {
        val lower = key.lowercase()
        return NON_SECRET_KEY_SUFFIXES.any { lower.endsWith(it) }
    }

    private val DYNAMIC_PLACEHOLDER_PREFIXES = listOf(
        "<",
        "\${",
        "\$(",
        "process.env",
        "system.getenv",
        "os.environ",
        "env.",
        "your_",
        "your-",
        "my_",
    )

    private val MASK_CHARS = setOf('*', 'x', 'X', '.', '-', '_')

    private fun isPlaceholderValue(value: String): Boolean {
        val trimmed = value.trim()
        if (trimmed.length < MIN_SECRET_VALUE_LENGTH) return true
        val lower = trimmed.lowercase()
        return DYNAMIC_PLACEHOLDER_PREFIXES.any { lower.startsWith(it) } ||
            lower.trimEnd('?') in PLACEHOLDER_OR_TYPE_WORDS ||
            isMaskOnly(trimmed)
    }

    private fun isMaskOnly(value: String): Boolean {
        val distinctChars = value.toSet()
        return distinctChars.size == 1 || distinctChars.all { it in MASK_CHARS }
    }
}
