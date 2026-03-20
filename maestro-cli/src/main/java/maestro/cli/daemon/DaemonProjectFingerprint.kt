package maestro.cli.daemon

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.module.kotlin.KotlinModule
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import java.util.ArrayDeque
import kotlin.io.path.pathString

private val dependencyYamlMapper = ObjectMapper(YAMLFactory())
    .registerModule(KotlinModule.Builder().build())

private val dependencyReferenceKeys = setOf("file", "flow", "path", "source")
data class FlowDependencyVersion(
    val version: String,
    val files: List<String>,
    val missingFiles: List<String>,
    val dynamicReferences: List<String>,
    val cacheable: Boolean,
)

object DaemonProjectFingerprint {

    fun flowDependencyVersion(
        projectRoot: Path?,
        flowPath: Path,
        env: Map<String, String> = emptyMap(),
    ): FlowDependencyVersion {
        return dependencyVersion(
            projectRoot = projectRoot,
            entryPath = flowPath.toAbsolutePath().normalize(),
            env = env,
            inlineTextByPath = emptyMap(),
        )
    }

    fun inlineFlowDependencyVersion(
        projectRoot: Path?,
        flowPath: Path,
        flowYaml: String,
        env: Map<String, String> = emptyMap(),
    ): FlowDependencyVersion {
        val normalizedPath = flowPath.toAbsolutePath().normalize()
        return dependencyVersion(
            projectRoot = projectRoot,
            entryPath = normalizedPath,
            env = env,
            inlineTextByPath = mapOf(normalizedPath to flowYaml),
        )
    }

    private fun dependencyVersion(
        projectRoot: Path?,
        entryPath: Path,
        env: Map<String, String>,
        inlineTextByPath: Map<Path, String>,
    ): FlowDependencyVersion {
        val normalizedRoot = projectRoot?.toAbsolutePath()?.normalize()
        val pending = ArrayDeque<Path>()
        val visited = linkedSetOf<Path>()
        val missingFiles = linkedSetOf<String>()
        val dynamicReferences = linkedSetOf<String>()

        pending.add(entryPath)
        while (pending.isNotEmpty()) {
            val current = pending.removeFirst().toAbsolutePath().normalize()
            if (!visited.add(current)) {
                continue
            }

            val text = inlineTextByPath[current] ?: Files.readString(current)

            val referencedFiles = linkedSetOf<Path>()
            try {
                collectReferences(
                    text = text,
                    ownerPath = current,
                    env = env,
                    resolvedFiles = referencedFiles,
                    missingFiles = missingFiles,
                    dynamicReferences = dynamicReferences,
                )
            } catch (_: Exception) {
                // Non-YAML files (scripts, etc.) cannot be parsed for
                // nested references -- their content is still hashed below.
            }

            referencedFiles
                .map { it.toAbsolutePath().normalize() }
                .filterNot(visited::contains)
                .sortedBy { displayPath(normalizedRoot, it) }
                .forEach(pending::add)
        }

        val digest = MessageDigest.getInstance("SHA-256")
        val displayByPath = visited.associateWith { displayPath(normalizedRoot, it) }
        val orderedPaths = visited.sortedBy { displayByPath.getValue(it) }

        orderedPaths.forEach { path ->
            val display = displayByPath.getValue(path)
            digest.update(display.toByteArray())
            digest.update(0)
            val sourceText = inlineTextByPath[path] ?: Files.readString(path)
            digest.update(hash(sourceText).toByteArray())
            digest.update(0)
        }

        missingFiles.sorted().forEach { missing ->
            digest.update(missing.toByteArray())
            digest.update(0)
        }
        dynamicReferences.sorted().forEach { token ->
            digest.update(token.toByteArray())
            digest.update(0)
        }

        return FlowDependencyVersion(
            version = buildString {
                append("flowgraph:")
                append(displayPath(normalizedRoot, entryPath))
                append(":")
                append(orderedPaths.size)
                append(":")
                append(digest.digest().joinToString(separator = "") { byte -> "%02x".format(byte) })
            },
            files = orderedPaths.map { displayByPath.getValue(it) },
            missingFiles = missingFiles.toList().sorted(),
            dynamicReferences = dynamicReferences.toList().sorted(),
            cacheable = missingFiles.isEmpty() && dynamicReferences.isEmpty(),
        )
    }

    private fun collectReferences(
        text: String,
        ownerPath: Path,
        env: Map<String, String>,
        resolvedFiles: MutableSet<Path>,
        missingFiles: MutableSet<String>,
        dynamicReferences: MutableSet<String>,
    ) {
        parseYamlDocuments(text).forEach { document ->
            collectReferencesFromNode(
                node = document,
                ownerPath = ownerPath,
                env = env,
                resolvedFiles = resolvedFiles,
                missingFiles = missingFiles,
                dynamicReferences = dynamicReferences,
            )
        }
    }

    private fun parseYamlDocuments(text: String): List<Any?> {
        val iterator = dependencyYamlMapper
            .readerFor(Any::class.java)
            .readValues<Any>(text)
        return buildList {
            while (iterator.hasNextValue()) {
                add(iterator.nextValue())
            }
        }
    }

    private fun collectReferencesFromNode(
        node: Any?,
        ownerPath: Path,
        env: Map<String, String>,
        resolvedFiles: MutableSet<Path>,
        missingFiles: MutableSet<String>,
        dynamicReferences: MutableSet<String>,
    ) {
        when (node) {
            is Map<*, *> -> {
                node.forEach { (rawKey, value) ->
                    val key = rawKey?.toString() ?: return@forEach
                    when (key) {
                        "runFlow",
                        "runScript",
                        "retry" -> collectRunLikeReferences(
                            value = value,
                            ownerPath = ownerPath,
                            env = env,
                            resolvedFiles = resolvedFiles,
                            missingFiles = missingFiles,
                            dynamicReferences = dynamicReferences,
                        )

                        else -> collectReferencesFromNode(
                            node = value,
                            ownerPath = ownerPath,
                            env = env,
                            resolvedFiles = resolvedFiles,
                            missingFiles = missingFiles,
                            dynamicReferences = dynamicReferences,
                        )
                    }
                }
            }

            is List<*> -> node.forEach { child ->
                collectReferencesFromNode(
                    node = child,
                    ownerPath = ownerPath,
                    env = env,
                    resolvedFiles = resolvedFiles,
                    missingFiles = missingFiles,
                    dynamicReferences = dynamicReferences,
                )
            }
        }
    }

    private fun collectRunLikeReferences(
        value: Any?,
        ownerPath: Path,
        env: Map<String, String>,
        resolvedFiles: MutableSet<Path>,
        missingFiles: MutableSet<String>,
        dynamicReferences: MutableSet<String>,
    ) {
        when (value) {
            is String -> resolveReferenceValue(
                rawValue = value,
                ownerPath = ownerPath,
                env = env,
                resolvedFiles = resolvedFiles,
                missingFiles = missingFiles,
                dynamicReferences = dynamicReferences,
            )

            is Map<*, *> -> {
                dependencyReferenceKeys.forEach { key ->
                    val candidate = value[key]
                    if (candidate is String) {
                        resolveReferenceValue(
                            rawValue = candidate,
                            ownerPath = ownerPath,
                            env = env,
                            resolvedFiles = resolvedFiles,
                            missingFiles = missingFiles,
                            dynamicReferences = dynamicReferences,
                        )
                    }
                }

                value.values.forEach { child ->
                    collectReferencesFromNode(
                        node = child,
                        ownerPath = ownerPath,
                        env = env,
                        resolvedFiles = resolvedFiles,
                        missingFiles = missingFiles,
                        dynamicReferences = dynamicReferences,
                    )
                }
            }

            is List<*> -> value.forEach { child ->
                collectRunLikeReferences(
                    value = child,
                    ownerPath = ownerPath,
                    env = env,
                    resolvedFiles = resolvedFiles,
                    missingFiles = missingFiles,
                    dynamicReferences = dynamicReferences,
                )
            }
        }
    }

    private fun resolveReferenceValue(
        rawValue: String,
        ownerPath: Path,
        env: Map<String, String>,
        resolvedFiles: MutableSet<Path>,
        missingFiles: MutableSet<String>,
        dynamicReferences: MutableSet<String>,
    ) {
        val trimmed = rawValue.trim()
        val substituted = substituteEnv(trimmed, env)
        if (substituted.contains("\${")) {
            dynamicReferences += trimmed
            return
        }
        if (!looksLikeSupportedReference(substituted)) {
            return
        }

        val rawPath = Paths.get(substituted)
        val absolutePath = if (rawPath.isAbsolute) {
            rawPath.toAbsolutePath().normalize()
        } else {
            ownerPath.parent.resolve(rawPath).normalize()
        }

        if (Files.exists(absolutePath) && Files.isRegularFile(absolutePath)) {
            resolvedFiles.add(absolutePath)
        } else {
            missingFiles += absolutePath.pathString
        }
    }

    private fun substituteEnv(
        value: String,
        env: Map<String, String>,
    ): String {
        val pattern = Regex("""\$\{([A-Za-z0-9_]+)}""")
        return pattern.replace(value) { match ->
            env[match.groupValues[1]] ?: match.value
        }
    }

    private fun looksLikeSupportedReference(value: String): Boolean {
        if (value.startsWith("http://") || value.startsWith("https://")) {
            return false
        }

        return value.isNotBlank()
    }

    private fun displayPath(
        projectRoot: Path?,
        path: Path,
    ): String {
        return if (projectRoot != null && path.startsWith(projectRoot)) {
            projectRoot.relativize(path).pathString.ifBlank { "." }
        } else {
            path.toAbsolutePath().normalize().pathString
        }
    }

    private fun hash(value: String): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray())
            .joinToString(separator = "") { byte -> "%02x".format(byte) }
    }
}
