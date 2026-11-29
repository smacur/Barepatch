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
    description = "Moves the 'Open in new tab' option to the bottom of the link context menu.",
    default = false,
) {
    execute {
        val populatorClass = ContextMenuBuildItemsFingerprint.classDef
        val method = ContextMenuBuildItemsFingerprint.method
        val insns = method.instructions.toList()

        // Pierwsze wywołanie ju2.j(IZ)Lkw8; -> j(3, zA) ("Otwórz w nowej karcie")
        val jCallIndex = insns.indexOfFirst { insn ->
            (insn.opcode == Opcode.INVOKE_VIRTUAL || insn.opcode == Opcode.INVOKE_VIRTUAL_RANGE) &&
                ((insn as ReferenceInstruction).reference as? MethodReference)?.let {
                    it.definingClass == "Lju2;" && it.name == "j" && it.returnType == "Lkw8;"
                } == true
        }

        val itemReg = (insns[jCallIndex + 1] as OneRegisterInstruction).registerA

        // Pierwsze wywołanie E(...) po j(3, zA) dodające ten element (niezależnie od typu parametru)
        val addCallInsn = insns.drop(jCallIndex + 2).first { insn ->
            val isInvoke = insn.opcode == Opcode.INVOKE_VIRTUAL || insn.opcode == Opcode.INVOKE_VIRTUAL_RANGE
            if (!isInvoke) return@first false
            val ref = (insn as ReferenceInstruction).reference as? MethodReference ?: return@first false
            if (ref.name != "E" || ref.parameterTypes.size != 1) return@first false
            val argReg = if (insn is FiveRegisterInstruction) {
                insn.registerD
            } else {
                (insn as RegisterRangeInstruction).startRegister + 1
            }
            argReg == itemReg
        }

        val addRef = (addCallInsn as ReferenceInstruction).reference as MethodReference
        val addParamType = addRef.parameterTypes[0].toString()

        // Pierwsze isEmpty() listy (z wykluczeniem String.isEmpty()) -> koniec grupy linku
        val isEmptyInsn = insns.drop(addCallInsn.location.index + 1).first { insn ->
            val isInvoke = insn.opcode == Opcode.INVOKE_VIRTUAL || insn.opcode == Opcode.INVOKE_VIRTUAL_RANGE
            if (!isInvoke) return@first false
            val ref = (insn as ReferenceInstruction).reference as? MethodReference ?: return@first false
            ref.name == "isEmpty" && ref.returnType == "Z" && ref.definingClass != "Ljava/lang/String;"
        }

        val listReg = if (isEmptyInsn is FiveRegisterInstruction) {
            isEmptyInsn.registerC
        } else {
            (isEmptyInsn as RegisterRangeInstruction).startRegister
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

        val appendHelper = ImmutableMethod(
            populatorClass.type,
            "appendPendingNewTab",
            listOf(ImmutableMethodParameter("Llw8;", null, "list")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(2, emptyList(), null, null),
        ).toMutable()

        appendHelper.addInstructions(
            0,
            """
                sget-object v0, Lju2;->pendingNewTabItem:Lkw8;
                if-eqz v0, :end_append
                invoke-virtual { p0, v0 }, ${addRef.definingClass}->${addRef.name}($addParamType)${addRef.returnType}
                const/4 v0, 0x0
                sput-object v0, Lju2;->pendingNewTabItem:Lkw8;
                :end_append
                return-void
            """.trimIndent(),
        )

        populatorClass.methods.add(appendHelper)

        // Najpierw wstawiamy na końcu grupy (wyższy indeks), potem podmieniamy wyżej
        method.addInstructions(
            isEmptyInsn.location.index,
            """
                invoke-static/range { v$listReg .. v$listReg }, Lju2;->appendPendingNewTab(Llw8;)V
            """.trimIndent(),
        )

        method.replaceInstruction(
            addCallInsn.location.index,
            "sput-object v$itemReg, Lju2;->pendingNewTabItem:Lkw8;",
        )
    }
}
