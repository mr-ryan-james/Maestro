package maestro.cli

import com.google.common.truth.Truth.assertThat
import io.modelcontextprotocol.kotlin.sdk.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.TextContent
import io.modelcontextprotocol.kotlin.sdk.Tool
import io.modelcontextprotocol.kotlin.sdk.server.RegisteredTool
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import maestro.cli.mcp.MaestroMcpToolRegistry
import maestro.cli.mcp.MaestroStdioMcpServer
import org.junit.jupiter.api.Test
import picocli.CommandLine
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.io.PrintWriter
import java.io.StringWriter

class DeprecationTest {

    @Test
    fun noticeIsPrintedToStderr() {
        val err = ByteArrayOutputStream()
        printDeprecationNotice(PrintStream(err, true, Charsets.UTF_8))
        assertThat(err.toString(Charsets.UTF_8)).isEqualTo(DEPRECATION_NOTICE + System.lineSeparator())
    }

    @Test
    fun noticeIsFirstLineOfHelp() {
        val help = StringWriter()
        CommandLine(App()).setUsageHelpWidth(160).usage(PrintWriter(help))
        assertThat(help.toString()).startsWith(DEPRECATION_NOTICE.substringBefore(" celestial"))
    }

    @Test
    fun mappingCoversEveryRegisteredTool() {
        val registered = MaestroMcpToolRegistry.all().map { it.tool.name }.toSet()
        assertThat(registered - CELESTIAL_TOOL_MAP.keys).isEmpty()
        assertThat(CELESTIAL_TOOL_MAP.keys - registered).isEmpty()
        assertThat(registered).hasSize(42)
        assertThat(CELESTIAL_TOOL_MAP.values.count { it == CELESTIAL_GAP }).isEqualTo(23)
    }

    @Test
    fun everyListedDescriptionStartsWithPrefix() {
        val responses = exchange(
            MaestroMcpToolRegistry.all(),
            """{"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}""",
        )
        val tools = responses.last().getValue("result").jsonObject.getValue("tools").jsonArray
        assertThat(tools).hasSize(42)
        tools.forEach { entry ->
            val tool = entry.jsonObject
            val name = tool.getValue("name").jsonPrimitive.content
            assertThat(tool.getValue("description").jsonPrimitive.content)
                .startsWith("DEPRECATED: use Celestial's ${celestialFor(name)}. ")
        }
    }

    @Test
    fun initializeInstructionsStartWithNotice() {
        val responses = exchange(
            listOf(echoTool()),
            """{"jsonrpc":"2.0","id":3,"method":"ping","params":{}}""",
            instructions = "Use open_session for repeated device work.",
        )
        val instructions = responses.first().getValue("result").jsonObject.getValue("instructions").jsonPrimitive.content
        assertThat(instructions).startsWith(DEPRECATION_NOTICE)
        assertThat(instructions).endsWith("Use open_session for repeated device work.")
    }

    @Test
    fun callResultEndsWithNoticeAndKeepsStructuredContent() {
        val responses = exchange(
            listOf(echoTool()),
            """{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"tap_on","arguments":{}}}""",
        )
        val result = responses.last().getValue("result").jsonObject
        val content = result.getValue("content").jsonArray
        assertThat(content).hasSize(2)
        assertThat(content.first().jsonObject.getValue("text").jsonPrimitive.content).isEqualTo("""{"ok":true}""")
        assertThat(content.last().jsonObject.getValue("text").jsonPrimitive.content)
            .isEqualTo(deprecatedCallNotice("tap_on"))
        assertThat(content.last().jsonObject.getValue("text").jsonPrimitive.content).startsWith(DEPRECATION_NOTICE)
        assertThat(result.getValue("structuredContent").toString()).isEqualTo("""{"ok":true}""")
    }

    private fun echoTool() = RegisteredTool(
        tool = Tool(name = "tap_on", description = "Tap", inputSchema = Tool.Input()),
    ) { CallToolResult(content = listOf(TextContent("""{"ok":true}"""))) }

    private fun exchange(
        tools: List<RegisteredTool>,
        request: String,
        instructions: String? = null,
    ): List<JsonObject> {
        val output = ByteArrayOutputStream()
        val input = """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2024-11-05","capabilities":{}}}""" +
            "\n" + request + "\n"
        MaestroStdioMcpServer(
            serverName = "maestro",
            serverVersion = "test",
            tools = tools,
            instructions = instructions,
            inputStream = ByteArrayInputStream(input.toByteArray(Charsets.UTF_8)),
            outputStream = output,
        ).run()
        return output.toString(Charsets.UTF_8).trim().lines().map { Json.parseToJsonElement(it).jsonObject }
    }
}
