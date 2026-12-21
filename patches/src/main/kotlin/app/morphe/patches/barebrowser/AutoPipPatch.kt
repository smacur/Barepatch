package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Field
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal object PipControllerResolveFingerprint : Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    strings = listOf("cr_VideoPersist", "Error setting PiP params"),
)

internal object AutoPipControllerResolveFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("D", "D", "D", "I"),
    strings = listOf(
        "const v=bp.v;if(!v)return null;const st=v.style;st.setProperty('transition','scale %dms ease-out, translate %dms ease-out','important');if(%f<=1.001&&Math.abs(%f)<0.5&&Math.abs(%f)<0.5){st.setProperty('scale','1','important');bp.move(st,0,0,1);}else{st.setProperty('scale','%f','important');bp.move(st,%f,%f,%f);}return true;",
    ),
)

internal object AutoPipPlayerViewResolveFingerprint : Fingerprint(
    returnType = "Ljava/lang/String;",
    parameters = listOf("D"),
    strings = listOf("%.2f", "0+$", "\\.$", "\u00d7"),
)

private fun findActivityField(
    ownerType: String,
    fields: Iterable<Field>,
    methods: Iterable<Method>,
    preferredTypes: List<String>,
): Field? {
    val instanceFields = fields.filter { (it.accessFlags and AccessFlags.STATIC.value) == 0 }
    for (type in preferredTypes.distinct()) {
        instanceFields.firstOrNull { it.type == type }?.let { return it }
    }

    val fieldByKey = instanceFields.associateBy { it.name to it.type }
    val activityCallNames = setOf(
        "getWindow",
        "setRequestedOrientation",
        "isChangingConfigurations",
        "isFinishing",
    )

    for (method in methods) {
        val insns = method.implementation?.instructions?.toList() ?: continue
        val regToField = mutableMapOf<Int, FieldReference>()
        for (insn in insns) {
            when (insn.opcode) {
                Opcode.IGET_OBJECT -> {
                    val
