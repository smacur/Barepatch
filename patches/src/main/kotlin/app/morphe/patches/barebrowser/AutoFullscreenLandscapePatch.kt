package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableField.Companion.toMutable
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableField
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal object ChromeTabbedOnConfigChangedFingerprint : Fingerprint(
    definingClass = "Lorg/chromium/chrome/browser/ChromeTabbedActivity;",
    returnType = "V",
    parameters = listOf("Landroid/content/res/Configuration;"),
    strings = listOf("ChromeTabbedActivity.performOnConfigurationChanged"),
)

internal object BarePlayerBridgeOnResultFingerprint : Fingerprint(
    definingClass = "Lorg/chromium/chrome/browser/bare/player/BarePlayerBridge;",
    name = "onResult",
    returnType = "V",
    parameters = listOf("Lorg/chromium/base/Callback;", "Ljava/lang/String;"),
)

internal object AutoFsControllerResolveFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("D", "D", "D", "I"),
    strings = listOf(
        "const v=bp.v;if(!v)return null;const st=v.style;st.setProperty('transition','scale %dms ease-out, translate %dms ease-out','important');if(%f<=1.001&&Math.abs(%f)<0.5&&Math.abs(%f)<0.5){st.setProperty('scale','1','important');bp.move(st,0,0,1);}else{st.setProperty('scale','%f','important');bp.move(st,%f,%f,%f);}return true;",
    ),
)

internal object AutoFsPlayerViewResolveFingerprint : Fingerprint(
    returnType = "Ljava/lang/String;",
    parameters = listOf("D"),
    strings = listOf("%d:%02d:%02d", "%d:%02d"),
)

private fun hasExactParams(method: Method, vararg expected: String): Boolean {
    if (method.parameterTypes.size != expected.size) return false
    for (i in expected.indices) {
        if (method.parameterTypes[i].toString() != expected[i]) return false
    }
    return true
}

@Suppress("unused")
val autoFullscreenLandscapePatch = bytecodePatch(
    name = "Auto fullscreen on landscape",
    description = "Automatically enters fullscreen when rotating to landscape while a video is playing.",
    default = false,
) {
    execute {
        val activityClass = ChromeTabbedOnConfigChangedFingerprint.classDef
        val bridgeClass = BarePlayerBridgeOnResultFingerprint.classDef
        val bridgeType = bridgeClass.type

        val bridgeEvalAllMethod = bridgeClass.methods.firstOrNull { method ->
            (method.accessFlags and AccessFlags.STATIC.value) != 0 &&
                method.returnType == "V" &&
                hasExactParams(
                    method,
                    "Lorg/chromium/content_public/browser/WebContents;",
                    "Ljava/lang/String;",
                    "Lorg/chromium/base/Callback;",
                )
        } ?: error("AutoFs: nie znaleziono bridgeEvalAllMethod w $bridgeType")

        val bridgeEvalFrameMethod = bridgeClass.methods.firstOrNull { method ->
            (method.accessFlags and AccessFlags.STATIC.value) != 0 &&
                method.returnType == "V" &&
                hasExactParams(
                    method,
                    "Lorg/chromium/content_public/browser/WebContents;",
                    "I",
                    "Ljava/lang/String;",
                    "Z",
                    "Lorg/chromium/base/Callback;",
                )
        } ?: error("AutoFs: nie znaleziono bridgeEvalFrameMethod w $bridgeType")

        val controllerClass = AutoFsControllerResolveFingerprint.classDef
        val controllerType = controllerClass.type
        val transformMethod = AutoFsControllerResolveFingerprint.method

        val weakMapField = controllerClass.fields.firstOrNull {
            it.type == "Ljava/util/WeakHashMap;" &&
                (it.accessFlags and AccessFlags.STATIC.value) != 0
        } ?: error("AutoFs: nie znaleziono statycznego weakMapField w $controllerType")

        val playerViewType = AutoFsPlayerViewResolveFingerprint.classDef.type
        val playerViewField = controllerClass.fields.firstOrNull { it.type == playerViewType }
            ?: error("AutoFs: nie znaleziono playerViewField ($playerViewType) w $controllerType")

        val probeMethod = controllerClass.methods.firstOrNull { method ->
            (method.accessFlags and AccessFlags.STATIC.value) != 0 &&
                hasExactParams(method, "Ljava/lang/String;", "Z") &&
                method.returnType.startsWith("L") &&
                method.returnType != "Ljava/lang/String;"
        } ?: error("AutoFs: nie znaleziono probeMethod (String,Z) w $controllerType")
        val probeResultType = probeMethod.returnType

        var probeIntFieldName = "a"
        var probeJsonFieldName = "b"
        for (method in controllerClass.methods) {
            val insns = method.implementation?.instructions ?: continue
            for (insn in insns) {
                if (insn.opcode == Opcode.IGET || insn.opcode == Opcode.IGET_OBJECT) {
                    val ref = (insn as? ReferenceInstruction)?.reference as? FieldReference ?: continue
                    if (ref.definingClass == probeResultType) {
                        if (ref.type == "I") probeIntFieldName = ref.name
                        if (ref.type == "Lorg/json/JSONObject;") probeJsonFieldName = ref.name
                    }
                }
            }
        }

        var wrapJsRef: MethodReference? = null
        for (insn in transformMethod.instructions) {
            if (insn.opcode == Opcode.INVOKE_STATIC) {
                val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                if (ref.returnType == "Ljava/lang/String;" &&
                    ref.parameterTypes.size == 1 &&
                    ref.parameterTypes[0].toString() == "Ljava/lang/String;" &&
                    !ref.definingClass.startsWith("Ljava/") &&
                    !ref.definingClass.startsWith("Landroid/")
                ) {
                    wrapJsRef = ref
                    break
                }
            }
        }
        val resolvedWrapJsRef = wrapJsRef
            ?: error("AutoFs: nie znaleziono wrapJsRef w $controllerType->${transformMethod.name}")
        val scriptsType = resolvedWrapJsRef.definingClass

        var scriptsFsFieldName = "c"
        for (method in controllerClass.methods) {
            val insns = method.implementation?.instructions?.toList() ?: continue
            val regToScriptField = mutableMapOf<Int, String>()
            val regToInt = mutableMapOf<Int, Int>()
            for (insn in insns) {
                if (insn.opcode == Opcode.SGET_OBJECT) {
                    val ref = (insn as? ReferenceInstruction)?.reference as? FieldReference
                    val dest = (insn as? OneRegisterInstruction)?.registerA
                    if (dest != null) {
                        if (ref != null && ref.definingClass == scriptsType && ref.type == "Ljava/lang/String;") {
                            regToScriptField[dest] = ref.name
                        } else {
                            regToScriptField.remove(dest)
                        }
                        regToInt.remove(dest)
                    }
                } else if (insn is NarrowLiteralInstruction && insn is OneRegisterInstruction) {
                    regToInt[insn.registerA] = insn.narrowLiteral
                    regToScriptField.remove(insn.registerA)
                } else if (insn.opcode == Opcode.INVOKE_STATIC || insn.opcode == Opcode.INVOKE_STATIC_RANGE) {
                    val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference
                    if (ref != null &&
                        ref.definingClass == bridgeType &&
                        ref.name == bridgeEvalFrameMethod.name
                    ) {
                        val jsReg = when (insn) {
                            is FiveRegisterInstruction -> insn.registerE
                            is RegisterRangeInstruction -> insn.startRegister + 2
                            else -> -1
                        }
                        val gestureReg = when (insn) {
                            is FiveRegisterInstruction -> insn.registerF
                            is RegisterRangeInstruction -> insn.startRegister + 3
                            else -> -1
                        }
                        val foundField = regToScriptField[jsReg]
                        if (foundField != null && regToInt[gestureReg] == 1) {
                            scriptsFsFieldName = foundField
                        }
                    }
                } else if (insn.opcode.setsRegister() && insn is OneRegisterInstruction) {
                    regToScriptField.remove(insn.registerA)
                    regToInt.remove(insn.registerA)
                }
            }
        }

        var noopCallbackCtor: MethodReference? = null
        for (insn in transformMethod.instructions) {
            if (insn.opcode == Opcode.INVOKE_DIRECT) {
                val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                val paramCount = ref.parameterTypes.size
                val singleParam = if (paramCount == 1) ref.parameterTypes[0].toString() else ""
                if (ref.name == "<init>" &&
                    !ref.definingClass.startsWith("Ljava/") &&
                    !ref.definingClass.startsWith("Landroid/") &&
                    (paramCount == 0 || singleParam == "B" || singleParam == "I")
                ) {
                    noopCallbackCtor = ref
                    break
                }
            }
        }
        val resolvedCallbackCtor = noopCallbackCtor
            ?: error("AutoFs: nie znaleziono noopCallbackCtor w $controllerType->${transformMethod.name}")

        val noopCallbackType = resolvedCallbackCtor.definingClass
        val noopParamType = if (resolvedCallbackCtor.parameterTypes.size == 1) {
            resolvedCallbackCtor.parameterTypes[0].toString()
        } else {
            null
        }

        val createCallbackV4 = if (noopParamType != null) {
            """
                new-instance v4, $noopCallbackType
                const/4 v5, 0x0
                invoke-direct { v4, v5 }, $noopCallbackType-><init>($noopParamType)V
            """.trimIndent()
        } else {
            """
                new-instance v4, $noopCallbackType
                invoke-direct { v4 }, $noopCallbackType-><init>()V
            """.trimIndent()
        }

        val createCallbackV2 = if (noopParamType != null) {
            """
                new-instance v2, $noopCallbackType
                const/4 v3, 0x0
                invoke-direct { v2, v3 }, $noopCallbackType-><init>($noopParamType)V
            """.trimIndent()
        } else {
            """
                new-instance v2, $noopCallbackType
                invoke-direct { v2 }, $noopCallbackType-><init>()V
            """.trimIndent()
        }

        val allowedTabReceivers = setOfNotNull(activityClass.type, activityClass.superclass)
        val tabGetterCounts = mutableMapOf<MethodReference, Int>()
        for (method in activityClass.methods) {
            val insns = method.implementation?.instructions ?: continue
            for (insn in insns) {
                if (insn.opcode == Opcode.INVOKE_VIRTUAL || insn.opcode == Opcode.INVOKE_VIRTUAL_RANGE) {
                    val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                    if (ref.definingClass in allowedTabReceivers &&
                        ref.parameterTypes.isEmpty() &&
                        ref.returnType == "Lorg/chromium/chrome/browser/tab/Tab;"
                    ) {
                        tabGetterCounts[ref] = (tabGetterCounts[ref] ?: 0) + 1
                    }
                }
            }
        }
        val getActivityTabRef = tabGetterCounts.maxByOrNull { it.value }?.key
            ?: error("AutoFs: nie znaleziono getActivityTab() w ${activityClass.type}")

        val probePlayingJs =
            "const vids=bp.all(document,[]);" +
                "let best=null,score=-1;" +
                "for(const v of vids){" +
                "if(v.paused||v.ended)continue;" +
                "const s=bp.area(v)+1;" +
                "if(s>score){score=s;best=v;}" +
                "}" +
                "if(!best)return null;" +
                "bp.v=best;" +
                "const i=bp.info(best);" +
                "i.k='video';i.playing=true;i.a=score;" +
                "return i;"

        bridgeClass.fields.add(
            ImmutableField(
                bridgeType,
                "autoFsCb",
                "Lorg/chromium/base/Callback;",
                AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
                null,
                null,
                null,
            ).toMutable(),
        )
        bridgeClass.fields.add(
            ImmutableField(
                bridgeType,
                "autoFsWc",
                "Lorg/chromium/content_public/browser/WebContents;",
                AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
                null,
                null,
                null,
            ).toMutable(),
        )

        val callbackHelperMethod = ImmutableMethod(
            bridgeType,
            "onAutoFsResult",
            listOf(
                ImmutableMethodParameter("Lorg/chromium/base/Callback;", null, "cb"),
                ImmutableMethodParameter("Ljava/lang/String;", null, "res"),
            ),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(8, emptyList(), null, null),
        ).toMutable()

        callbackHelperMethod.addInstructions(
            0,
            """
                sget-object v0, $bridgeType->autoFsCb:Lorg/chromium/base/Callback;
                if-eqz v0, :end_cb
                if-ne p0, v0, :end_cb
                const/4 v1, 0x0
                sput-object v1, $bridgeType->autoFsCb:Lorg/chromium/base/Callback;
                sget-object v0, $bridgeType->autoFsWc:Lorg/chromium/content_public/browser/WebContents;
                sput-object v1, $bridgeType->autoFsWc:Lorg/chromium/content_public/browser/WebContents;
                if-eqz v0, :end_cb
                invoke-interface { v0 }, Lorg/chromium/content_public/browser/WebContents;->isDestroyed()Z
                move-result v1
                if-nez v1, :end_cb
                if-eqz p1, :end_cb
                const/4 v1, 0x1
                invoke-static { p1, v1 }, $controllerType->${probeMethod.name}(Ljava/lang/String;Z)$probeResultType
                move-result-object v1
                if-eqz v1, :end_cb
                iget-object v2, v1, $probeResultType->$probeJsonFieldName:Lorg/json/JSONObject;
                if-eqz v2, :end_cb
                const-string v3, "playing"
                invoke-virtual { v2, v3 }, Lorg/json/JSONObject;->optBoolean(Ljava/lang/String;)Z
                move-result v2
                if-eqz v2, :end_cb
                iget v1, v1, $probeResultType->$probeIntFieldName:I
                sget-object v2, $scriptsType->$scriptsFsFieldName:Ljava/lang/String;
                const/4 v3, 0x1
                $createCallbackV4
                invoke-static { v0, v1, v2, v3, v4 }, $bridgeType->${bridgeEvalFrameMethod.name}(Lorg/chromium/content_public/browser/WebContents;ILjava/lang/String;ZLorg/chromium/base/Callback;)V
                :end_cb
                return-void
            """.trimIndent(),
        )

        bridgeClass.methods.add(callbackHelperMethod)

        BarePlayerBridgeOnResultFingerprint.method.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p1 }, $bridgeType->onAutoFsResult(Lorg/chromium/base/Callback;Ljava/lang/String;)V
            """.trimIndent(),
        )

        val helperMethod = ImmutableMethod(
            activityClass.type,
            "autoFullscreenOnLandscape",
            listOf(ImmutableMethodParameter("Landroid/content/res/Configuration;", null, "config")),
            "V",
            AccessFlags.PRIVATE.value,
            null,
            null,
            ImmutableMethodImplementation(8, emptyList(), null, null),
        ).toMutable()

        helperMethod.addInstructions(
            0,
            """
                if-eqz p1, :end_auto_fs
                iget v0, p1, Landroid/content/res/Configuration;->orientation:I
                const/4 v1, 0x2
                if-ne v0, v1, :end_auto_fs
                invoke-virtual { p0 }, Landroid/app/Activity;->isInPictureInPictureMode()Z
                move-result v0
                if-nez v0, :end_auto_fs
                invoke-virtual { p0 }, Landroid/app/Activity;->isInMultiWindowMode()Z
                move-result v0
                if-nez v0, :end_auto_fs
                sget-object v0, $controllerType->${weakMapField.name}:Ljava/util/WeakHashMap;
                invoke-virtual { v0, p0 }, Ljava/util/WeakHashMap;->get(Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v0
                check-cast v0, $controllerType
                if-eqz v0, :check_tab
                iget-object v0, v0, $controllerType->${playerViewField.name}:$playerViewType
                if-nez v0, :end_auto_fs
                :check_tab
                invoke-virtual { p0 }, ${getActivityTabRef.definingClass}->${getActivityTabRef.name}()Lorg/chromium/chrome/browser/tab/Tab;
                move-result-object v0
                if-eqz v0, :end_auto_fs
                invoke-interface { v0 }, Lorg/chromium/chrome/browser/tab/Tab;->isDestroyed()Z
                move-result v1
                if-nez v1, :end_auto_fs
                invoke-interface { v0 }, Lorg/chromium/chrome/browser/tab/Tab;->getWebContents()Lorg/chromium/content_public/browser/WebContents;
                move-result-object v1
                if-eqz v1, :end_auto_fs
                invoke-interface { v1 }, Lorg/chromium/content_public/browser/WebContents;->isDestroyed()Z
                move-result v0
                if-nez v0, :end_auto_fs
                $createCallbackV2
                sput-object v2, $bridgeType->autoFsCb:Lorg/chromium/base/Callback;
                sput-object v1, $bridgeType->autoFsWc:Lorg/chromium/content_public/browser/WebContents;
                const-string v3, "$probePlayingJs"
                invoke-static { v3 }, $scriptsType->${resolvedWrapJsRef.name}(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v3
                invoke-static { v1, v3, v2 }, $bridgeType->${bridgeEvalAllMethod.name}(Lorg/chromium/content_public/browser/WebContents;Ljava/lang/String;Lorg/chromium/base/Callback;)V
                :end_auto_fs
                return-void
            """.trimIndent(),
        )

        activityClass.methods.add(helperMethod)

        ChromeTabbedOnConfigChangedFingerprint.method.addInstructions(
            0,
            """
                invoke-direct/range { p0 .. p1 }, ${activityClass.type}->autoFullscreenOnLandscape(Landroid/content/res/Configuration;)V
            """.trimIndent(),
        )
    }
}
