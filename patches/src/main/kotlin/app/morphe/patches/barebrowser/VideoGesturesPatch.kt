package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction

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
    description = "Makes Bare Browser fullscreen player scrubbing 2x full-video range and ultra-responsive.",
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
    }
}
