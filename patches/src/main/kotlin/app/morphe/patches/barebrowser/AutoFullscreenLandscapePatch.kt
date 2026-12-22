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

        // Preferujemy pole ze skryptem używane w metodzie obsługującej probeResultType (odpowiednik Le81->c)
        var scriptsFsFieldName: String? = null
        var fallbackFsFieldName: String? = null
        for (method in controllerClass.methods) {
            val insns = method.implementation?.instructions?.toList() ?: continue
            val usesProbeResult = insns.any { insn ->
                val ref = (insn as? ReferenceInstruction)?.reference
                when (ref) {
                    is FieldReference -> ref.definingClass == probeResultType
                    is MethodReference -> ref.returnType == probeResultType ||
                        ref.parameterTypes.any { it.toString() == probeResultType }
                    else -> false
                }
            }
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
                            if (usesProbeResult) {
                                scriptsFsFieldName = foundField
                            } else if (fallbackFsFieldName == null) {
                                fallbackFsFieldName = foundField
                            }
                        }
                    }
                } else if (insn.opcode.setsRegister() && insn is OneRegisterInstruction) {
                    regToScriptField.remove(insn.registerA)
                    regToInt.remove(insn.registerA)
                }
            }
        }
        val resolvedFsFieldName = scriptsFsFieldName ?: fallbackFsFieldName ?: "c"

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
            "if(document.fullscreenElement||document.webkitFullscreenElement)return null;" +
                "const seen=new Set(),all=[];" +
                "const add=v=>{if(v&&v.tagName==='VIDEO'&&!seen.has(v)){seen.add(v);all.push(v);}};" +
                "try{for(const v of bp.all(document,[]))add(v);}catch(e){}" +
                "const walk=r=>{" +
                "if(!r)return;" +
                "try{for(const v of r.querySelectorAll('video'))add(v);}catch(e){}" +
                "try{for(const el of r.querySelectorAll('*')){" +
                "if(el.shadowRoot)walk(el.shadowRoot);" +
                "}}catch(e){}" +
                "};" +
                "walk(document);" +
                "let best=null,score=-1;" +
                "for(const v of all){" +
                "if(v.paused||v.ended)continue;" +
                "let st=null;try{st=window.getComputedStyle(v);}catch(e){}" +
                "if(st&&(st.display==='none'||st.visibility==='hidden'||parseFloat(st.opacity)===0))continue;" +
                "const r=v.getBoundingClientRect();" +
                "const vw=window.innerWidth||1,vh=window.innerHeight||1;" +
                "const visArea=Math.max(0,Math.min(r.right,vw)-Math.max(r.left,0))*Math.max(0,Math.min(r.bottom,vh)-Math.max(r.top,0));" +
                "const rawArea=(r.width*r.height)||((v.videoWidth||0)*(v.videoHeight||0))||0;" +
                "let bpArea=0;try{const x=bp.area(v);if(Number.isFinite(x))bpArea=x;}catch(e){}" +
                "let s=Math.min(Math.max(visArea,bpArea,rawArea*0.01),5e6)+1;" +
                "if(v.readyState>=2)s+=

        
