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
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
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
                "if(el.tagName==='IFRAME'){try{if(el.contentDocument)walk(el.contentDocument);}catch(e){}}" +
                "}}catch(e){}" +
                "};" +
                "walk(document);" +
                "let best=null,score=-1;" +
                "for(const v of all){" +
                "if(v.paused||v.ended)continue;" +
                "const doc=v.ownerDocument||document;" +
                "if(doc.fullscreenElement||doc.webkitFullscreenElement)return null;" +
                "const win=doc.defaultView||window;" +
                "let st=null;try{st=win.getComputedStyle(v);}catch(e){}" +
                "if(st&&(st.display==='none'||st.visibility==='hidden'||parseFloat(st.opacity)===0))continue;" +
                "const r=v.getBoundingClientRect();" +
                "const vw=win.innerWidth||1,vh=win.innerHeight||1;" +
                "const visArea=Math.max(0,Math.min(r.right,vw)-Math.max(r.left,0))*Math.max(0,Math.min(r.bottom,vh)-Math.max(r.top,0));" +
                "const rawArea=(r.width*r.height)||((v.videoWidth||0)*(v.videoHeight||0))||0;" +
                "let bpArea=0;try{const x=bp.area(v);if(Number.isFinite(x))bpArea=x;}catch(e){}" +
                "let s=Math.min(Math.max(visArea,bpArea,rawArea*0.01),5e6)+1;" +
                "if(v.readyState>=2)s+=1e6;" +
                "if(!v.muted&&v.volume>0)s+=1e7;" +
                "if(s>score){score=s;best=v;}" +
                "}" +
                "if(!best)return null;" +
                "bp.v=best;" +
                "let i=null;try{i=bp.info(best);}catch(e){}" +
                "if(!i||typeof i!=='object')i={};" +
                "i.k='video';i.playing=true;i.a=Math.round(score);" +
                "return i;"

        val enterFsJs =
            "let v=bp.v;" +
                "if(!v||!v.isConnected||v.paused||v.ended){" +
                "const seen=new Set(),all=[];" +
                "const add=x=>{if(x&&x.tagName==='VIDEO'&&!seen.has(x)){seen.add(x);all.push(x);}};" +
                "try{for(const x of bp.all(document,[]))add(x);}catch(e){}" +
                "const walk=r=>{" +
                "if(!r)return;" +
                "try{for(const x of r.querySelectorAll('video'))add(x);}catch(e){}" +
                "try{for(const el of r.querySelectorAll('*')){" +
                "if(el.shadowRoot)walk(el.shadowRoot);" +
                "if(el.tagName==='IFRAME'){try{if(el.contentDocument)walk(el.contentDocument);}catch(e){}}" +
                "}}catch(e){}" +
                "};" +
                "walk(document);" +
                "let best=null,score=-1;" +
                "for(const x of all){" +
                "if(x.paused||x.ended)continue;" +
                "let s=1;try{const a=bp.area(x);if(Number.isFinite(a))s+=Math.min(a,5e6);}catch(e){}" +
                "if(x.readyState>=2)s+=1e6;" +
                "if(!x.muted&&x.volume>0)s+=1e7;" +
                "if(s>score){score=s;best=x;}" +
                "}" +
                "v=best;" +
                "}" +
                "if(!v)return null;" +
                "bp.v=v;" +
                "const doc=v.ownerDocument||document;" +
                "const win=doc.defaultView||window;" +
                "try{" +
                "if(!win.__bareKeepFs){" +
                "win.__bareKeepFs=true;" +
                "const isPort=()=>{const t=win.screen&&win.screen.orientation&&win.screen.orientation.type;if(t)return t.indexOf('portrait')===0;return (win.innerHeight||0)>(win.innerWidth||0);};" +
                "let lastLand=true,blockUntil=0,lastTap=0;" +
                "win.__bareSetLand=()=>{lastLand=true;};" +
                "const markTap=e=>{if(e&&e.isTrusted)lastTap=Date.now();};" +
                "win.addEventListener('pointerdown',markTap,true);" +
                "win.addEventListener('touchstart',markTap,true);" +
                "win.addEventListener('click',markTap,true);" +
                "const onOrient=()=>{" +
                "const p=isPort();" +
                "if(lastLand&&p&&(doc.fullscreenElement||doc.webkitFullscreenElement))blockUntil=Date.now()+2000;" +
                "lastLand=!p;" +
                "};" +
                "win.addEventListener('resize',onOrient,true);" +
                "win.addEventListener('orientationchange',onOrient,true);" +
                "try{if(win.screen&&win.screen.orientation)win.screen.orientation.addEventListener('change',onOrient,true);}catch(e){}" +
                "const wrapExit=orig=>typeof orig!=='function'?orig:function(){" +
                "const now=Date.now();" +
                "if(lastLand&&isPort()){blockUntil=now+2000;lastLand=false;}" +
                "if(now<blockUntil&&(now-lastTap>600))return Promise.resolve();" +
                "return orig.apply(this,arguments);" +
                "};" +
                "const P=win.Document&&win.Document.prototype;" +
                "if(P){" +
                "if(P.exitFullscreen)P.exitFullscreen=wrapExit(P.exitFullscreen);" +
                "if(P.webkitExitFullscreen)P.webkitExitFullscreen=wrapExit(P.webkitExitFullscreen);" +
                "}" +
                "const VP=win.HTMLVideoElement&&win.HTMLVideoElement.prototype;" +
                "if(VP&&VP.webkitExitFullscreen)VP.webkitExitFullscreen=wrapExit(VP.webkitExitFullscreen);" +
                "}else if(win.__bareSetLand){win.__bareSetLand();}" +
                "}catch(e){}" +
                "if(doc.fullscreenElement||doc.webkitFullscreenElement)return true;" +
                "const tryEl=el=>{" +
                "if(!el)return Promise.reject();" +
                "const fn=el.requestFullscreen||el.webkitRequestFullscreen;" +
                "if(!fn)return Promise.reject();" +
                "try{const p=fn.call(el);return p&&typeof p.then==='function'?p:Promise.resolve();}catch(e){return Promise.reject(e);}" +
                "};" +
                "const fallback=()=>{" +
                "try{if(typeof v.webkitEnterFullscreen==='function'){v.webkitEnterFullscreen();return;}}catch(e){}" +
                "const c=(v.closest&&v.closest('#movie_player,.html5-video-player,.video-js,.jwplayer,.plyr,[class*=player],[id*=player]'))||v.parentElement;" +
                "if(c&&c!==v)tryEl(c).catch(()=>{});" +
                "};" +
                "tryEl(v).catch(fallback);" +
                "return true;"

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
        bridgeClass.fields.add(
            ImmutableField(
                bridgeType,
                "autoFsTriggeredInLandscape",
                "Z",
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
                if-nez v1, :have_probe
                const/4 v1, 0x0
                invoke-static { p1, v1 }, $controllerType->${probeMethod.name}(Ljava/lang/String;Z)$probeResultType
                move-result-object v1
                if-eqz v1, :end_cb
                :have_probe
                iget-object v2, v1, $probeResultType->$probeJsonFieldName:Lorg/json/JSONObject;
                if-eqz v2, :end_cb
                const-string v3, "playing"
                invoke-virtual { v2, v3 }, Lorg/json/JSONObject;->optBoolean(Ljava/lang/String;)Z
                move-result v2
                if-eqz v2, :end_cb
                const/4 v5, 0x1
                sput-boolean v5, $bridgeType->autoFsTriggeredInLandscape:Z
                iget v1, v1, $probeResultType->$probeIntFieldName:I
                const-string v2, "$enterFsJs"
                invoke-static { v2 }, $scriptsType->${resolvedWrapJsRef.name}(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v2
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
            emptyList(),
            "V",
            AccessFlags.PRIVATE.value,
            null,
            null,
            ImmutableMethodImplementation(8, emptyList(), null, null),
        ).toMutable()

        helperMethod.addInstructions(
            0,
            """
                invoke-virtual { p0 }, Landroid/content/Context;->getResources()Landroid/content/res/Resources;
                move-result-object v0
                if-eqz v0, :end_auto_fs
                invoke-virtual { v0 }, Landroid/content/res/Resources;->getConfiguration()Landroid/content/res/Configuration;
                move-result-object v0
                if-eqz v0, :end_auto_fs
                iget v0, v0, Landroid/content/res/Configuration;->orientation:I
                const/4 v1, 0x2
                if-eq v0, v1, :is_landscape
                const/4 v0, 0x0
                sput-boolean v0, $bridgeType->autoFsTriggeredInLandscape:Z
                goto :end_auto_fs
                :is_landscape
                sget-boolean v0, $bridgeType->autoFsTriggeredInLandscape:Z
                if-nez v0, :end_auto_fs
                invoke-virtual { p0 }, Landroid/app/Activity;->isInPictureInPictureMode()Z
                move-result v0
                if-nez v0, :end_auto_fs
                invoke-virtual { p0 }, Landroid/app/Activity;->isInMultiWindowMode()Z
                move-result v0
                if-nez v0, :end_auto_fs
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

        val configMethod = ChromeTabbedOnConfigChangedFingerprint.method
        val configImpl = configMethod.implementation
            ?: error("AutoFs: brak implementacji w ${activityClass.type}->${configMethod.name}")
        val p0Reg = configImpl.registerCount - 2
        val p0Written = configImpl.instructions.any { insn ->
            insn.opcode.setsRegister() && insn is OneRegisterInstruction && insn.registerA == p0Reg
        }
        val returnIndices = configMethod.instructions
            .withIndex()
            .filter { it.value.opcode == Opcode.RETURN_VOID }
            .map { it.index }
            .asReversed()

        if (!p0Written && returnIndices.isNotEmpty()) {
            for (index in returnIndices) {
                configMethod.addInstructions(
                    index,
                    """
                        invoke-direct/range { p0 .. p0 }, ${activityClass.type}->autoFullscreenOnLandscape()V
                    """.trimIndent(),
                )
            }
        } else {
            configMethod.addInstructions(
                0,
                """
                    invoke-direct/range { p0 .. p0 }, ${activityClass.type}->autoFullscreenOnLandscape()V
                """.trimIndent(),
            )
        }
    }
}
