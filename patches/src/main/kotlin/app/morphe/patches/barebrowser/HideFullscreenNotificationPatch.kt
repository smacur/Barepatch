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

internal object SnackbarManagerShowFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("Snackbar.Shown", "Snackbar.QueueDepthAtInsertion"),
)

@Suppress("unused")
val hideFullscreenNotificationPatch = bytecodePatch(
    name = "Hide fullscreen notification",
    description = "Hides the fullscreen exit bubble and all snackbars (e.g. tab closed) while in fullscreen mode.",
    default = false,
) {
    execute {
        val lpType = "Landroid/view/WindowManager\$LayoutParams;"
        val activityField = SnackbarManagerShowFingerprint.classDef.fields.first {
            it.type == "Landroidx/fragment/app/FragmentActivity;" || it.type == "Landroid/app/Activity;"
        }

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
        SnackbarManagerShowFingerprint.method.addInstructions(
            0,
            """
                iget-object v0, p0, ${activityField.definingClass}->${activityField.name}:${activityField.type}
                if-eqz v0, :continue_snackbar
                invoke-virtual { v0 }, Landroid/app/Activity;->getWindow()Landroid/view/Window;
                move-result-object v0
                if-eqz v0, :continue_snackbar
                invoke-virtual { v0 }, Landroid/view/Window;->getAttributes()$lpType
                move-result-object v1
                if-eqz v1, :check_sysui
                iget v1, v1, $lpType->flags:I
                and-int/lit16 v1, v1, 0x400
                if-eqz v1, :check_sysui
                return-void
                :check_sysui
                invoke-virtual { v0 }, Landroid/view/Window;->getDecorView()Landroid/view/View;
                move-result-object v0
                if-eqz v0, :continue_snackbar
                invoke-virtual { v0 }, Landroid/view/View;->getSystemUiVisibility()I
                move-result v0
                and-int/lit8 v0, v0, 0x6
                if-eqz v0, :continue_snackbar
                return-void
                :continue_snackbar
            """.trimIndent(),
        )
    }
}
