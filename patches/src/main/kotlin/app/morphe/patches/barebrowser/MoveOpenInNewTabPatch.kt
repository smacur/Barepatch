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

private data class PatchAction(
    val index: Int,
    val replace: Boolean,
    val code: String,
)

@Suppress("unused")
val moveOpenInNewTabPatch = bytecodePatch(
    name = "Move Open in new tab to bottom",
    description = "Moves Share link and Open in new tab to the end of the link context menu.",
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

        fun getArgReg(insn: Instruction, pos: Int): Int =
            if (insn is FiveRegisterInstruction) {
                when (pos) {
                    0 -> insn.registerC
                    1 -> insn.registerD
                    else -> insn.registerE
                }
            } else {
                (insn as RegisterRangeInstruction).startRegister + pos
            }

        val newTabJIndex = insns.indexOfFirst { insn ->
            isInvoke(insn.opcode) &&
                ((insn as ReferenceInstruction).reference as? MethodReference)?.let {
                    it.definingClass == "Lju2;" && it.name == "j" && it.returnType == "Lkw8;"
                } == true
        }
        if (newTabJIndex < 0) return@execute

        val newTabItemReg = (insns[newTabJIndex + 1] as OneRegisterInstruction).registerA

        val addNewTabInsn = insns.drop(newTabJIndex + 2).firstOrNull { insn ->
            if (!isInvoke(insn.opcode)) return@firstOrNull false
            val ref = (insn as ReferenceInstruction).reference as? MethodReference ?: return@firstOrNull false
            ref.name == "E" && ref.parameterTypes.size == 1 && getArgReg(insn, 1) == newTabItemReg
        } ?: return@execute

        val addRef = (addNewTabInsn as ReferenceInstruction).reference as MethodReference
        val listType = addRef.definingClass
        val addName = addRef.name
        val addParam = addRef.parameterTypes[0]
        val addRet = addRef.returnType
        val groupReg = getArgReg(addNewTabInsn, 0)

        val shareCallRelIndex = insns.drop(newTabJIndex + 1).indexOfFirst { insn ->
            if (!isInvoke(insn.opcode)) return@indexOfFirst false
            val ref = (insn as ReferenceInstruction).reference as? MethodReference ?: return@indexOfFirst false
            if (ref.definingClass != "Lju2;" || ref.returnType != "Lkw8;") return@indexOfFirst false
            if (ref.name != "k" && ref.name != "i") return@indexOfFirst false
            val arg0Reg = getArgReg(insn, 0)
            val prevConst = insns.take(insn.location.index).lastOrNull { prev ->
                prev is NarrowLiteralInstruction &&
                    prev is OneRegisterInstruction &&
                    prev.registerA == arg0Reg
            } as? NarrowLiteralInstruction
            prevConst?.narrowLiteral == 14
        }
        if (shareCallRelIndex < 0) return@execute

        val shareCallIndex = newTabJIndex + 1 + shareCallRelIndex
        val shareItemReg = (insns[shareCallIndex + 1] as OneRegisterInstruction).registerA

        val addShareInsn = insns.drop(shareCallIndex + 2).firstOrNull { insn ->
            if (!isInvoke(insn.opcode)) return@firstOrNull false
            val ref = (insn as ReferenceInstruction).reference as? MethodReference ?: return@firstOrNull false
            ref.name == "E" && ref.parameterTypes.size == 1 && getArgReg(insn, 1) == shareItemReg
        } ?: return@execute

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

        val flushHelper = ImmutableMethod(
            populatorClass.type,
            "flushPendingItems",
            listOf(ImmutableMethodParameter("Ljava/lang/Object;", null, "target")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(4, emptyList(), null, null),
        ).toMutable()

        flushHelper.addInstructions(
            0,
            """
                sget-object v0, Lju2;->pendingShareItem:Lkw8;
                const/4 v1, 0x0
                sput-object v1, Lju2;->pendingShareItem:Lkw8;
                if-eqz v0, :check_new_tab
                if-eqz p0, :check_new_tab
                instance-of v3, p0, $listType
                if-eqz v3, :check_new_tab
                move-object v2, p0
                check-cast v2, $listType
                invoke-virtual { v2, v0 }, $listType->$addName($addParam)$addRet
                :check_new_tab
                sget-object v0, Lju2;->pendingNewTabItem:Lkw8;
                sput-object v1, Lju2;->pendingNewTabItem:Lkw8;
                if-eqz v0, :done
                if-eqz p0, :done
                instance-of v3, p0, $listType
                if-eqz v3, :done
                move-object v2, p0
                check-cast v2, $listType
                invoke-virtual { v2, v0 }, $listType->$addName($addParam)$addRet
                :done
                return-void
            """.trimIndent(),
        )

        populatorClass.methods.add(flushHelper)

        val actions = listOf(
            PatchAction(
                index = addNewTabInsn.location.index,
                replace = true,
                code = "sput-object v$newTabItemReg, Lju2;->pendingNewTabItem:Lkw8;",
            ),
            PatchAction(
                index = addShareInsn.location.index,
                replace = true,
                code = "sput-object v$shareItemReg, Lju2;->pendingShareItem:Lkw8;",
            ),
            PatchAction(
                index = addShareInsn.location.index + 1,
                replace = false,
                code = "invoke-static/range { v$groupReg .. v$groupReg }, Lju2;->flushPendingItems(Ljava/lang/Object;)V",
            ),
        ).sortedByDescending { it.index }

        for (action in actions) {
            if (action.replace) {
                method.replaceInstruction(action.index, action.code)
            } else {
                method.addInstructions(action.index, action.code)
            }
        }
    }
}
