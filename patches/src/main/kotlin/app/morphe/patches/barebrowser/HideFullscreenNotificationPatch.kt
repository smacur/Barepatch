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

internal object BarePlayerEnterFullscreenFingerprint : Fingerprint(
    definingClass = "Lc81;",
    name = "e",
    returnType = "V",
    parameters = listOf(
        "Lorg/chromium/chrome/browser/tab/Tab;",
        "Lorg/chromium/chrome/browser/fullscreen/FullscreenOptions;",
    ),
)

@Suppress("unused")
val hideFullscreenNotificationPatch = bytecodePatch(
    name = "Hide fullscreen notification",
    description = "Hides the fullscreen exit bubble and all snackbars (e.g. tab closed) while in fullscreen mode.",
    default = false,
) {
    execute {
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
                sget-object v1, Lc81;->L:Ljava/util/WeakHashMap;
                invoke-virtual { v1, v0 }, Ljava/util/WeakHashMap;->get(Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v1
                check-cast v1, Lc81;
                if-eqz v1, :check_fs_manager
                iget-object v1, v1, Lc81;->t:Lv81;
                if-nez v1, :block_snackbar
                :check_fs_manager
                instance-of v1, v0, Lkr2;
                if-eqz v1, :continue_snackbar
                check-cast v0, Lkr2;
                invoke-virtual { v0 }, Lkr2;->q2()Lg72;
                move-result-object v0
                if-eqz v0, :continue_snackbar
                iget-object v0, v0, Lg72;->M:Lai6;
                if-eqz v0, :continue_snackbar
                invoke-virtual { v0 }, Lai6;->b()Z
                move-result v0
                if-nez v0, :block_snackbar
                goto :continue_snackbar
                :block_snackbar
                return-void
                :continue_snackbar
            """.trimIndent(),
        )
        BarePlayerEnterFullscreenFingerprint.method.addInstructions(
            0,
            """
                iget-object v0, p0, Lc81;->q:Lorg/chromium/chrome/browser/ChromeTabbedActivity;
                if-eqz v0, :end_dismiss_sb
                invoke-virtual { v0 }, Lkr2;->L()Ltke;
                move-result-object v0
                if-eqz v0, :end_dismiss_sb
                iget-object v1, v0, Ltke;->B:Lgle;
                if-eqz v1, :end_dismiss_sb
                invoke-virtual { v1 }, Lgle;->b()V
                const/4 v1, 0x0
                iput-object v1, v0, Ltke;->B:Lgle;
                :end_dismiss_sb
            """.trimIndent(),
        )
    }
}
