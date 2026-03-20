package maestro.cli.command

import java.io.File
import java.util.concurrent.Callable
import maestro.cli.daemon.runMaestroDaemonServer
import maestro.cli.util.WorkingDirectory
import picocli.CommandLine

@CommandLine.Command(
    name = "daemon",
    mixinStandardHelpOptions = true,
    description = [
        "Starts the long-lived Maestro daemon for hot-session automation, local API access, and app-bridge connections."
    ],
    footerHeading = "%nLocal fork notes:%n",
    footer = [
        "Use the daemon for session reuse, local HTTP/WebSocket APIs, and project-aware automation tooling.",
        "The daemon is optional acceleration infrastructure; direct `maestro test` remains the permanent non-daemon compatibility path."
    ],
)
class DaemonCommand : Callable<Int> {

    @CommandLine.Option(
        names = ["--working-dir"],
        description = ["Base working directory for resolving files, project-relative flow paths, and daemon project APIs"],
    )
    private var workingDir: File? = null

    @CommandLine.Option(
        names = ["--port"],
        description = ["Loopback port for the daemon HTTP/WebSocket API (default: 7285)"],
    )
    private var port: Int? = null

    override fun call(): Int {
        if (workingDir != null) {
            WorkingDirectory.baseDir = workingDir!!.absoluteFile
        }
        runMaestroDaemonServer(port ?: 7285)
        return 0
    }
}
