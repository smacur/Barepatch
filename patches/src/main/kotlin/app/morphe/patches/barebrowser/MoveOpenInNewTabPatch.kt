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

private fun isInvokeOpcode(opcode: Opcode): Boolean {
    return opcode == Opcode.INVOKE_VIRTUAL ||
        opcode == Opcode.INVOKE_VIRTUAL_RANGE ||
        opcode == Opcode.INVOKE_STATIC ||
        opcode == Opcode.INVOKE_STATIC_RANGE
}

private fun getInvokeReg(insn: Instruction, pos: Int): Int {
    if (insn is FiveRegisterInstruction) {
        if (pos == 0) return insn.registerC
        if (pos == 1) return insn.registerD
        return insn.registerE
    }
    return (insn as RegisterRangeInstruction).startRegister + pos
}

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

        // 1. ju2.j(3, zA) -> "Otwórz w nowej karcie"
        var newTabJIndex = -1
        for (i in insns.indices) {
            val insn = insns[i]
            if (!isInvokeOpcode(insn.opcode)) continue
            val ref = (insn as ReferenceInstruction).reference as? MethodReference ?: continue
            if (ref.definingClass == "Lju2;" && ref.name == "j" && ref.returnType == "Lkw8;") {
                newTabJIndex = i
                break
            }
        }
        val newTabItemReg = (insns[newTabJIndex + 1] as OneRegisterInstruction).registerA

        var addNewTabIndex = -1
        var groupReg = -1
        for (i in (newTabJIndex + 2) until insns.size) {
            val insn = insns[i]
            if (!isInvokeOpcode(insn.opcode)) continue
            val ref = (insn as ReferenceInstruction).reference as? MethodReference ?: continue
            if (ref.name == "E" && ref.parameterTypes.size == 1 && getInvokeReg(insn, 1) == newTabItemReg) {
                addNewTabIndex = insn.location.index
                groupReg = getInvokeReg(insn, 0)
                break
            }
        }

        // 2. ju2.k(14, 15) -> "Udostępnij link" (parametr 1 = 14)
        var shareCallIndex = -1
        for (i in (newTabJIndex + 1) until insns.size) {
            val insn = insns[i]
            if (!isInvokeOpcode(insn.opcode)) continue
            val ref = (insn as ReferenceInstruction).reference as? MethodReference ?: continue
            if (ref.definingClass != "Lju2;" || ref.returnType != "Lkw8;") continue
            if (ref.name != "k" && ref.name != "i") continue
            val firstParamReg = getInvokeReg(insn, 1)
            for (back in (i - 1) downTo 0) {
                val prev = insns[back]
                if (prev is OneRegisterInstruction && prev.registerA == firstParamReg) {
                    if (prev is NarrowLiteralInstruction && prev.narrowLiteral == 14) {
                        shareCallIndex = i
                    }
                    break
                }
            }
            if (shareCallIndex >= 0) break
        }
        val shareItemReg = (insns[shareCallIndex + 1] as OneRegisterInstruction).registerA

        var addShareIndex = -1
        for (i in (shareCallIndex + 2) until insns.size) {
            val insn = insns[i]
            if (!isInvokeOpcode(insn.opcode)) continue
            val ref = (insn as ReferenceInstruction).reference as? MethodReference ?: continue
            if (ref.name == "E" && ref.parameterTypes.size == 1 && getInvokeReg(insn, 1) == shareItemReg) {
                addShareIndex = insn.location.index
                break
            }
        }

        populatorClass.fields.add(
            ImmutableField(
                populatorClass.type,
                "pendingNewTabItem",
                "Lkw8;",
                AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
                null,
                null,
                null,
            ).toMutable(),
        )
        populatorClass.fields.add(
            ImmutableField(
                populatorClass.type,
                "pendingShareItem",
                "Lkw8;",
                AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
                null,
                null,
                null,
            ).toMutable(),
        )

        val applyHelper = ImmutableMethod(
            populatorClass.type,
            "applyLinkMenuOrder",
            listOf(ImmutableMethodParameter("Ltl8;", null, "list")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(4, emptyList(), null, null),
        ).toMutable()

        applyHelper.addInstructions(
            0,
            """
                const/4 v1, 0x0
                sget-object v0, Lju2;->pendingShareItem:Lkw8;
                sput-object v1, Lju2;->pendingShareItem:Lkw8;
                if-eqz v0, :check_new_tab
                if-eqz p0, :check_new_tab
                const/4 v2, 0x0
                invoke-virtual { p0, v2, v0 }, Ltl8;->add(ILjava/lang/Object;)V
                :check_new_tab
                sget-object v0, Lju2;->pendingNewTabItem:Lkw8;
                sput-object v1, Lju2;->pendingNewTabItem:Lkw8;
                if-eqz v0, :done
                if-eqz p0, :done
                invoke-virtual { p0, v0 }, Ltl8;->E(Ljava/lang/Object;)V
                :done
                return-void
            """.trimIndent(),
        )

        populatorClass.methods.add(applyHelper)

        method.addInstructions(
            addShareIndex + 1,
            "invoke-static/range { v$groupReg .. v$groupReg }, Lju2;->applyLinkMenuOrder(Ltl8;)V",
        )
        method.replaceInstruction(
            addShareIndex,
            "sput-object v$shareItemReg, Lju2;->pendingShareItem:Lkw8;",
        )
        method.replaceInstruction(
            addNewTabIndex,
            "sput-object v$newTabItemReg, Lju2;->pendingNewTabItem:Lkw8;",
        )
    }
}
