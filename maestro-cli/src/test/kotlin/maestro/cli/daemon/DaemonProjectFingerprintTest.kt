package maestro.cli.daemon

import com.google.common.truth.Truth.assertThat
import java.nio.file.Files
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import org.junit.jupiter.api.Test

internal class DaemonProjectFingerprintTest {

    @Test
    fun `changing an unrelated file does not invalidate the dependency version`() {
        val root = Files.createTempDirectory("maestro-flowgraph-")
        try {
            val flowsDir = root.resolve("flows").createDirectories()
            val helpersDir = flowsDir.resolve("helpers").createDirectories()
            helpersDir.resolve("login.yaml").writeText(
                """
                appId: com.example
                ---
                - tapOn: Login
                """.trimIndent(),
            )
            val entry = flowsDir.resolve("main.yaml")
            entry.writeText(
                """
                appId: com.example
                ---
                - runFlow: helpers/login.yaml
                - tapOn: Home
                """.trimIndent(),
            )

            val baseline = DaemonProjectFingerprint.flowDependencyVersion(root, entry)
            root.resolve("packages").createDirectories()
            root.resolve("packages/mobile-app.tsx").writeText("export const value = 1\n")
            val afterUnrelatedChange = DaemonProjectFingerprint.flowDependencyVersion(root, entry)

            assertThat(afterUnrelatedChange.version).isEqualTo(baseline.version)
            assertThat(afterUnrelatedChange.files).containsExactlyElementsIn(baseline.files).inOrder()
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `changing a referenced subflow invalidates the dependency version`() {
        val root = Files.createTempDirectory("maestro-flowgraph-")
        try {
            val flowsDir = root.resolve("flows").createDirectories()
            val helpersDir = flowsDir.resolve("helpers").createDirectories()
            val helper = helpersDir.resolve("login.yaml")
            helper.writeText("appId: com.example\n---\n- tapOn: Login\n")
            val entry = flowsDir.resolve("main.yaml")
            entry.writeText("appId: com.example\n---\n- runFlow: helpers/login.yaml\n")

            val before = DaemonProjectFingerprint.flowDependencyVersion(root, entry)
            helper.writeText("appId: com.example\n---\n- tapOn: Sign in\n")
            val after = DaemonProjectFingerprint.flowDependencyVersion(root, entry)

            assertThat(after.version).isNotEqualTo(before.version)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `changing a referenced runScript invalidates the dependency version`() {
        val root = Files.createTempDirectory("maestro-flowgraph-")
        try {
            val scriptsDir = root.resolve("scripts").createDirectories()
            val script = scriptsDir.resolve("login.js")
            script.writeText("console.log('before')\n")
            val entry = root.resolve("main.yaml")
            entry.writeText(
                """
                appId: com.example
                ---
                - runScript: scripts/login.js
                """.trimIndent(),
            )

            val before = DaemonProjectFingerprint.flowDependencyVersion(root, entry)
            script.writeText("console.log('after')\n")
            val after = DaemonProjectFingerprint.flowDependencyVersion(root, entry)

            assertThat(after.version).isNotEqualTo(before.version)
            assertThat(after.files).containsExactly("main.yaml", "scripts/login.js").inOrder()
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `dynamic unresolved references disable cacheability`() {
        val root = Files.createTempDirectory("maestro-flowgraph-")
        try {
            val entry = root.resolve("main.yaml")
            entry.writeText("appId: com.example\n---\n- runFlow: \${DYNAMIC_FLOW}\n")

            val result = DaemonProjectFingerprint.flowDependencyVersion(root, entry)

            assertThat(result.cacheable).isFalse()
            assertThat(result.dynamicReferences).containsExactly("\${DYNAMIC_FLOW}")
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `watchman cookie files do not perturb the project index version`() {
        val root = Files.createTempDirectory("maestro-flowgraph-")
        try {
            val flowPath = root.resolve("packages/mobile-app/maestro/flow.yaml")
            flowPath.parent.createDirectories()
            flowPath.writeText("appId: com.example\n---\n- tapOn: Home\n")
            val baseline = DaemonProjectCatalog.projectIndexVersion(root, forceRefresh = true)
            root.resolve("packages/mobile-app/.watchman-cookie-test").writeText("cookie")
            val withCookie = DaemonProjectCatalog.projectIndexVersion(root, forceRefresh = true)

            assertThat(withCookie).isEqualTo(baseline)
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
