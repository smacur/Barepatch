package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch

internal object PipShouldAttemptFingerprint : Fingerprint(
    definingClass = "Lbs6;",
    name = "b",
    returnType = "Z",
    parameters = listOf("Z"),
)

internal object BarePlayerViewReadyFingerprint : Fingerprint(
    definingClass = "Lkd1;",
    name = "k",
    returnType = "V",
    parameters = emptyList(),
)

internal object BarePlayerHideFingerprint : Fingerprint(
    definingClass = "Lqc1;",
    name = "l",
    returnType = "V",
    parameters = emptyList(),
)

@Suppress("unused")
val autoPipPatch = bytecodePatch(
    name = "Auto PiP in fullscreen player",
    description = "Automatically enters Picture-in-Picture when leaving Bare Browser from its fullscreen video player.",
    default = false,
) {
    execute {
        val shouldAttemptMethod = PipShouldAttemptFingerprint.method
        shouldAttemptMethod.addInstructions(
            0,
            """
                iget-object v0, p0, Lbs6;->d:Lty2;
                if-eqz v0, :default_pip_check
                sget-object v1, Lqc1;->Q:Ljava/util/WeakHashMap;
                invoke-virtual { v1, v0 }, Ljava/util/WeakHashMap;->get(Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v1
                if-eqz v1, :default_pip_check
                check-cast v1, Lqc1;
                iget-object v1, v1, Lqc1;->t:Lkd1;
                if-eqz v1, :default_pip_check
                if-eqz p1, :check_pip_state
                invoke-virtual { v0 }, Landroid/app/Activity;->isInPictureInPictureMode()Z
                move-result v1
                if-eqz v1, :check_pip_state
                const/4 v0, 0x0
                return v0
                :check_pip_state
                invoke-virtual { v0 }, Landroid/app/Activity;->isChangingConfigurations()Z
                move-result v1
                if-nez v1, :ret_pip_false
                invoke-virtual { v0 }, Landroid/app/Activity;->isFinishing()Z
                move-result v1
                if-nez v1, :ret_pip_false
                const/4 v0, 0x1
                return v0
                :ret_pip_false
                const/4 v0, 0x0
                return v0
                :default_pip_check
                nop
            """.trimIndent(),
        )

        val playerReadyMethod = BarePlayerViewReadyFingerprint.method
        playerReadyMethod.addInstructions(
            0,
            """
                iget-object v0, p0, Lkd1;->q:Lorg/chromium/chrome/browser/ChromeTabbedActivity;
                if-eqz v0, :skip_pip_on
                new-instance v1, Landroid/app/PictureInPictureParams${'$'}Builder;
                invoke-direct { v1 }, Landroid/app/PictureInPictureParams${'$'}Builder;-><init>()V
                const/4 v2, 0x1
                invoke-virtual { v1, v2 }, Landroid/app/PictureInPictureParams${'$'}Builder;->setAutoEnterEnabled(Z)Landroid/app/PictureInPictureParams${'$'}Builder;
                move-result-object v1
                invoke-virtual { v1 }, Landroid/app/PictureInPictureParams${'$'}Builder;->build()Landroid/app/PictureInPictureParams;
                move-result-object v1
                invoke-virtual { v0, v1 }, Landroid/app/Activity;->setPictureInPictureParams(Landroid/app/PictureInPictureParams;)V
                :skip_pip_on
                nop
            """.trimIndent(),
        )

        val hideMethod = BarePlayerHideFingerprint.method
        hideMethod.addInstructions(
            0,
            """
                iget-object v0, p0, Lqc1;->t:Lkd1;
                if-eqz v0, :skip_pip_off
                iget-object v0, p0, Lqc1;->q:Lorg/chromium/chrome/browser/ChromeTabbedActivity;
                if-eqz v0, :skip_pip_off
                new-instance v1, Landroid/app/PictureInPictureParams${'$'}Builder;
                invoke-direct { v1 }, Landroid/app/PictureInPictureParams${'$'}Builder;-><init>()V
                const/4 v2, 0x0
                invoke-virtual { v1, v2 }, Landroid/app/PictureInPictureParams${'$'}Builder;->setAutoEnterEnabled(Z)Landroid/app/PictureInPictureParams${'$'}Builder;
                move-result-object v1
                invoke-virtual { v1 }, Landroid/app/PictureInPictureParams${'$'}Builder;->build()Landroid/app/PictureInPictureParams;
                move-result-object v1
                invoke-virtual { v0, v1 }, Landroid/app/Activity;->setPictureInPictureParams(Landroid/app/PictureInPictureParams;)V
                :skip_pip_off
                nop
            """.trimIndent(),
        )
    }
}

