package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch

internal object PipShouldAttemptFingerprint : Fingerprint(
    definingClass = "Lkj6;",
    name = "b",
    returnType = "Z",
    parameters = listOf("Z"),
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
                iget-object v0, p0, Lkj6;->d:Lkr2;
                if-eqz v0, :default_pip_check
                sget-object v1, Lc81;->L:Ljava/util/WeakHashMap;
                invoke-virtual { v1, v0 }, Ljava/util/WeakHashMap;->get(Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v1
                if-eqz v1, :default_pip_check
                check-cast v1, Lc81;
                iget-object v1, v1, Lc81;->t:Lv81;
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
    }
}
