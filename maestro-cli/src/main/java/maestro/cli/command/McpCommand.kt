package maestro.cli.command

import picocli.CommandLine
import java.util.concurrent.Callable
import maestro.cli.mcp.runMaestroMcpServer
import java.io.File
import maestro.cli.util.WorkingDirectory

@CommandLine.Command(
    name = "mcp",
    mixinStandardHelpOptions = true,
    description = [
        "Starts the built-in Maestro MCP server, exposing device/session automation plus project-aware flow tools over STDIO for LLM agents and automation clients."
    ],
    footerHeading = "%nLocal fork notes:%n",
    footer = [
        "The built-in MCP server is the supported local tool runtime for device/session control and project-aware flow tooling.",
        "Daemon and bridge helpers are additive; direct non-daemon flow execution remains supported outside MCP."
    ],
)
class McpCommand : Callable<Int> {
    @CommandLine.Option(
        names = ["--working-dir"],
        description = ["Base working directory for resolving project-relative files and flows"]
    )
    private var workingDir: File? = null

    override fun call(): Int {
        if (workingDir != null) {
            WorkingDirectory.baseDir = workingDir!!.absoluteFile
        }
        runMaestroMcpServer()
        return 0
    }
} 
