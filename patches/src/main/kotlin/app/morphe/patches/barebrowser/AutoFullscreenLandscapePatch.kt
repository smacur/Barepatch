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
    description = "Automatically enters fullscreen when rotating to landscape while a video is playing and keeps fullscreen across rotations.",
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
        val playerViewType = AutoFsPlayerViewResolveFingerprint.classDef.type

        val controllerMapField = controllerClass.fields.firstOrNull { field ->
            (field.accessFlags and AccessFlags.STATIC.value) != 0 &&
                field.type == "Ljava/util/WeakHashMap;"
        } ?: error("AutoFs: nie znaleziono mapy instancji WeakHashMap w $controllerType")

        val overlayField = controllerClass.fields.firstOrNull { field ->
            (field.accessFlags and AccessFlags.STATIC.value) == 0 &&
                field.type == playerViewType
        } ?: error("AutoFs: nie znaleziono pola nakładki $playerViewType w $controllerType")

        val webContentsField = controllerClass.fields.firstOrNull { field ->
            (field.accessFlags and AccessFlags.STATIC.value) == 0 &&
                field.type == "Lorg/chromium/content_public/browser/WebContents;"
        } ?: error("AutoFs: nie znaleziono pola WebContents w $controllerType")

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
        var frameIdFieldName: String? = null
        var noopCallbackCtor: MethodReference? = null
        for (insn in transformMethod.instructions) {
            when (insn.opcode) {
                Opcode.INVOKE_STATIC -> {
                    val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                    if (ref.returnType == "Ljava/lang/String;" &&
                        ref.parameterTypes.size == 1 &&
                        ref.parameterTypes[0].toString() == "Ljava/lang/String;" &&
                        !ref.definingClass.startsWith("Ljava/") &&
                        !ref.definingClass.startsWith("Landroid/")
                    ) {
                        wrapJsRef = ref
                    }
                }
                Opcode.IGET -> {
                    val ref = (insn as? ReferenceInstruction)?.reference as? FieldReference ?: continue
                    if (ref.definingClass == controllerType && ref.type == "I") {
                        frameIdFieldName = ref.name
                    }
                }
                Opcode.INVOKE_DIRECT -> {
                    val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                    val paramCount = ref.parameterTypes.size
                    val singleParam = if (paramCount == 1) ref.parameterTypes[0].toString() else ""
                    if (ref.name == "<init>" &&
                        !ref.definingClass.startsWith("Ljava/") &&
                        !ref.definingClass.startsWith("Landroid/") &&
                        (paramCount == 0 || singleParam == "B" || singleParam == "I")
                    ) {
                        noopCallbackCtor = ref
                    }
                }
                else -> Unit
            }
        }

        val resolvedWrapJsRef = wrapJsRef
            ?: error("AutoFs: nie znaleziono wrapJsRef w $controllerType->${transformMethod.name}")
        val scriptsType = resolvedWrapJsRef.definingClass
        val resolvedFrameId = frameIdFieldName
            ?: controllerClass.fields.firstOrNull {
                (it.accessFlags and AccessFlags.STATIC.value) == 0 && it.type == "I"
            }?.name
            ?: error("AutoFs: nie znaleziono pola frameId (I) w $controllerType")
        val resolvedCallbackCtor = noopCallbackCtor
            ?: error("AutoFs: nie znaleziono noopCallbackCtor w $controllerType->${transformMethod.name}")

        val closeOverlayMethod = controllerClass.methods.firstOrNull { method ->
            (method.accessFlags and AccessFlags.STATIC.value) == 0 &&
                method.returnType == "V" &&
                method.parameterTypes.isEmpty() &&
                method.implementation?.instructions?.any { insn ->
                    (insn.opcode == Opcode.INVOKE_VIRTUAL || insn.opcode == Opcode.INVOKE_VIRTUAL_RANGE) &&
                        ((insn as? ReferenceInstruction)?.reference as? MethodReference)?.let { ref ->
                            ref.definingClass == "Landroid/os/Handler;" &&
                                ref.name == "removeCallbacksAndMessages"
                        } == true
                } == true
        } ?: error("AutoFs: nie znaleziono closeOverlayMethod (k) w $controllerType")

        val userExitMethod = controllerClass.methods.firstOrNull { method ->
            (method.accessFlags and AccessFlags.STATIC.value) == 0 &&
                method.returnType == "V" &&
                method.parameterTypes.isEmpty() &&
                method.implementation?.instructions?.let { insns ->
                    val callsIsDestroyed = insns.any { insn ->
                        (insn.opcode == Opcode.INVOKE_INTERFACE || insn.opcode == Opcode.INVOKE_INTERFACE_RANGE) &&
                            ((insn as? ReferenceInstruction)?.reference as? MethodReference)?.let { ref ->
                                ref.definingClass == "Lorg/chromium/content_public/browser/WebContents;" &&
                                    ref.name == "isDestroyed"
                            } == true
                    }
                    val callsBridge = insns.any { insn ->
                        (insn.opcode == Opcode.INVOKE_STATIC || insn.opcode == Opcode.INVOKE_STATIC_RANGE) &&
                            ((insn as? ReferenceInstruction)?.reference as? MethodReference)?.definingClass == bridgeType
                    }
                    callsIsDestroyed && !callsBridge
                } == true
        } ?: error("AutoFs: nie znaleziono userExitMethod (c) w $controllerType")

        val enterFsMethod = controllerClass.methods.firstOrNull { method ->
            (method.accessFlags and AccessFlags.STATIC.value) == 0 &&
                method.returnType == "V" &&
                hasExactParams(
                    method,
                    "Lorg/chromium/chrome/browser/tab/Tab;",
                    "Lorg/chromium/chrome/browser/fullscreen/FullscreenOptions;",
                )
        } ?: error("AutoFs: nie znaleziono enterFsMethod (e) w $controllerType")

        var runnableCtor: MethodReference? = null
        for (insn in enterFsMethod.instructions) {
            if (insn.opcode == Opcode.INVOKE_DIRECT) {
                val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                if (ref.name == "<init>" &&
                    ref.parameterTypes.size == 1 &&
                    (ref.parameterTypes[0].toString() == "B" || ref.parameterTypes[0].toString() == "I") &&
                    !ref.definingClass.startsWith("Ljava/") &&
                    !ref.definingClass.startsWith("Landroid/")
                ) {
                    runnableCtor = ref
                    break
                }
            }
        }
        val resolvedRunnableCtor = runnableCtor
            ?: error("AutoFs: nie znaleziono runnableCtor (q71) w $controllerType->${enterFsMethod.name}")
        val runnableType = resolvedRunnableCtor.definingClass
        val runnableCtorParam = resolvedRunnableCtor.parameterTypes[0].toString()

        val runnableFingerprint = object : Fingerprint(
            definingClass = runnableType,
            name = "run",
            returnType = "V",
            parameters = emptyList(),
        ) {}
        val runnableClass = runnableFingerprint.classDef
        val runnableRunMethod = runnableFingerprint.method
        val runnableKindField = runnableClass.fields.firstOrNull { field ->
            (field.accessFlags and AccessFlags.STATIC.value) == 0 &&
                field.type == runnableCtorParam
        } ?: error("AutoFs: nie znaleziono pola selektora ($runnableCtorParam) w $runnableType")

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

        val probePlayingJs = """
            if(document.fullscreenElement||document.webkitFullscreenElement)return null;
            const seen=new Set(),all=[];
            const add=v=>{if(v&&v.tagName==='VIDEO'&&!seen.has(v)){seen.add(v);all.push(v);}};
            try{for(const v of bp.all(document,[]))add(v);}catch(e){}
            const walk=r=>{
            if(!r)return;
            try{for(const v of r.querySelectorAll('video'))add(v);}catch(e){}
            try{for(const el of r.querySelectorAll('*')){
            if(el.shadowRoot)walk(el.shadowRoot);
            if(el.tagName==='IFRAME'){try{if(el.contentDocument)walk(el.contentDocument);}catch(e){}}
            }}catch(e){}
            };
            walk(document);
            let best=null,score=-1;
            for(const v of all){
            if(v.paused||v.ended)continue;
            const doc=v.ownerDocument||document;
            if(doc.fullscreenElement||doc.webkitFullscreenElement)return null;
            const win=doc.defaultView||window;
            let st=null;try{st=win.getComputedStyle(v);}catch(e){}
            if(st&&(st.display==='none'||st.visibility==='hidden'))continue;
            const r=v.getBoundingClientRect();
            const vw=win.innerWidth||1,vh=win.innerHeight||1;
            const visArea=Math.max(0,Math.min(r.right,vw)-Math.max(r.left,0))*Math.max(0,Math.min(r.bottom,vh)-Math.max(r.top,0));
            const rawArea=(r.width*r.height)||((v.videoWidth||0)*(v.videoHeight||0))||0;
            let bpArea=0;try{const x=bp.area(v);if(Number.isFinite(x))bpArea=x;}catch(e){}
            let s=Math.min(Math.max(visArea,bpArea,rawArea*0.01),5e6)+1;
            if(visArea>100)s+=5e6;
            if(v.readyState>=2)s+=1e6;
            if(!v.muted&&v.volume>0)s+=1e7;
            if(s>score){score=s;best=v;}
            }
            if(!best)return null;
            bp.v=best;bp.lastV=best;
            let i=null;try{i=bp.info(best);}catch(e){}
            if(!i||typeof i!=='object')i={};
            i.k='video';i.playing=true;i.a=Math.round(score);
            return i;
        """.lines().joinToString("") { it.trim() }

        val enterFsJs = """
            let v=bp.v;
            if(!v||!v.isConnected||v.paused||v.ended){
            const seen=new Set(),all=[];
            const add=x=>{if(x&&x.tagName==='VIDEO'&&!seen.has(x)){seen.add(x);all.push(x);}};
            try{for(const x of bp.all(document,[]))add(x);}catch(e){}
            const walk=r=>{
            if(!r)return;
            try{for(const x of r.querySelectorAll('video'))add(x);}catch(e){}
            try{for(const el of r.querySelectorAll('*')){
            if(el.shadowRoot)walk(el.shadowRoot);
            if(el.tagName==='IFRAME'){try{if(el.contentDocument)walk(el.contentDocument);}catch(e){}}
            }}catch(e){}
            };
            walk(document);
            let best=null,score=-1;
            for(const x of all){
            if(x.paused||x.ended)continue;
            const r=x.getBoundingClientRect();
            const vis=Math.max(0,Math.min(r.right,window.innerWidth||1)-Math.max(r.left,0))*Math.max(0,Math.min(r.bottom,window.innerHeight||1)-Math.max(r.top,0));
            let s=Math.min(vis,5e6)+1;
            if(vis>100)s+=5e6;
            if(x.readyState>=2)s+=1e6;
            if(!x.muted&&x.volume>0)s+=1e7;
            if(s>score){score=s;best=x;}
            }
            v=best;
            }
            if(!v)return null;
            bp.v=v;bp.lastV=v;
            const doc=v.ownerDocument||document;
            if(doc.fullscreenElement||doc.webkitFullscreenElement)return true;
            try{bp.hideControls(v);}catch(e){}
            const tryEl=el=>{
            if(!el)return Promise.reject();
            const fn=el.requestFullscreen||el.webkitRequestFullscreen;
            if(!fn)return Promise.reject();
            try{const p=fn.call(el,{navigationUI:'hide'});return p&&typeof p.then==='function'?p:Promise.resolve();}
            catch(e){try{const p2=fn.call(el);return p2&&typeof p2.then==='function'?p2:Promise.resolve();}catch(e2){return Promise.reject(e2);}}
            };
            const tryBtn=()=>{
            try{
            const box=v.closest&&v.closest('.video-js,#movie_player,.html5-video-player,.jwplayer,.plyr');
            const btn=box&&box.querySelector('.vjs-fullscreen-control,.ytp-fullscreen-button,[aria-label*=Fullscreen],[aria-label*=fullscreen]');
            if(btn)btn.click();
            }catch(e){}
            };
            const fallback=()=>{
            try{if(typeof v.webkitEnterFullscreen==='function'){v.webkitEnterFullscreen();return;}}catch(e){}
            const c=(v.closest&&v.closest('.video-js,#movie_player,.html5-video-player,.jwplayer,.plyr,[class*=player],[id*=player]'))||v.parentElement;
            if(c&&c!==v)tryEl(c).catch(tryBtn);else tryBtn();
            };
            tryEl(v).catch(fallback);
            return true;
        """.lines().joinToString("") { it.trim() }

        val reenterFsJs = """
            let v=bp.v;
            if(!v||!v.isConnected)v=bp.lastV;
            if(!v||!v.isConnected){try{v=bp.pick(document);}catch(e){}}
            if(!v||!v.isConnected){
            const seen=new Set(),all=[];
            const add=x=>{if(x&&x.tagName==='VIDEO'&&!seen.has(x)){seen.add(x);all.push(x);}};
            try{for(const x of bp.all(document,[]))add(x);}catch(e){}
            try{for(const x of document.querySelectorAll('video'))add(x);}catch(e){}
            let best=null,score=-1;
            for(const x of all){
            const r=x.getBoundingClientRect();
            let s=(r.width*r.height)||((x.videoWidth||0)*(x.videoHeight||0))||1;
            if(!x.paused&&!x.ended)s+=1e9;
            if(x.readyState>=2)s+=1e8;
            if(!x.muted&&x.volume>0)s+=1e7;
            if(s>score){score=s;best=x;}
            }
            v=best;
            }
            if(!v||!v.isConnected)return 'gone';
            bp.v=v;bp.lastV=v;
            const doc=v.ownerDocument||document;
            if(bp.isFs(v)||doc.fullscreenElement||doc.webkitFullscreenElement)return 'already';
            try{bp.hideControls(v);}catch(e){}
            const fn=v.requestFullscreen||v.webkitRequestFullscreen;
            if(fn){
            try{const p=fn.call(v,{navigationUI:'hide'});if(p&&typeof p.catch==='function')p.catch(()=>{try{fn.call(v);}catch(_){}});}
            catch(e){try{fn.call(v);}catch(_){}}
            }
            return 'requested';
        """.lines().joinToString("") { it.trim() }

        // Pola stanu na BarePlayerBridge
        bridgeClass.fields.add(
            ImmutableField(bridgeType, "autoFsCb", "Lorg/chromium/base/Callback;", AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, null, null, null).toMutable(),
        )
        bridgeClass.fields.add(
            ImmutableField(bridgeType, "autoFsWc", "Lorg/chromium/content_public/browser/WebContents;", AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, null, null, null).toMutable(),
        )
        bridgeClass.fields.add(
            ImmutableField(bridgeType, "autoFsTriggeredInLandscape", "Z", AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, null, null, null).toMutable(),
        )
        bridgeClass.fields.add(
            ImmutableField(bridgeType, "fsGuardUntilMs", "J", AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, null, null, null).toMutable(),
        )
        bridgeClass.fields.add(
            ImmutableField(bridgeType, "fsGuardReenterCount", "I", AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, null, null, null).toMutable(),
        )
        bridgeClass.fields.add(
            ImmutableField(bridgeType, "fsGuardUserExit", "Z", AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, null, null, null).toMutable(),
        )
        bridgeClass.fields.add(
            ImmutableField(bridgeType, "reenterWc", "Lorg/chromium/content_public/browser/WebContents;", AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, null, null, null).toMutable(),
        )
        bridgeClass.fields.add(
            ImmutableField(bridgeType, "reenterFrameId", "I", AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, null, null, null).toMutable(),
        )

        val armFsGuardMethod = ImmutableMethod(
            bridgeType,
            "armFsGuard",
            emptyList(),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(6, emptyList(), null, null),
        ).toMutable()

        armFsGuardMethod.addInstructions(
            0,
            """
                const/4 v0, 0x0
                sput-boolean v0, $bridgeType->fsGuardUserExit:Z
                sput v0, $bridgeType->fsGuardReenterCount:I
                invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J
                move-result-wide v0
                const-wide/16 v2, 0x5dc
                add-long/2addr v0, v2
                sput-wide v0, $bridgeType->fsGuardUntilMs:J
                return-void
            """.trimIndent(),
        )

        val isPlayerActiveMethod = ImmutableMethod(
            bridgeType,
            "isPlayerActive",
            listOf(ImmutableMethodParameter("Landroid/app/Activity;", null, "activity")),
            "Z",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(6, emptyList(), null, null),
        ).toMutable()

        isPlayerActiveMethod.addInstructions(
            0,
            """
                if-eqz p0, :not_active
                sget-object v0, $controllerType->${controllerMapField.name}:Ljava/util/WeakHashMap;
                if-eqz v0, :not_active
                invoke-virtual { v0, p0 }, Ljava/util/WeakHashMap;->get(Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v0
                check-cast v0, $controllerType
                if-eqz v0, :not_active
                iget-object v1, v0, $controllerType->${overlayField.name}:$playerViewType
                if-eqz v1, :not_active
                const/4 v0, 0x1
                return v0
                :not_active
                const/4 v0, 0x0
                return v0
            """.trimIndent(),
        )

        val onActivityConfigChangingMethod = ImmutableMethod(
            bridgeType,
            "onActivityConfigChanging",
            listOf(ImmutableMethodParameter("Landroid/app/Activity;", null, "activity")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(6, emptyList(), null, null),
        ).toMutable()

        onActivityConfigChangingMethod.addInstructions(
            0,
            """
                invoke-static { p0 }, $bridgeType->isPlayerActive(Landroid/app/Activity;)Z
                move-result v0
                if-eqz v0, :end_cfg
                invoke-static {}, $bridgeType->armFsGuard()V
                :end_cfg
                return-void
            """.trimIndent(),
        )

        val onUserExitFsMethod = ImmutableMethod(
            bridgeType,
            "onUserExitFs",
            emptyList(),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(4, emptyList(), null, null),
        ).toMutable()

        onUserExitFsMethod.addInstructions(
            0,
            """
                const/4 v0, 0x1
                sput-boolean v0, $bridgeType->fsGuardUserExit:Z
                const-wide/16 v0, 0x0
                sput-wide v0, $bridgeType->fsGuardUntilMs:J
                const/4 v0, 0x0
                sput-object v0, $bridgeType->reenterWc:Lorg/chromium/content_public/browser/WebContents;
                return-void
            """.trimIndent(),
        )

        val onControllerClosingMethod = ImmutableMethod(
            bridgeType,
            "onControllerClosing",
            listOf(ImmutableMethodParameter(controllerType, null, "ctrl")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(8, emptyList(), null, null),
        ).toMutable()

        onControllerClosingMethod.addInstructions(
            0,
            """
                if-eqz p0, :end_close
                iget-object v0, p0, $controllerType->${overlayField.name}:$playerViewType
                if-eqz v0, :end_close
                sget-boolean v0, $bridgeType->fsGuardUserExit:Z
                if-nez v0, :end_close
                sget-wide v0, $bridgeType->fsGuardUntilMs:J
                const-wide/16 v2, 0x0
                cmp-long v4, v0, v2
                if-lez v4, :end_close
                invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J
                move-result-wide v2
                cmp-long v4, v2, v0
                if-gez v4, :end_close
                sget v0, $bridgeType->fsGuardReenterCount:I
                const/4 v1, 0x2
                if-ge v0, v1, :end_close
                iget-object v1, p0, $controllerType->${webContentsField.name}:Lorg/chromium/content_public/browser/WebContents;
                if-eqz v1, :end_close
                invoke-interface { v1 }, Lorg/chromium/content_public/browser/WebContents;->isDestroyed()Z
                move-result v2
                if-nez v2, :end_close
                add-int/lit8 v0, v0, 0x1
                sput v0, $bridgeType->fsGuardReenterCount:I
                sput-object v1, $bridgeType->reenterWc:Lorg/chromium/content_public/browser/WebContents;
                iget v0, p0, $controllerType->$resolvedFrameId:I
                sput v0, $bridgeType->reenterFrameId:I
                new-instance v0, Landroid/os/Handler;
                invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;
                move-result-object v1
                invoke-direct { v0, v1 }, Landroid/os/Handler;-><init>(Landroid/os/Looper;)V
                new-instance v1, $runnableType
                const/16 v2, 0x63
                invoke-direct { v1, v2 }, $runnableType-><init>($runnableCtorParam)V
                const-wide/16 v2, 0x78
                invoke-virtual { v0, v1, v2, v3 }, Landroid/os/Handler;->postDelayed(Ljava/lang/Runnable;J)Z
                :end_close
                return-void
            """.trimIndent(),
        )

        val runReenterFsMethod = ImmutableMethod(
            bridgeType,
            "runReenterFs",
            emptyList(),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(7, emptyList(), null, null),
        ).toMutable()

        runReenterFsMethod.addInstructions(
            0,
            """
                sget-boolean v0, $bridgeType->fsGuardUserExit:Z
                if-nez v0, :end_reenter
                sget-object v0, $bridgeType->reenterWc:Lorg/chromium/content_public/browser/WebContents;
                const/4 v1, 0x0
                sput-object v1, $bridgeType->reenterWc:Lorg/chromium/content_public/browser/WebContents;
                if-eqz v0, :end_reenter
                invoke-interface { v0 }, Lorg/chromium/content_public/browser/WebContents;->isDestroyed()Z
                move-result v1
                if-nez v1, :end_reenter
                sget v1, $bridgeType->reenterFrameId:I
                const-string v2, "$reenterFsJs"
                invoke-static { v2 }, $scriptsType->${resolvedWrapJsRef.name}(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v2
                const/4 v3, 0x1
                $createCallbackV4
                invoke-static { v0, v1, v2, v3, v4 }, $bridgeType->${bridgeEvalFrameMethod.name}(Lorg/chromium/content_public/browser/WebContents;ILjava/lang/String;ZLorg/chromium/base/Callback;)V
                :end_reenter
                return-void
            """.trimIndent(),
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
                invoke-static {}, $bridgeType->armFsGuard()V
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

        bridgeClass.methods.add(armFsGuardMethod)
        bridgeClass.methods.add(isPlayerActiveMethod)
        bridgeClass.methods.add(onActivityConfigChangingMethod)
        bridgeClass.methods.add(onUserExitFsMethod)
        bridgeClass.methods.add(onControllerClosingMethod)
        bridgeClass.methods.add(runReenterFsMethod)
        bridgeClass.methods.add(callbackHelperMethod)

        BarePlayerBridgeOnResultFingerprint.method.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p1 }, $bridgeType->onAutoFsResult(Lorg/chromium/base/Callback;Ljava/lang/String;)V
            """.trimIndent(),
        )

        userExitMethod.addInstructions(
            0,
            """
                invoke-static {}, $bridgeType->onUserExitFs()V
            """.trimIndent(),
        )

        closeOverlayMethod.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p0 }, $bridgeType->onControllerClosing($controllerType)V
            """.trimIndent(),
        )

        val kindGetOpcode = if (runnableCtorParam == "B") "iget-byte" else "iget"
        runnableRunMethod.addInstructions(
            0,
            """
                $kindGetOpcode v0, p0, $runnableType->${runnableKindField.name}:$runnableCtorParam
                const/16 v1, 0x63
                if-ne v0, v1, :orig_run
                invoke-static {}, $bridgeType->runReenterFs()V
                return-void
                :orig_run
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
                invoke-static { p0 }, $bridgeType->isPlayerActive(Landroid/app/Activity;)Z
                move-result v0
                if-eqz v0, :not_in_player
                invoke-static {}, $bridgeType->armFsGuard()V
                return-void
                :not_in_player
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
            configMethod.addInstructions(
                0,
                """
                    invoke-static/range { p0 .. p0 }, $bridgeType->onActivityConfigChanging(Landroid/app/Activity;)V
                """.trimIndent(),
            )
        } else {
            configMethod.addInstructions(
                0,
                """
                    invoke-static/range { p0 .. p0 }, $bridgeType->onActivityConfigChanging(Landroid/app/Activity;)V
                    invoke-direct/range { p0 .. p0 }, ${activityClass.type}->autoFullscreenOnLandscape()V
                """.trimIndent(),
            )
        }
    }
}
