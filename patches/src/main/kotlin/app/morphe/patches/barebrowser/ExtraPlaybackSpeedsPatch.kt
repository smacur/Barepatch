package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

internal object PlayerSpeedsClinitFingerprint : Fingerprint(
    definingClass = "Lv81;",
    name = "<clinit>",
    returnType = "V",
    parameters = emptyList(),
)

internal object PlayerSpeedMenuClickFingerprint : Fingerprint(
    definingClass = "Lg81;",
    name = "onClick",
    returnType = "V",
    parameters = listOf("Landroid/view/View;"),
)

@Suppress("unused")
val extraPlaybackSpeedsPatch = bytecodePatch(
    name = "Extra playback speeds",
    description = "Adds 2.5x and 3.5x-5.0x (in 0.5x steps) to Bare Browser fullscreen player speed menu.",
    default = false,
) {
    execute {
        PlayerSpeedsClinitFingerprint.method.addInstructions(
            0,
            """
                const/16 v0, 0xe
                new-array v0, v0, [D
                fill-array-data v0, :speed_array
                sput-object v0, Lv81;->Y0:[D
                return-void

                :speed_array
                .array-data 8
                    0x3fd0000000000000L
                    0x3fe0000000000000L
                    0x3fe8000000000000L
                    0x3ff0000000000000L
                    0x3ff4000000000000L
                    0x3ff8000000000000L
                    0x3ffc000000000000L
                    0x4000000000000000L
                    0x4004000000000000L
                    0x4008000000000000L
                    0x400c000000000000L
                    0x4010000000000000L
                    0x4012000000000000L
                    0x4014000000000000L
                .end array-data
            """.trimIndent(),
        )

        val clickMethod = PlayerSpeedMenuClickFingerprint.method
        val limitInsn = clickMethod.instructions.first {
            (it.opcode == Opcode.CONST_16 || it.opcode == Opcode.CONST) &&
                (it as NarrowLiteralInstruction).narrowLiteral == 9
        }
        val reg = (limitInsn as OneRegisterInstruction).registerA
        clickMethod.replaceInstruction(limitInsn.location.index, "const/16 v$reg, 0xe")
    }
}
