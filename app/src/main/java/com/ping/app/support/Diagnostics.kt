// SPDX-License-Identifier: MIT
package com.ping.app.support

/**
 * Build facts for a support report. The caller supplies everything, so this file stays free of
 * Android types and is trivially testable. [roomsSaved], [rollCallSessions] and [lastSwap] are
 * strings because this build persists no rooms, no roll-call session and no last-swap record, so
 * the app passes an honest literal instead of a fake number.
 */
data class Info(
    val versionName: String,
    val versionCode: Int,
    val protocolVersion: Int,
    val sdkLevel: Int,
    val deviceModel: String,
    val buildType: String,
    val contactCount: Int,
    val roomsSaved: String,
    val rollCallSessions: String,
    val serviceRunning: Boolean,
    val lastSwap: String,
)

/** Keeps printable ASCII and replaces everything else (CR, LF, non-ASCII) with '?'. */
fun sanitize(value: String): String = value.map { if (it.code in 32..126) it else '?' }.joinToString("")

/** One ASCII `key=value` line per fact, in a fixed order. */
fun render(info: Info): String =
    listOf(
        "ping diagnostics",
        "version_name=${sanitize(info.versionName)}",
        "version_code=${info.versionCode}",
        "protocol_version=${info.protocolVersion}",
        "sdk_level=${info.sdkLevel}",
        "device_model=${sanitize(info.deviceModel)}",
        "build_type=${sanitize(info.buildType)}",
        "contacts=${info.contactCount}",
        "rooms_saved=${sanitize(info.roomsSaved)}",
        "rollcall_sessions=${sanitize(info.rollCallSessions)}",
        "foreground_service=${if (info.serviceRunning) "running" else "stopped"}",
        "last_swap=${sanitize(info.lastSwap)}",
    ).joinToString("\n")
