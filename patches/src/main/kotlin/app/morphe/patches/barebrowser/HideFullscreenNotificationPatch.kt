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
    definingClass = "Ly8e;",
    name = "q",
    returnType = "V",
    parameters = listOf("Ln8e;"),
)

@Suppress("unused")
val hideFullscreenNotificationPatch = bytecodePatch(
    name = "Hide fullscreen notification",
    description = "Hides the fullscreen exit bubble and all snackbars (e.g. tab closed) while in fullscreen mode.",
    default = false,
) {
    execute {
        val lpType = "Landroid/view/WindowManager\$LayoutParams;"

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
                iget-object v0, p0, Ly8e;->q:Landroidx/fragment/app/FragmentActivity;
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
