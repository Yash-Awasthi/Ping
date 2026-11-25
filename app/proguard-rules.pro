# Ping's R8 rules. Hilt, Room, CameraX, Nearby and kotlinx-serialization each ship their own consumer
# rules, so nothing about them belongs here. Every rule below protects something R8 would otherwise
# strip, and the comment says what that is.

# MediaPipe Tasks Vision reaches its graph and native runners through JNI and reflection: the class
# names are looked up as strings at inference time, so R8 cannot see the edge. Keeping the whole
# com.google.mediapipe tree (rather than the five subtrees that were listed one by one) is the
# smallest rule that survives a library bump adding a package, and it is provably sufficient for the
# HandLandmarker path this app uses. Measured cost: see the commit message.
-keep class com.google.mediapipe.** { *; }

# The annotation processors MediaPipe's own dependencies reference do not exist on Android, so R8's
# missing-class check must not turn them into a build failure.
-dontwarn javax.lang.model.**
-dontwarn javax.annotation.processing.**
-dontwarn autovalue.shaded.**
-dontwarn com.google.auto.value.**

# The Tasks Vision artifact references sibling MediaPipe packages it does not ship (LiteRT-LM image
# embedders among them). We use the hand landmarker only, those code paths are unreachable, so a
# missing class there is a warning to ignore, not a class to add to the APK.
-dontwarn com.google.mediapipe.**
