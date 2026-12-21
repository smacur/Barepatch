package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

internal object ExtraSpeedsPlayerViewResolveFingerprint : Fingerprint(
    returnType = "Ljava/lang/String;",
    parameters = listOf("D"),
    strings = listOf("%d:%02d:%02d", "%d:%02d"),
)

@Suppress("unused")
val extraPlaybackSpeedsPatch = bytecodePatch(
    name = "Extra playback speeds",
    description = "Adds 2.5x and 3.5x-5.0x (in 0.5x steps) to Bare Browser fullscreen player speed menu.",
    default = false,
) {
    execute {
        val playerViewClass = ExtraSpeedsPlayerViewResolveFingerprint.classDef
        val playerViewType = playerViewClass.type

        val speedsField = playerViewClass.fields.firstOrNull { field ->
            (field.accessFlags and AccessFlags.STATIC.value) != 0 && field.type == "[D"
        } ?: error("ExtraPlaybackSpeeds: nie znaleziono statycznego pola [D w $playerViewType")

        val clinitMethod = playerViewClass.methods.firstOrNull { it.name == "<clinit>" }
            ?: error("ExtraPlaybackSpeeds: nie znaleziono <clinit> w $playerViewType")

        val returnVoidIndex = clinitMethod.instructions
            .indexOfFirst { it.opcode == Opcode.RETURN_VOID }
            .takeIf { it != -1 } ?: 0

        clinitMethod.addInstructions(
            returnVoidIndex,
            """
                const/16 v0, 0xe
                new-array v0, v0, [D
                fill-array-data v0, :speed_array
                sput-object v0, $playerViewType->${speedsField.name}:[D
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

        val speedMenuClickFingerprint = object : Fingerprint(
            name = "onClick",
            returnType = "V",
            parameters = listOf("Landroid/view/View;"),
            custom = { method, classDef ->
                val insns = method.implementation?.instructions
                if (insns == null) {
                    false
                } else {
                    val hasLimit9 = insns.any { insn ->
                        (insn.opcode == Opcode.CONST_16 || insn.opcode == Opcode.CONST) &&
                            (insn as NarrowLiteralInstruction).narrowLiteral == 9
                    }
                    hasLimit9 && (
                        classDef.fields.any { it.type == playerViewType } ||
                            insns.any { insn ->
                                insn.opcode == Opcode.SGET_OBJECT &&
                                    ((insn as? ReferenceInstruction)?.reference as? FieldReference)?.let { ref ->
                                        ref.definingClass == playerViewType && ref.name == speedsField.name
                                    } == true
                            }
                        )
                }
            },
        ) {}

        val clickMethod = speedMenuClickFingerprint.method
        val limitInsn = clickMethod.instructions.first {
            (it.opcode == Opcode.CONST_16 || it.opcode == Opcode.CONST) &&
                (it as NarrowLiteralInstruction).narrowLiteral == 9
        }
        val reg = (limitInsn as OneRegisterInstruction).registerA
        clickMethod.replaceInstruction(limitInsn.location.index, "const/16 v$reg, 0xe")
    }
}
