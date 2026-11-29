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

private data class PlannedEdit(
    val index: Int,
    val isReplace: Boolean,
    val smali: String,
)

@Suppress("unused")
val moveOpenInNewTabPatch = bytecodePatch(
    name = "Move Open in new tab to bottom",
    description = "Moves Share link to the top and Open in new tab right below Share link in the link context menu.",
    default = false,
) {
    execute {
        val populatorClass = ContextMenuBuildItemsFingerprint.classDef
        val method = ContextMenuBuildItemsFingerprint.method
        val insns = method.instructions.toList()

        fun isInvoke(opcode: Opcode) =
            opcode == Opcode.INVOKE_VIRTUAL ||
                opcode == Opcode.INVOKE_VIRTUAL_RANGE ||
                opcode == Opcode.INVOKE_STATIC ||
                opcode == Opcode.INVOKE_STATIC_RANGE

        fun rangeArgReg(insn: com.android.tools.smali.dexlib2.iface.instruction.Instruction, argPosition: Int): Int {
            return if (insn is FiveRegisterInstruction) {
                when (argPosition) {
                    0 -> insn.registerC
                    1 -> insn.registerD
                    else -> insn.registerE
                }
            } else {
                (insn as RegisterRangeInstruction).startRegister + argPosition
            }
        }

        // 1. Wywołanie ju2.j(IZ)Lkw8; -> "Otwórz w nowej karcie"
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
            ref.name == "E" && ref.parameterTypes.size == 1 && rangeArgReg(insn, 1) == newTabItemReg
        }

        val addRef = (addNewTabInsn as ReferenceInstruction).reference as MethodReference
        val listClassType = addRef.definingClass.toString()
        val addMethodName = addRef.name.toString()
        val addParamType = addRef.parameterTypes[0].toString()
        val addReturnType = addRef.returnType.toString()
        val linkGroupListReg = rangeArgReg(addNewTabInsn, 0)

        // 2. Wywołanie k(14, 15) lub i(14, ...) -> "Udostępnij link" (literał 14 w pierwszym argumencie)
        val shareCallIndex = insns.drop(newTabJIndex + 1).indexOfFirst { insn ->
            if (!isInvoke(insn.opcode)) return@indexOfFirst false
            val ref = (insn as ReferenceInstruction).reference as? MethodReference ?: return@indexOfFirst false
            if (ref.definingClass != "Lju2;" || ref.returnType != "Lkw8;") return@indexOfFirst false
            if (ref.name != "k" && ref.name != "i") return@indexOfFirst false
            val firstArgReg = rangeArgReg(insn, 0)
            val constInsn = insns.take(insn.location.index).lastOrNull { prev ->
                prev is OneRegisterInstruction &&
                    prev.registerA == firstArgReg &&
                    prev is NarrowLiteralInstruction
            } as? NarrowLiteralInstruction
            constInsn?.narrowLiteral == 14
        } + (newTabJIndex + 1)

        val shareItemReg = (insns[shareCallIndex + 1] as OneRegisterInstruction).registerA

        val addShareInsn = insns.drop(shareCallIndex + 2).first { insn ->
            if (!isInvoke(insn.opcode)) return@first false
            val ref = (insn as ReferenceInstruction).reference as? MethodReference ?: return@first false
            ref.name == "E" && ref.parameterTypes.size == 1 && rangeArgReg(insn, 1) == shareItemReg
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

        val prependShareHelper = ImmutableMethod(
            populatorClass.type,
            "prependPendingShare",
            listOf(ImmutableMethodParameter(listClassType, null, "list")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(3, emptyList(), null, null),
        ).toMutable()

        prependShareHelper.addInstructions(
            0,
            """
                sget-object v0, Lju2;->pendingShareItem:Lkw8;
                if-eqz v0, :end_prepend
                const/4 v1, 0x0
                sput-object v1, Lju2;->pendingShareItem:Lkw8;
                if-eqz p0, :end_prepend
                const/4 v1, 0x0
                invoke-virtual { p0, v1, v0 }, Ljava/util/ArrayList;->add(ILjava/lang/Object;)V
                :end_prepend
                return-void
            """.trimIndent(),
        )

        val appendNewTabHelper = ImmutableMethod(
            populatorClass.type,
            "appendPendingNewTab",
            listOf(ImmutableMethodParameter(listClassType, null, "list")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(2, emptyList(), null, null),
        ).toMutable()

        appendNewTabHelper.addInstructions(
            0,
            """
                sget-object v0, Lju2;->pendingNewTabItem:Lkw8;
                if-eqz v0, :end_append
                const/4 v1, 0x0
                sput-object v1, Lju2;->pendingNewTabItem:Lkw8;
                if-eqz p0, :end_append
                invoke-virtual { p0, v0 }, $listClassType->$addMethodName($addParamType)$addReturnType
                :end_append
                return-void
            """.trimIndent(),
        )

        populatorClass.methods.add(prependShareHelper)
        populatorClass.methods.add(appendNewTabHelper)

        val edits = listOf(
            PlannedEdit(
                index = addNewTabInsn.location.index,
                isReplace = true,
                smali = "sput-object v$newTabItemReg, Lju2;->pendingNewTabItem:Lkw8;",
            ),
            PlannedEdit(
                index = addShareInsn.location.index,
                isReplace = true,
                smali = "sput-object v$shareItemReg, Lju2;->pendingShareItem:Lkw8;",
            ),
            PlannedEdit(
                index = addShareInsn.location.index + 1,
                isReplace = false,
                smali = "invoke-static/range { v$linkGroupListReg .. v$linkGroupListReg }, Lju2;->appendPendingNewTab($listClassType)V",
            ),
            PlannedEdit(
                index = addNewTabInsn.location.index + 1,
                isReplace = false,
                smali = "invoke-static/range { v$linkGroupListReg .. v$linkGroupListReg }, Lju2;->prependPendingShare($listClassType)V",
            ),
        ).sortedByDescending { it.index }

        for (edit in edits) {
            if (edit.isReplace) {
                method.replaceInstruction(edit.index, edit.smali)
            } else {
                method.addInstructions(edit.index, edit.smali)
            }
        }
    }
}
