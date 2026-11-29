package com.ping.app.auth

import androidx.annotation.StringRes
import com.ping.app.R

/** Which filter a pose belongs to in the browseable library. */
enum class PoseKind { ONE_HAND, TWO_HAND, MOTION }

/** One named pose: [emoji] is the one-frame demo shown while browsing. */
data class LibraryPose(
    val id: String,
    val emoji: String,
    @StringRes val name: Int,
    val kind: PoseKind,
)

/** Every pose Ping tells apart, for browsing before a swap. */
object GestureLibrary {
    /** All poses, in the order the library shows them. */
    val poses: List<LibraryPose> =
        listOf(
            LibraryPose("fist", "✊", R.string.pose_fist, PoseKind.ONE_HAND),
            LibraryPose("open_palm", "✋", R.string.pose_open_palm, PoseKind.ONE_HAND),
            LibraryPose("spread", "🖐️", R.string.pose_spread, PoseKind.ONE_HAND),
            LibraryPose("vulcan", "🖖", R.string.pose_vulcan, PoseKind.ONE_HAND),
            LibraryPose("back", "🤚", R.string.pose_back, PoseKind.ONE_HAND),
            LibraryPose("push_right", "🫸", R.string.pose_push_right, PoseKind.ONE_HAND),
            LibraryPose("push_left", "🫷", R.string.pose_push_left, PoseKind.ONE_HAND),
            LibraryPose("out_right", "🫱", R.string.pose_out_right, PoseKind.ONE_HAND),
            LibraryPose("out_left", "🫲", R.string.pose_out_left, PoseKind.ONE_HAND),
            LibraryPose("palm_down", "🫳", R.string.pose_palm_down, PoseKind.ONE_HAND),
            LibraryPose("point_up", "☝️", R.string.pose_point_up, PoseKind.ONE_HAND),
            LibraryPose("point_down", "👇", R.string.pose_point_down, PoseKind.ONE_HAND),
            LibraryPose("point_left", "👈", R.string.pose_point_left, PoseKind.ONE_HAND),
            LibraryPose("point_right", "👉", R.string.pose_point_right, PoseKind.ONE_HAND),
            LibraryPose("peace", "✌️", R.string.pose_peace, PoseKind.ONE_HAND),
            LibraryPose("crossed", "🤞", R.string.pose_crossed, PoseKind.ONE_HAND),
            LibraryPose("rock_on", "🤘", R.string.pose_rock_on, PoseKind.ONE_HAND),
            LibraryPose("love_you", "🤟", R.string.pose_love_you, PoseKind.ONE_HAND),
            LibraryPose("call_me", "🤙", R.string.pose_call_me, PoseKind.ONE_HAND),
            LibraryPose("thumbs_up", "👍", R.string.pose_thumbs_up, PoseKind.ONE_HAND),
            LibraryPose("thumbs_down", "👎", R.string.pose_thumbs_down, PoseKind.ONE_HAND),
            LibraryPose("finger_gun", "🫰", R.string.pose_finger_gun, PoseKind.ONE_HAND),
            LibraryPose("ok", "👌", R.string.pose_ok, PoseKind.ONE_HAND),
            LibraryPose("pinch", "🤏", R.string.pose_pinch, PoseKind.ONE_HAND),
            LibraryPose("pinched_fingers", "🤌", R.string.pose_pinched_fingers, PoseKind.ONE_HAND),
            LibraryPose("three", "3️⃣", R.string.pose_three, PoseKind.ONE_HAND),
            LibraryPose("four", "4️⃣", R.string.pose_four, PoseKind.ONE_HAND),
            LibraryPose("fist_down", "👊", R.string.pose_fist_down, PoseKind.ONE_HAND),
            LibraryPose("fist_side", "🤜", R.string.pose_fist_side, PoseKind.ONE_HAND),
            LibraryPose("wave", "👋", R.string.pose_wave, PoseKind.MOTION),
            LibraryPose("circle_cw", "↻", R.string.pose_circle_cw, PoseKind.MOTION),
            LibraryPose("circle_ccw", "↺", R.string.pose_circle_ccw, PoseKind.MOTION),
            LibraryPose("swipe_left", "←", R.string.pose_swipe_left, PoseKind.MOTION),
            LibraryPose("swipe_right", "→", R.string.pose_swipe_right, PoseKind.MOTION),
            LibraryPose("swipe_up", "↑", R.string.pose_swipe_up, PoseKind.MOTION),
            LibraryPose("swipe_down", "↓", R.string.pose_swipe_down, PoseKind.MOTION),
            LibraryPose("clap", "👏", R.string.pose_clap, PoseKind.TWO_HAND),
            LibraryPose("pray", "🙏", R.string.pose_pray, PoseKind.TWO_HAND),
            LibraryPose("handshake", "🤝", R.string.pose_handshake, PoseKind.TWO_HAND),
            LibraryPose("heart", "🫶", R.string.pose_heart, PoseKind.TWO_HAND),
        )

    /** Poses of [kind], or every pose when [kind] is null. */
    fun browse(kind: PoseKind? = null): List<LibraryPose> =
        if (kind ==
            null
        ) {
            poses
        } else {
            poses.filter { it.kind == kind }
        }
}
