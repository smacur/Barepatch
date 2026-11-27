package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal object PlayerLayoutBarsFingerprint : Fingerprint(
    definingClass = "Lv81;",
    name = "e",
    returnType = "V",
    parameters = emptyList(),
)

@Suppress("unused")
val playerCastButtonPatch = bytecodePatch(
    name = "Cast button in fullscreen player",
    description = "Adds a native Cast button to the Bare Browser fullscreen player top bar supporting Cast SDK v1/v3, Presentation API, visible player Cast buttons, and Remote Playback.",
    default = false,
) {
    execute {
        val playerClass = PlayerLayoutBarsFingerprint.classDef

        if (!playerClass.interfaces.contains("Landroid/view/View\$OnClickListener;")) {
            playerClass.interfaces.add("Landroid/view/View\$OnClickListener;")
        }
        if (!playerClass.interfaces.contains("Lorg/chromium/base/Callback;")) {
            playerClass.interfaces.add("Lorg/chromium/base/Callback;")
        }

        val castJs =
            "const g=(w)=>{try{if(w&&w.cast&&w.cast.framework&&w.cast.framework.CastContext){" +
                "w.cast.framework.CastContext.getInstance().requestSession().catch(()=>{});return 'Cast SDK v3';}}catch(e){}" +
                "try{if(w&&w.chrome&&w.chrome.cast&&typeof w.chrome.cast.requestSession==='function'){" +
                "w.chrome.cast.requestSession(()=>{},()=>{});return 'Cast SDK v1';}}catch(e){}" +
                "try{if(w&&w.navigator&&w.navigator.presentation&&w.navigator.presentation.defaultRequest){" +
                "w.navigator.presentation.defaultRequest.start().catch(()=>{});return 'Cast API';}}catch(e){}" +
                "return null;};" +
                "let r=g(window);if(r)return r;" +
                "try{if(window.top&&window.top!==window){r=g(window.top);if(r)return r;}}catch(e){}" +
                "const sels=['google-cast-launcher','.ytp-remote-button'," +
                "'button[aria-label*=Cast i]','button[aria-label*=Prześlij i]'," +
                "'button[title*=Cast i]','button[title*=Prześlij i]'," +
                "'button[class*=cast i]:not([class*=podcast i])'];" +
                "const clk=(doc)=>{for(const s of sels){const els=doc.querySelectorAll(s);" +
                "for(const b of els){if(b.disabled)continue;" +
                "const st=getComputedStyle(b);if(st.display==='none'||st.visibility==='hidden')continue;" +
                "b.click();return 'Btn: '+s;}}return null;};" +
                "r=clk(document);if(r)return r;" +
                "const v=bp.v;if(!v)return 'No video';" +
                "v.disableRemotePlayback=false;v.removeAttribute('disableremoteplayback');" +
                "if(v.remote&&typeof v.remote.prompt==='function'){" +
                "v.remote.prompt().catch(()=>{});" +
                "const u=v.currentSrc||v.src||'';" +
                "return u.startsWith('blob:')?'Remote (blob)':'Remote (src)';}" +
                "return 'No Cast API';"

        val onClickMethod = ImmutableMethod(
            playerClass.type,
            "onClick",
            listOf(ImmutableMethodParameter("Landroid/view/View;", null, "view")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.FINAL.value,
            null,
            null,
            ImmutableMethodImplementation(8, emptyList(), null, null),
        ).toMutable()

        onClickMethod.addInstructions(
            0,
            """
                iget-object v0, p0, Lv81;->r:Lc81;
                if-eqz v0, :end_click
                iget-object v1, v0, Lc81;->v:Lorg/chromium/content_public/browser/WebContents;
                if-eqz v1, :end_click
                iget v2, v0, Lc81;->w:I
                const-string v3, "$castJs"
                invoke-static { v3 }, Le81;->a(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v3
                const/4 v4, 0x1
                move-object v5, p0
                invoke-static { v1, v2, v3, v4, v5 }, Lorg/chromium/chrome/browser/bare/player/BarePlayerBridge;->b(Lorg/chromium/content_public/browser/WebContents;ILjava/lang/String;ZLorg/chromium/base/Callback;)V
                :end_click
                return-void
            """.trimIndent(),
        )

        val onResultMethod = ImmutableMethod(
            playerClass.type,
            "onResult",
            listOf(ImmutableMethodParameter("Ljava/lang/Object;", null, "result")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.FINAL.value,
            null,
            null,
            ImmutableMethodImplementation(5, emptyList(), null, null),
        ).toMutable()

        onResultMethod.addInstructions(
            0,
            """
                instance-of v0, p1, Ljava/lang/String;
                if-eqz v0, :end_cb
                check-cast p1, Ljava/lang/String;
                const-string v0, "\""
                const-string v1, ""
                invoke-virtual { p1, v0, v1 }, Ljava/lang/String;->replace(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Ljava/lang/String;
                move-result-object v0
                invoke-virtual { v0 }, Ljava/lang/String;->trim()Ljava/lang/String;
                move-result-object v0
                invoke-virtual { v0 }, Ljava/lang/String;->isEmpty()Z
                move-result v1
                if-nez v1, :end_cb
                invoke-virtual { p0, v0 }, Lv81;->o(Ljava/lang/String;)V
                :end_cb
                return-void
            """.trimIndent(),
        )

        val addCastButtonMethod = ImmutableMethod(
            playerClass.type,
            "addCastButton",
            listOf(ImmutableMethodParameter("Lv81;", null, "player")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(6, emptyList(), null, null),
        ).toMutable()

        addCastButtonMethod.addInstructions(
            0,
            """
                iget-object v0, p0, Lv81;->S:Landroid/widget/LinearLayout;
                if-eqz v0, :end_add
                const-string v1, "bare_cast_btn"
                invoke-virtual { v0, v1 }, Landroid/view/View;->findViewWithTag(Ljava/lang/Object;)Landroid/view/View;
                move-result-object v2
                if-nez v2, :end_add
                invoke-virtual { p0 }, Landroid/view/View;->getContext()Landroid/content/Context;
                move-result-object v2
                new-instance v3, Landroid/widget/TextView;
                invoke-direct { v3, v2 }, Landroid/widget/TextView;-><init>(Landroid/content/Context;)V
                invoke-virtual { v3, v1 }, Landroid/view/View;->setTag(Ljava/lang/Object;)V
                const-string v1, "CAST"
                invoke-virtual { v3, v1 }, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
                const/4 v1, -0x1
                invoke-virtual { v3, v1 }, Landroid/widget/TextView;->setTextColor(I)V
                const/4 v1, 0x2
                const/high16 v2, 0x41400000
                invoke-virtual { v3, v1, v2 }, Landroid/widget/TextView;->setTextSize(IF)V
                const/16 v1, 0x11
                invoke-virtual { v3, v1 }, Landroid/widget/TextView;->setGravity(I)V
                const/16 v1, 0xa
                invoke-virtual { p0, v1 }, Lv81;->b(I)I
                move-result v1
                const/4 v2, 0x6
                invoke-virtual { p0, v2 }, Lv81;->b(I)I
                move-result v2
                invoke-virtual { v3, v1, v2, v1, v2 }, Landroid/view/View;->setPadding(IIII)V
                const/4 v1, 0x1
                invoke-virtual { v3, v1 }, Landroid/view/View;->setClickable(Z)V
                invoke-virtual { v3, p0 }, Landroid/view/View;->setOnClickListener(Landroid/view/View${'$'}OnClickListener;)V
                invoke-virtual { v0, v3 }, Landroid/view/ViewGroup;->addView(Landroid/view/View;)V
                :end_add
                return-void
            """.trimIndent(),
        )

        playerClass.methods.add(onClickMethod)
        playerClass.methods.add(onResultMethod)
        playerClass.methods.add(addCastButtonMethod)

        val layoutBarsMethod = PlayerLayoutBarsFingerprint.method
        layoutBarsMethod.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p0 }, Lv81;->addCastButton(Lv81;)V
            """.trimIndent(),
        )
    }
}
