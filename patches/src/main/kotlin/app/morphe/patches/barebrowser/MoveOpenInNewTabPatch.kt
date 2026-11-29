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

private data class MenuEdit(
    val index: Int,
    val replace: Boolean,
    val smali: String,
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

        // 1. Wywołanie ju2.j(IZ)Lkw8; -> "Otwórz w nowej karcie"
        val newTabJIndex = insns.indexOfFirst { insn ->
            isInvoke(insn.opcode) &&
                ((insn as ReferenceInstruction).reference as? MethodReference)?.let {
                    it.definingClass == "Lju2;" && it.name == "j" && it.returnType == "Lkw8;"
                } == true
        }
        if (newTabJIndex < 0 || newTabJIndex + 1 >= insns.size) return@execute

        val newTabItemReg = (insns[newTabJIndex + 1] as? OneRegisterInstruction)?.registerA ?: return@execute

        val addNewTabInsn = insns.drop(newTabJIndex + 2).firstOrNull { insn ->
            if (!isInvoke(insn.opcode)) return@firstOrNull false
            val ref = (insn as ReferenceInstruction).reference as? MethodReference ?: return@firstOrNull false
            ref.name == "E" && ref.parameterTypes.size == 1 && argReg(insn, 1) == newTabItemReg
        } ?: return@execute

        val addRef = (addNewTabInsn as ReferenceInstruction).reference as MethodReference
        val listType = addRef.definingClass.toString()
        val addName = addRef.name.toString()
        val addParam = addRef.parameterTypes[0].toString()
        val addRet = addRef.returnType.toString()
        val groupReg = argReg(addNewTabInsn, 0)

        // 2. Wywołanie k(14, 15) lub i(14, ...) -> "Udostępnij link" (literał 14)
        var shareCallIndex = -1
        for (idx in (newTabJIndex + 1) until insns.size) {
            val insn = insns[idx]
            if (!isInvoke(insn.opcode)) continue
            val ref = (insn as ReferenceInstruction).reference as? MethodReference ?: continue
            if (ref.definingClass != "Lju2;" || ref.returnType != "Lkw8;") continue
            if (ref.name != "k" && ref.name != "i") continue
            val targetReg = argReg(insn, 0)
            var matchedConst14 = false
            for (back in (idx - 1) downTo 0) {
                val prev = insns[back]
                if (prev is OneRegisterInstruction && prev.registerA == targetReg) {
                    if (prev is NarrowLiteralInstruction) {
                        matchedConst14 = prev.narrowLiteral == 14
                    }
                    break
                }
            }
            if (matchedConst14) {
                shareCallIndex = idx
                break
            }
        }
        if (shareCallIndex < 0 || shareCallIndex + 1 >= insns.size) return@execute

        val shareItemReg = (insns[shareCallIndex + 1] as? OneRegisterInstruction)?.registerA ?: return@execute

        val addShareInsn = insns.drop(shareCallIndex + 2).firstOrNull { insn ->
            if (!isInvoke(insn.opcode)) return@firstOrNull false
            val ref = (insn as ReferenceInstruction).reference as? MethodReference ?: return@firstOrNull false
            ref.name == "E" && ref.parameterTypes.size == 1 && argReg(insn, 1) == shareItemReg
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

        val edits = listOf(
            MenuEdit(
                index = addNewTabInsn.location.index,
                replace = true,
                smali = "sput-object v$newTabItemReg, Lju2;->pendingNewTabItem:Lkw8;",
            ),
            MenuEdit(
                index = addShareInsn.location.index,
                replace = true,
                smali = "sput-object v$shareItemReg, Lju2;->pendingShareItem:Lkw8;",
            ),
            MenuEdit(
                index = addShareInsn.location.index + 1,
                replace = false,
                smali = "invoke-static/range { v$groupReg .. v$groupReg }, Lju2;->flushPendingItems(Ljava/lang/Object;)V",
            ),
        ).sortedByDescending { it.index }

        for (edit in edits) {
            if (edit.replace) {
                method.replaceInstruction(edit.index, edit.smali)
            } else {
                method.addInstructions(edit.index, edit.smali)
            }
        }
    }
}
