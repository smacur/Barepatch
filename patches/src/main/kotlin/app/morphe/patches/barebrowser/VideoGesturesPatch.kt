package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal object PlayerOnScrollFingerprint : Fingerprint(
    definingClass = "Lt81;",
    name = "onScroll",
    returnType = "Z",
    parameters = listOf(
        "Landroid/view/MotionEvent;",
        "Landroid/view/MotionEvent;",
        "F",
        "F",
    ),
)

internal object PlayerScrubThrottleFingerprint : Fingerprint(
    definingClass = "Lv81;",
    name = "l",
    returnType = "V",
    parameters = listOf("D"),
)

internal object PlayerStepSeekFingerprint : Fingerprint(
    definingClass = "Lv81;",
    name = "r",
    returnType = "V",
    parameters = listOf("I"),
)

@Suppress("unused")
val videoGesturesPatch = bytecodePatch(
    name = "Better video gestures",
    description = "Makes Bare Browser fullscreen player scrubbing 2x full-video range, ultra-responsive, and reveals the seekbar while seeking.",
    default = false,
) {
    execute {
        val ninetyDoubleBits = java.lang.Double.doubleToRawLongBits(90.0)
        val fullVideoDoubleBits = java.lang.Double.doubleToRawLongBits(36000.0)

        val onScrollMethod = PlayerOnScrollFingerprint.method
        val instructions = onScrollMethod.implementation!!.instructions
        val ninetyIndex = instructions.indexOfFirst {
            it is WideLiteralInstruction && it.wideLiteral == ninetyDoubleBits
        }

        if (ninetyIndex != -1) {
            val ninetyReg = (instructions[ninetyIndex] as OneRegisterInstruction).registerA
            onScrollMethod.replaceInstruction(
                ninetyIndex,
                "const-wide v$ninetyReg, 0x${fullVideoDoubleBits.toString(16)}L",
            )

            val moveResultIndex = (ninetyIndex + 1 until instructions.size).firstOrNull {
                instructions[it].opcode == Opcode.MOVE_RESULT_WIDE
            }

            if (moveResultIndex != -1 && moveResultIndex != null) {
                val resReg = (instructions[moveResultIndex] as OneRegisterInstruction).registerA
                onScrollMethod.addInstructions(
                    moveResultIndex + 1,
                    """
                        add-double v$resReg, v$resReg, v$resReg
                    """.trimIndent(),
                )
            }
        }

        val scrubMethod = PlayerScrubThrottleFingerprint.method
        scrubMethod.implementation!!.instructions.forEachIndexed { index, instruction ->
            if (instruction is WideLiteralInstruction && instruction.wideLiteral == 200L) {
                val register = (instruction as OneRegisterInstruction).registerA
                scrubMethod.replaceInstruction(
                    index,
                    "const-wide/16 v$register, 0x10",
                )
            }
        }

        val playerClass = PlayerScrubThrottleFingerprint.classDef

        val showSeekbarForTimeMethod = ImmutableMethod(
            playerClass.type,
            "showSeekbarForTime",
            listOf(
                ImmutableMethodParameter("Lv81;", null, "player"),
                ImmutableMethodParameter("D", null, "time"),
            ),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(10, emptyList(), null, null),
        ).toMutable()

        showSeekbarForTimeMethod.addInstructions(
            0,
            """
                iget-boolean v0, p0, Lv81;->d0:Z
                if-nez v0, :end
                iget-boolean v0, p0, Lv81;->N:Z
                if-nez v0, :keep_open
                const/4 v0, 0x1
                invoke-virtual { p0, v0 }, Lv81;->p(Z)V
                :keep_open
                iget-object v0, p0, Lv81;->s:Landroid/os/Handler;
                if-eqz v0, :update_text
                iget-object v1, p0, Lv81;->U0:Lf81;
                if-eqz v1, :update_text
                invoke-virtual { v0, v1 }, Landroid/os/Handler;->removeCallbacks(Ljava/lang/Runnable;)V
                :update_text
                iget-object v0, p0, Lv81;->G:Landroid/widget/TextView;
                if-eqz v0, :update_bar
                invoke-static { p1, p2 }, Lv81;->c(D)Ljava/lang/String;
                move-result-object v1
                invoke-virtual { v0, v1 }, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
                :update_bar
                iget-boolean v0, p0, Lv81;->e0:Z
                if-nez v0, :end
                iget-wide v0, p0, Lv81;->g0:D
                const-wide/16 v2, 0x0
                cmpl-double v4, v0, v2
                if-lez v4, :end
                iget-object v4, p0, Lv81;->J:Landroid/widget/SeekBar;
                if-eqz v4, :end
                const-wide v2, 0x408f400000000000L
                mul-double v2, p1, v2
                div-double v2, v2, v0
                double-to-int v5, v2
                invoke-virtual { v4, v5 }, Landroid/widget/ProgressBar;->setProgress(I)V
                :end
                return-void
            """.trimIndent(),
        )

        val showSeekbarForDeltaMethod = ImmutableMethod(
            playerClass.type,
            "showSeekbarForDelta",
            listOf(
                ImmutableMethodParameter("Lv81;", null, "player"),
                ImmutableMethodParameter("I", null, "delta"),
            ),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(12, emptyList(), null, null),
        ).toMutable()

        showSeekbarForDeltaMethod.addInstructions(
            0,
            """
                iget-boolean v0, p0, Lv81;->d0:Z
                if-nez v0, :end
                iget-wide v2, p0, Lv81;->g0:D
                const-wide/16 v4, 0x0
                cmpg-double v6, v2, v4
                if-gez v6, :allowed
                if-gez p1, :allowed
                return-void
                :allowed
                iget-wide v0, p0, Lv81;->f0:D
                int-to-double v6, p1
                add-double v0, v0, v6
                cmpg-double v6, v0, v4
                if-gez v6, :check_max
                const-wide/16 v0, 0x0
                :check_max
                cmpl-double v6, v2, v4
                if-lez v6, :update_text
                cmpl-double v6, v0, v2
                if-lez v6, :store_time
                move-wide v0, v2
                :store_time
                iput-wide v0, p0, Lv81;->f0:D
                iget-object v6, p0, Lv81;->J:Landroid/widget/SeekBar;
                if-eqz v6, :update_text
                const-wide v8, 0x408f400000000000L
                mul-double v8, v0, v8
                div-double v8, v8, v2
                double-to-int v7, v8
                invoke-virtual { v6, v7 }, Landroid/widget/ProgressBar;->setProgress(I)V
                :update_text
                iget-object v6, p0, Lv81;->G:Landroid/widget/TextView;
                if-eqz v6, :show_bar
                invoke-static { v0, v1 }, Lv81;->c(D)Ljava/lang/String;
                move-result-object v7
                invoke-virtual { v6, v7 }, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
                :show_bar
                iget-boolean v6, p0, Lv81;->N:Z
                if-nez v6, :reset_timer
                const/4 v6, 0x1
                invoke-virtual { p0, v6 }, Lv81;->p(Z)V
                return-void
                :reset_timer
                invoke-virtual { p0 }, Lv81;->k()V
                :end
                return-void
            """.trimIndent(),
        )

        playerClass.methods.add(showSeekbarForTimeMethod)
        playerClass.methods.add(showSeekbarForDeltaMethod)

        scrubMethod.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p2 }, Lv81;->showSeekbarForTime(Lv81;D)V
            """.trimIndent(),
        )

        PlayerStepSeekFingerprint.method.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p1 }, Lv81;->showSeekbarForDelta(Lv81;I)V
            """.trimIndent(),
        )
    }
}
