package maestro.cli

import java.io.PrintStream

const val DEPRECATION_NOTICE: String =
    "maestro is deprecated on this host: use Celestial (celestial session, celestial mcp); " +
        "see ~/Dev/native-rewrite-20260912/lead-notes/specs/2026-10-17-native-tooling.md"

const val CELESTIAL_GAP: String = "Celestial gap, tracked in the plan"

val CELESTIAL_TOOL_MAP: Map<String, String> = mapOf(
    "list_devices" to CELESTIAL_GAP,
    "start_device" to CELESTIAL_GAP,
    "open_session" to "celestial session (spawn the process, then the health request)",
    "resume_session" to CELESTIAL_GAP,
    "close_session" to "celestial session close request",
    "list_sessions" to CELESTIAL_GAP,
    "hard_reset_session" to "celestial session reset request with level hard",
    "launch_app" to "celestial session launch_app request",
    "stop_app" to "celestial session stop_app request",
    "clear_state" to "celestial session launch_app request with clear_state",
    "take_screenshot" to "celestial session snapshot request with include_screenshot",
    "inspect_view_hierarchy" to "celestial session snapshot request",
    "snapshot" to "celestial session snapshot request",
    "query_elements" to "celestial session snapshot request",
    "tap_on" to "celestial session act request, method tap",
    "input_text" to "celestial session act request, method type_text",
    "erase_text" to CELESTIAL_GAP,
    "press_key" to CELESTIAL_GAP,
    "back" to CELESTIAL_GAP,
    "hide_keyboard" to CELESTIAL_GAP,
    "scroll" to "celestial session act request, method scroll",
    "swipe" to "celestial session act request, method swipe",
    "scroll_until_visible" to CELESTIAL_GAP,
    "wait_for_animation_to_end" to CELESTIAL_GAP,
    "assert_visible" to "celestial session act request, method assert_visible",
    "assert_not_visible" to "celestial session act request, method assert_not_visible",
    "await_event" to "celestial session act request, method wait_for_visible or wait_for_not_visible",
    "execute_batch" to CELESTIAL_GAP,
    "open_link" to "celestial session open_link request",
    "set_location" to CELESTIAL_GAP,
    "copy_text_from" to "celestial session snapshot request",
    "run_flow" to CELESTIAL_GAP,
    "run_flow_files" to CELESTIAL_GAP,
    "run_flow_with_diagnostics" to CELESTIAL_GAP,
    "check_flow_syntax" to CELESTIAL_GAP,
    "analyze_flow" to CELESTIAL_GAP,
    "list_flows" to CELESTIAL_GAP,
    "validate_testids" to CELESTIAL_GAP,
    "suggest_selectors" to CELESTIAL_GAP,
    "run_macro" to CELESTIAL_GAP,
    "cheat_sheet" to CELESTIAL_GAP,
    "query_docs" to CELESTIAL_GAP,
)

fun celestialFor(toolName: String): String = CELESTIAL_TOOL_MAP[toolName] ?: CELESTIAL_GAP

fun deprecatedDescription(toolName: String, description: String?): String =
    "DEPRECATED: use Celestial's ${celestialFor(toolName)}. ${description.orEmpty()}"

fun deprecatedCallNotice(toolName: String): String =
    "$DEPRECATION_NOTICE. Replacement for $toolName: ${celestialFor(toolName)}."

fun printDeprecationNotice(err: PrintStream = System.err) {
    err.println(DEPRECATION_NOTICE)
}
