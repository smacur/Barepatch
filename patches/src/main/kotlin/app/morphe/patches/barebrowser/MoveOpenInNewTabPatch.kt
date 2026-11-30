package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableField.Companion.toMutable
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableField
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal object ContextMenuBuildItemsFingerprint : Fingerprint(
    definingClass = "Lju2;",
    name = "a",
    returnType = "Ljava/util/List;",
    parameters = emptyList(),
)

@Suppress("unused")
val moveOpenInNewTabPatch = bytecodePatch(
    name = "Move Open in new tab to bottom",
    description = "Moves Share link to the top and Open in new tab to the bottom of the link context menu.",
    default = false,
) {
    execute {
        val populatorClass = ContextMenuBuildItemsFingerprint.classDef
        val method = ContextMenuBuildItemsFingerprint.method
        val insns = method.instructions.toList()

        fun isInvoke(opcode: Opcode): Boolean =
            opcode == Opcode.INVOKE_VIRTUAL ||
                opcode == Opcode.INVOKE_VIRTUAL_RANGE ||
                opcode == Opcode.INVOKE_STATIC ||
                opcode == Opcode.INVOKE_STATIC_RANGE

        fun argReg(insn: Instruction, pos: Int): Int =
            if (insn is FiveRegisterInstruction) {
                when (pos) {
                    0 -> insn.registerC
                    1 -> insn.registerD
                    else -> insn.registerE
                }
            } else {
                (insn as RegisterRangeInstruction).startRegister + pos
            }

        // 1. ju2.j(3, zA) -> "Otwórz w nowej karcie"
        val newTabJIndex = insns.indexOfFirst { insn ->
            isInvoke(insn.opcode) &&
                ((insn as ReferenceInstruction).reference as? MethodReference)?.let {
                    it.definingClass == "Lju2;" && it.name == "j" && it.returnType == "Lkw8;"
                } == true
        }
        val newTabItemReg = (insns[newTabJIndex + 1] as OneRegisterInstruction).registerA

        val addNewTabInsn = insns.drop(newTabJIndex + 2).first { insn ->
            if (!isInvoke(insn.opcode)) return@first false
            val ref = (insn as ReferenceInstruction).reference as? MethodReference ?: return@first false
            ref.name == "E" && ref.parameterTypes.size == 1 && argReg(insn, 1) == newTabItemReg
        }
        val groupReg = argReg(addNewTabInsn, 0)

        // 2. ju2.k(14, 15) / ju2.i(14, ...) -> "Udostępnij link"
        var shareCallIndex = -1
