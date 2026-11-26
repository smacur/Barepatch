package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal object IncognitoModelInitFingerprint : Fingerprint(
    definingClass = "Lzp7;",
    name = "c",
    returnType = "V",
    parameters = emptyList(),
)

internal object TabModelImplInitFingerprint : Fingerprint(
    definingClass = "Ledf;",
    name = "<init>",
    returnType = "V",
)

internal object TabModelSelectorInitFingerprint : Fingerprint(
    definingClass = "Lgyf;",
    name = "y",
    returnType = "V",
    parameters = listOf("Lorg/chromium/chrome/browser/tab_ui/TabContentManager;"),
)

internal object UndoBarPendingClosureFingerprint : Fingerprint(
    definingClass = "Lobg;",
    name = "r",
    returnType = "V",
    parameters = listOf("Ljava/util/ArrayList;", "Z", "I"),
)

internal object SnackbarShowFingerprint : Fingerprint(
    definingClass = "Ltke;",
    name = "l",
    returnType = "V",
    parameters = listOf("Lhke;"),
)

@Suppress("unused")
val incognitoUndoPatch = bytecodePatch(
    name = "Undo close tab (Regular & Incognito)",
    description = "Shows the Undo snackbar when closing tabs in both Regular and Incognito modes.",
    default = false,
) {
    execute {
        val initMethod = IncognitoModelInitFingerprint.method
        val initInstructions = initMethod.implementation!!.instructions
        val edfInitIndex = initInstructions.indexOfFirst { instruction ->
            instruction.opcode == Opcode.INVOKE_DIRECT_RANGE &&
                ((instruction as? ReferenceInstruction)?.reference as? MethodReference)?.let {
                    it.definingClass == "Ledf;" && it.name == "<init>"
                } == true
        }

        if (edfInitIndex != -1) {
            val rangeInstr = initInstructions[edfInitIndex] as RegisterRangeInstruction
            val lastArgReg = rangeInstr.startRegister + rangeInstr.registerCount - 1
            initMethod.addInstructions(
                edfInitIndex,
                """
                    const/16 v$lastArgReg, 0x1
                """.trimIndent(),
            )
        }

        val edfMethod = TabModelImplInitFingerprint.method
        val edfInstructions = edfMethod.implementation!!.instructions
        val isOffTheRecordIndex = edfInstructions.indexOfFirst { instruction ->
            instruction.opcode == Opcode.INVOKE_VIRTUAL &&
                ((instruction as? ReferenceInstruction)?.reference as? MethodReference)?.let {
                    it.definingClass == "Lorg/chromium/chrome/browser/profiles/Profile;" && it.name == "i"
                } == true
        }

        if (isOffTheRecordIndex != -1) {
            val moveResultIndex = isOffTheRecordIndex + 1
            val reg = (edfInstructions[moveResultIndex] as OneRegisterInstruction).registerA
            edfMethod.addInstructions(
                moveResultIndex + 1,
                """
                    const/4 v$reg, 0x0
                """.trimIndent(),
            )
        }

        val snackbarMethod = SnackbarShowFingerprint.method
        val snackbarInstructions = snackbarMethod.implementation!!.instructions
        val prefStringIndex = snackbarInstructions.indexOfFirst { instruction ->
            instruction.opcode == Opcode.CONST_STRING &&
                ((instruction as? ReferenceInstruction)?.reference as? StringReference)?.string == "Bare.Appearance.Snackbars"
        }

        if (prefStringIndex != -1) {
            val moveResultIndex = (prefStringIndex until snackbarInstructions.size).firstOrNull { idx ->
                snackbarInstructions[idx].opcode == Opcode.MOVE_RESULT
            }
            if (moveResultIndex != null) {
                val reg = (snackbarInstructions[moveResultIndex] as OneRegisterInstruction).registerA
                snackbarMethod.addInstructions(
                    moveResultIndex + 1,
                    """
                        const/4 v$reg, 0x1
                    """.trimIndent(),
                )
            }
        }

        val selectorClass = TabModelSelectorInitFingerprint.classDef
        val attachHelper = ImmutableMethod(
            selectorClass.type,
            "attachUndoObservers",
            listOf(ImmutableMethodParameter("Lgyf;", null, "selector")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(4, emptyList(), null, null),
        ).toMutable()

        attachHelper.addInstructions(
            0,
            """
                iget-object v0, p0, Lgyf;->w:Landroid/content/Context;
                instance-of v1, v0, Lorg/chromium/chrome/browser/ChromeTabbedActivity;
                if-eqz v1, :end_attach
                check-cast v0, Lorg/chromium/chrome/browser/ChromeTabbedActivity;
                iget-object v0, v0, Lorg/chromium/chrome/browser/ChromeTabbedActivity;->i2:Lpbg;
                if-eqz v0, :end_attach
                iget-object v0, v0, Lpbg;->w:Lobg;
                if-eqz v0, :end_attach
                const/4 v1, 0x0
                invoke-virtual { p0, v1 }, Layf;->l(Z)Lorg/chromium/chrome/browser/tabmodel/TabModel;
                move-result-object v1
                if-eqz v1, :attach_incognito
                invoke-interface { v1, v0 }, Lorg/chromium/chrome/browser/tabmodel/TabModel;->Z(Loxf;)V
                :attach_incognito
                const/4 v1, 0x1
                invoke-virtual { p0, v1 }, Layf;->l(Z)Lorg/chromium/chrome/browser/tabmodel/TabModel;
                move-result-object v1
                if-eqz v1, :end_attach
                invoke-interface { v1, v0 }, Lorg/chromium/chrome/browser/tabmodel/TabModel;->Z(Loxf;)V
                :end_attach
                return-void
            """.trimIndent(),
        )

        selectorClass.methods.add(attachHelper)

        val selectorInitMethod = TabModelSelectorInitFingerprint.method
        selectorInitMethod.addInstructions(
            selectorInitMethod.implementation!!.instructions.size - 1,
            """
                invoke-static/range { p0 .. p0 }, Lgyf;->attachUndoObservers(Lgyf;)V
            """.trimIndent(),
        )

        val pendingClosureMethod = UndoBarPendingClosureFingerprint.method
        val pendingInstructions = pendingClosureMethod.implementation!!.instructions
        val getModelIndex = pendingInstructions.indexOfFirst { instruction ->
            instruction.opcode == Opcode.INVOKE_VIRTUAL &&
                ((instruction as? ReferenceInstruction)?.reference as? MethodReference)?.let {
                    it.definingClass == "Layf;" && it.name == "l" && it.parameterTypes == listOf("Z")
                } == true
        }

        if (getModelIndex != -1) {
            val reg = (pendingInstructions[getModelIndex] as FiveRegisterInstruction).registerC
            pendingClosureMethod.replaceInstruction(
                getModelIndex,
                "invoke-virtual { v$reg }, Layf;->i()Lorg/chromium/chrome/browser/tabmodel/TabModel;",
            )
        }
    }
}

