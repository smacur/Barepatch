package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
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
    returnType = "Landroid/widget/TextView;",
    parameters = listOf("Lorg/chromium/chrome/browser/ChromeTabbedActivity;"),
    strings = listOf("tnum"),
)

@Suppress("unused")
val autoPipPatch = bytecodePatch(
    name = "Auto PiP in fullscreen player",
    description = "Automatically enters Picture-in-Picture when leaving Bare Browser from its fullscreen video player.",
    default = false,
) {
    execute {
        val pipClass = PipControllerResolveFingerprint.classDef
        val pipUpdateMethod = PipControllerResolveFingerprint.method

        val shouldAttemptMethod = pipClass.methods.firstOrNull {
            it.returnType == "Z" &&
                it.parameterTypes.size == 1 &&
                it.parameterTypes[0].toString() == "Z"
        } ?: error("AutoPip: nie znaleziono shouldAttemptMethod w ${pipClass.type}")

        val pipActivityField = pipUpdateMethod.instructions.firstNotNullOfOrNull { insn ->
            if (insn.opcode == Opcode.IGET_OBJECT) {
                val ref = (insn as ReferenceInstruction).reference as? FieldReference
                if (ref != null && ref.definingClass == pipClass.type) ref else null
            } else {
                null
            }
        } ?: error("AutoPip: nie znaleziono pipActivityField w ${pipClass.type}->${pipUpdateMethod.name}")

        val controllerClass = AutoPipControllerResolveFingerprint.classDef
        val controllerType = controllerClass.type
        val weakMapField = controllerClass.fields.firstOrNull { it.type == "Ljava/util/WeakHashMap;" }
            ?: error("AutoPip: nie znaleziono weakMapField w $controllerType")
        val controllerActivityField = controllerClass.fields.firstOrNull {
            it.type == "Lorg/chromium/chrome/browser/ChromeTabbedActivity;"
        } ?: error("AutoPip: nie znaleziono controllerActivityField w $controllerType")

        val playerViewClass = AutoPipPlayerViewResolveFingerprint.classDef
        val playerViewType = playerViewClass.type
        val playerViewField = controllerClass.fields.firstOrNull { it.type == playerViewType }
            ?: error("AutoPip: nie znaleziono playerViewField ($playerViewType) w $controllerType")
        val playerViewActivityField = playerViewClass.fields.firstOrNull {
            it.type == "Lorg/chromium/chrome/browser/ChromeTabbedActivity;"
        } ?: error("AutoPip: nie znaleziono playerViewActivityField w $playerViewType")

        val playerReadyMethod = playerViewClass.methods.firstOrNull { method ->
            method.returnType == "V" &&
                method.parameterTypes.isEmpty() &&
                method.implementation?.instructions?.any { insn ->
                    (insn is WideLiteralInstruction && insn.wideLiteral == 0x154L) ||
                        (insn is NarrowLiteralInstruction && insn.narrowLiteral == 0x154)
                } == true
        } ?: error("AutoPip: nie znaleziono playerReadyMethod w $playerViewType")

        val hideMethod = controllerClass.methods.firstOrNull { method ->
            method.returnType == "V" &&
                method.parameterTypes.isEmpty() &&
                method.implementation?.instructions?.any { insn ->
                    insn.opcode == Opcode.INVOKE_VIRTUAL &&
                        ((insn as? ReferenceInstruction)?.reference as? MethodReference)?.name == "removeCallbacksAndMessages"
                } == true
        } ?: error("AutoPip: nie znaleziono hideMethod w $controllerType")

        shouldAttemptMethod.addInstructions(
            0,
            """
                iget-object v0, p0, ${pipActivityField.definingClass}->${pipActivityField.name}:${pipActivityField.type}
                if-eqz v0, :default_pip_check
                sget-object v1, $controllerType->${weakMapField.name}:Ljava/util/WeakHashMap;
                invoke-virtual { v1, v0 }, Ljava/util/WeakHashMap;->get(Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v1
                if-eqz v1, :default_pip_check
                check-cast v1, $controllerType
                iget-object v1, v1, $controllerType->${playerViewField.name}:$playerViewType
                if-eqz v1, :default_pip_check
                if-eqz p1, :check_pip_state
                invoke-virtual { v0 }, Landroid/app/Activity;->isInPictureInPictureMode()Z
                move-result v1
                if-eqz v1, :check_pip_state
                const/4 v0, 0x0
                return v0
                :check_pip_state
                invoke-virtual { v0 }, Landroid/app/Activity;->isChangingConfigurations()Z
                move-result v1
                if-nez v1, :ret_pip_false
                invoke-virtual { v0 }, Landroid/app/Activity;->isFinishing()Z
                move-result v1
                if-nez v1, :ret_pip_false
                const/4 v0, 0x1
                return v0
                :ret_pip_false
                const/4 v0, 0x0
                return v0
                :default_pip_check
                nop
            """.trimIndent(),
        )

        playerReadyMethod.addInstructions(
            0,
            """
                iget-object v0, p0, $playerViewType->${playerViewActivityField.name}:Lorg/chromium/chrome/browser/ChromeTabbedActivity;
                if-eqz v0, :skip_pip_on
                new-instance v1, Landroid/app/PictureInPictureParams${'$'}Builder;
                invoke-direct { v1 }, Landroid/app/PictureInPictureParams${'$'}Builder;-><init>()V
                const/4 v2, 0x1
                invoke-virtual { v1, v2 }, Landroid/app/PictureInPictureParams${'$'}Builder;->setAutoEnterEnabled(Z)Landroid/app/PictureInPictureParams${'$'}Builder;
                move-result-object v1
                invoke-virtual { v1 }, Landroid/app/PictureInPictureParams${'$'}Builder;->build()Landroid/app/PictureInPictureParams;
                move-result-object v1
                invoke-virtual { v0, v1 }, Landroid/app/Activity;->setPictureInPictureParams(Landroid/app/PictureInPictureParams;)V
                :skip_pip_on
                nop
            """.trimIndent(),
        )

        hideMethod.addInstructions(
            0,
            """
                iget-object v0, p0, $controllerType->${playerViewField.name}:$playerViewType
                if-eqz v0, :skip_pip_off
                iget-object v0, p0, $controllerType->${controllerActivityField.name}:Lorg/chromium/chrome/browser/ChromeTabbedActivity;
                if-eqz v0, :skip_pip_off
                new-instance v1, Landroid/app/PictureInPictureParams${'$'}Builder;
                invoke-direct { v1 }, Landroid/app/PictureInPictureParams${'$'}Builder;-><init>()V
                const/4 v2, 0x0
                invoke-virtual { v1, v2 }, Landroid/app/PictureInPictureParams${'$'}Builder;->setAutoEnterEnabled(Z)Landroid/app/PictureInPictureParams${'$'}Builder;
                move-result-object v1
                invoke-virtual { v1 }, Landroid/app/PictureInPictureParams${'$'}Builder;->build()Landroid/app/PictureInPictureParams;
                move-result-object v1
                invoke-virtual { v0, v1 }, Landroid/app/Activity;->setPictureInPictureParams(Landroid/app/PictureInPictureParams;)V
                :skip_pip_off
                nop
            """.trimIndent(),
        )
    }
}
