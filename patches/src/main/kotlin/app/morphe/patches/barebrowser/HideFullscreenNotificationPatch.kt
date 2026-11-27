package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch

internal object ExclusiveAccessBubbleShowFingerprint : Fingerprint(
    definingClass = "Lorg/chromium/chrome/browser/ui/ExclusiveAccessBubble;",
    name = "show",
    returnType = "V",
    parameters = emptyList(),
)

internal object ExclusiveAccessBubbleUpdateFingerprint : Fingerprint(
    definingClass = "Lorg/chromium/chrome/browser/ui/ExclusiveAccessBubble;",
    name = "update",
    returnType = "V",
    parameters = listOf("Ljava/lang/String;"),
)

@Suppress("unused")
val hideFullscreenNotificationPatch = bytecodePatch(
    name = "Hide fullscreen notification",
    description = "Hides the fullscreen mode exit instruction snackbar in Bare Browser.",
    default = false,
) {
    execute {
        ExclusiveAccessBubbleShowFingerprint.method.addInstructions(
            0,
            """
                return-void
            """.trimIndent(),
        )
        ExclusiveAccessBubbleUpdateFingerprint.method.addInstructions(
            0,
            """
                return-void
            """.trimIndent(),
        )
    }
}
