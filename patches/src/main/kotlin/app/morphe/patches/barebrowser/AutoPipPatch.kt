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
    parameters = listOf("Ljava/lang/String;", "Z"),
    strings = listOf("video", "playing", "cov"),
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

        // Jedyna metoda (Z)Z w kontrolerze PiP (dawne b(Z)Z)
        val shouldAttemptMethod = pipClass.methods.first {
            it.returnType == "Z" &&
                it.parameterTypes.size == 1 &&
                it.parameterTypes[0].toString() == "Z"
        }

        // Jedyne pole obiektowe czytane w metodzie aktualizującej PiP (dawne d:Lty2;)
        val pipActivityField = pipUpdateMethod.instructions.firstNotNullOf { insn ->
            if (insn.opcode == Opcode.IGET_OBJECT) {
                val ref = (insn as ReferenceInstruction).reference as? FieldReference
                if (ref != null && ref.definingClass == pipClass.type) ref else null
            } else {
                null
            }
        }

        val controllerClass = AutoPipControllerResolveFingerprint.classDef
        val controllerType = controllerClass.type
        val weakMapField = controllerClass.fields.first { it.type == "Ljava/util/WeakHashMap;" }
        val controllerActivityField = controllerClass.fields.first {
            it.type == "Lorg/chromium/chrome/browser/ChromeTabbedActivity;"
        }

        val playerViewClass = AutoPipPlayerViewResolveFingerprint.classDef
        val playerViewType = playerViewClass.type
        val playerViewField = controllerClass.fields.first { it.type == playerViewType }
        val playerViewActivityField = playerViewClass.fields.first {
            it.type == "Lorg/chromium/chrome/browser/ChromeTabbedActivity;"
        }

        // Metoda gotowości widoku (dawne Lkd1;->k()V) — jedyna ()V z animacją 340 ms (0x154)
        val playerReadyMethod = playerViewClass.methods.first { method ->
            method.returnType == "V" &&
                method.parameterTypes.isEmpty() &&
                method.implementation?.instructions?.any { insn ->
                    (insn is WideLiteralInstruction && insn.wideLiteral == 0x154L) ||
                        (insn is NarrowLiteralInstruction && insn.narrowLiteral == 0x154)
                } == true
        }

        // Metoda chowania odtwarzacza (dawne Lqc1;->l()V) — jedyna ()V czyszcząca Handlera
        val hideMethod = controllerClass.methods.first { method ->
            method.returnType == "V" &&
                method.parameterTypes.isEmpty() &&
                method.implementation?.instructions?.any { insn ->
                    insn.opcode == Opcode.INVOKE_VIRTUAL &&
                        ((insn as? ReferenceInstruction)?.reference as? MethodReference)?.name == "removeCallbacksAndMessages"
                } == true
        }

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
