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

@Suppress("unused")
val videoGesturesPatch = bytecodePatch(
    name = "Better video gestures",
    description = "Makes Bare Browser fullscreen player scrubbing 2x full-video range, ultra-responsive, and reveals the seekbar while scrubbing.",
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

        playerClass.methods.add(showSeekbarForTimeMethod)

        scrubMethod.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p2 }, Lv81;->showSeekbarForTime(Lv81;D)V
            """.trimIndent(),
        )
    }
}
