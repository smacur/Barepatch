package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal object PlayerGestureListenerFingerprint : Fingerprint(
    definingClass = "Lt81;",
    name = "onDown",
    returnType = "Z",
    parameters = listOf("Landroid/view/MotionEvent;"),
)

internal object PlayerOnTouchFingerprint : Fingerprint(
    definingClass = "Lv81;",
    name = "onTouchEvent",
    returnType = "Z",
    parameters = listOf("Landroid/view/MotionEvent;"),
)

@Suppress("unused")
val longPressSpeedPatch = bytecodePatch(
    name = "Long press for 2x-5x speed",
    description = "Hold on Bare Browser fullscreen player for 2x speed and slide right to ramp up to 5x, release to restore.",
    default = false,
) {
    execute {
        val gestureClass = PlayerGestureListenerFingerprint.classDef

        val start2xJs =
            "const v=bp.v;if(!v)return null;" +
                "if(bp.lpRate==null){bp.origRate=v.playbackRate;bp.origDefRate=v.defaultPlaybackRate;}" +
                "bp.lpRate=2;v.defaultPlaybackRate=2;v.playbackRate=2;" +
                "if(!bp.lpHooked)bp.lpHooked=new WeakSet();" +
                "if(!bp.lpHooked.has(v)){bp.lpHooked.add(v);" +
                "v.addEventListener('ratechange',()=>{if(bp.lpRate!=null&&bp.v===v&&Math.abs(v.playbackRate-bp.lpRate)>0.01){v.defaultPlaybackRate=bp.lpRate;v.playbackRate=bp.lpRate;}});}" +
                "if(bp.lpTimer)clearInterval(bp.lpTimer);" +
                "bp.lpTimer=setInterval(()=>{const c=bp.v;if(!c||!c.isConnected||bp.lpRate==null){clearInterval(bp.lpTimer);bp.lpTimer=null;return;}" +
                "if(Math.abs(c.playbackRate-bp.lpRate)>0.01){c.defaultPlaybackRate=bp.lpRate;c.playbackRate=bp.lpRate;}},120);" +
                "return true;"

        val stop2xJs =
            "if(bp.lpTimer){clearInterval(bp.lpTimer);bp.lpTimer=null;}" +
                "bp.lpRate=null;" +
                "const v=bp.v;if(!v)return null;" +
                "const r=bp.origRate||1;" +
                "v.defaultPlaybackRate=bp.origDefRate||r;" +
                "v.playbackRate=r;" +
                "bp.origRate=null;bp.origDefRate=null;" +
                "return true;"

        val onLongPressMethod = ImmutableMethod(
            gestureClass.type,
            "onLongPress",
            listOf(ImmutableMethodParameter("Landroid/view/MotionEvent;", null, "motionEvent")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.FINAL.value,
            null,
            null,
            ImmutableMethodImplementation(8, emptyList(), null, null),
        ).toMutable()

        onLongPressMethod.addInstructions(
            0,
            """
                iget-object v0, p0, Lt81;->a:Lv81;
                iget-boolean v1, v0, Lv81;->d0:Z
                if-nez v1, :end_long_press
                iget-boolean v1, v0, Lv81;->s0:Z
                if-nez v1, :end_long_press
                iget-byte v1, v0, Lv81;->m0:B
                if-nez v1, :end_long_press
                const/4 v1, 0x5
                iput-byte v1, v0, Lv81;->m0:B
                invoke-virtual { p1 }, Landroid/view/MotionEvent;->getX()F
                move-result v1
                iput v1, v0, Lv81;->n0:F
                const-wide v2, 0x4010000000000000L
                iput-wide v2, v0, Lv81;->q0:D
                const/4 v1, 0x0
                invoke-virtual { v0, v1 }, Landroid/view/View;->performHapticFeedback(I)Z
                const-string v1, "2×"
                invoke-virtual { v0, v1 }, Lv81;->o(Ljava/lang/String;)V
                iget-object v1, v0, Lv81;->s:Landroid/os/Handler;
                if-eqz v1, :run_js
                iget-object v2, v0, Lv81;->V0:Lf81;
                if-eqz v2, :run_js
                invoke-virtual { v1, v2 }, Landroid/os/Handler;->removeCallbacks(Ljava/lang/Runnable;)V
                :run_js
                iget-object v0, v0, Lv81;->r:Lc81;
                if-eqz v0, :end_long_press
                iget-object v1, v0, Lc81;->v:Lorg/chromium/content_public/browser/WebContents;
                if-eqz v1, :end_long_press
                iget v2, v0, Lc81;->w:I
                const-string v3, "$start2xJs"
                invoke-static { v3 }, Le81;->a(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v3
                const/4 v4, 0x0
                new-instance v5, Ly71;
                invoke-direct { v5 }, Ly71;-><init>()V
                invoke-static { v1, v2, v3, v4, v5 }, Lorg/chromium/chrome/browser/bare/player/BarePlayerBridge;->b(Lorg/chromium/content_public/browser/WebContents;ILjava/lang/String;ZLorg/chromium/base/Callback;)V
                :end_long_press
                return-void
            """.trimIndent(),
        )

        val handleTouchMethod = ImmutableMethod(
            gestureClass.type,
            "handle2xTouch",
            listOf(
                ImmutableMethodParameter("Lv81;", null, "view"),
                ImmutableMethodParameter("Landroid/view/MotionEvent;", null, "event"),
            ),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(10, emptyList(), null, null),
        ).toMutable()

        handleTouchMethod.addInstructions(
            0,
            """
                iget-byte v0, p0, Lv81;->m0:B
                const/4 v1, 0x5
                if-ne v0, v1, :end_touch
                invoke-virtual { p1 }, Landroid/view/MotionEvent;->getActionMasked()I
                move-result v0
                const/4 v1, 0x1
                if-eq v0, v1, :do_release
                const/4 v1, 0x3
                if-eq v0, v1, :do_release
                const/4 v1, 0x5
                if-eq v0, v1, :do_release
                const/4 v1, 0x2
                if-ne v0, v1, :end_touch
                invoke-virtual { p1 }, Landroid/view/MotionEvent;->getX()F
                move-result v0
                iget v1, p0, Lv81;->n0:F
                sub-float/2addr v0, v1
                iget v1, p0, Lv81;->t:F
                const v2, 0x42000000
                mul-float/2addr v1, v2
                div-float/2addr v0, v1
                float-to-int v0, v0
                add-int/lit8 v0, v0, 0x4
                const/4 v1, 0x4
                if-ge v0, v1, :check_max
                move v0, v1
                :check_max
                const/16 v1, 0xa
                if-le v0, v1, :check_changed
                move v0, v1
                :check_changed
                iget-wide v2, p0, Lv81;->q0:D
                double-to-int v1, v2
                if-eq v0, v1, :end_touch
                int-to-double v2, v0
                iput-wide v2, p0, Lv81;->q0:D
                const-wide v4, 0x3fe0000000000000L
                mul-double/2addr v2, v4
                invoke-static { v2, v3 }, Lv81;->h(D)Ljava/lang/String;
                move-result-object v1
                invoke-virtual { p0, v1 }, Lv81;->o(Ljava/lang/String;)V
                iget-object v1, p0, Lv81;->s:Landroid/os/Handler;
                if-eqz v1, :send_slide_js
                iget-object v4, p0, Lv81;->V0:Lf81;
                if-eqz v4, :send_slide_js
                invoke-virtual { v1, v4 }, Landroid/os/Handler;->removeCallbacks(Ljava/lang/Runnable;)V
                :send_slide_js
                iget-object v0, p0, Lv81;->r:Lc81;
                if-eqz v0, :end_touch
                iget-object v1, v0, Lc81;->v:Lorg/chromium/content_public/browser/WebContents;
                if-eqz v1, :end_touch
                new-instance v4, Ljava/lang/StringBuilder;
                invoke-direct { v4 }, Ljava/lang/StringBuilder;-><init>()V
                const-string v5, "const v=bp.v;if(!v)return null;const r="
                invoke-virtual { v4, v5 }, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
                invoke-virtual { v4, v2, v3 }, Ljava/lang/StringBuilder;->append(D)Ljava/lang/StringBuilder;
                const-string v5, ";bp.lpRate=r;v.defaultPlaybackRate=r;v.playbackRate=r;return true;"
                invoke-virtual { v4, v5 }, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
                invoke-virtual { v4 }, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
                move-result-object v3
                invoke-static { v3 }, Le81;->a(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v3
                iget v2, v0, Lc81;->w:I
                const/4 v4, 0x0
                new-instance v5, Ly71;
                invoke-direct { v5 }, Ly71;-><init>()V
                invoke-static { v1, v2, v3, v4, v5 }, Lorg/chromium/chrome/browser/bare/player/BarePlayerBridge;->b(Lorg/chromium/content_public/browser/WebContents;ILjava/lang/String;ZLorg/chromium/base/Callback;)V
                return-void
                :do_release
                const/4 v0, 0x0
                iput-byte v0, p0, Lv81;->m0:B
                iget-object v0, p0, Lv81;->s:Landroid/os/Handler;
                if-eqz v0, :release_js
                iget-object v1, p0, Lv81;->V0:Lf81;
                if-eqz v1, :release_js
                invoke-virtual { v0, v1 }, Landroid/os/Handler;->removeCallbacks(Ljava/lang/Runnable;)V
                const-wide/16 v2, 0xfa
                invoke-virtual { v0, v1, v2, v3 }, Landroid/os/Handler;->postDelayed(Ljava/lang/Runnable;J)Z
                :release_js
                iget-object v0, p0, Lv81;->r:Lc81;
                if-eqz v0, :end_touch
                iget-object v1, v0, Lc81;->v:Lorg/chromium/content_public/browser/WebContents;
                if-eqz v1, :end_touch
                iget v2, v0, Lc81;->w:I
                const-string v3, "$stop2xJs"
                invoke-static { v3 }, Le81;->a(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v3
                const/4 v4, 0x0
                new-instance v5, Ly71;
                invoke-direct { v5 }, Ly71;-><init>()V
                invoke-static { v1, v2, v3, v4, v5 }, Lorg/chromium/chrome/browser/bare/player/BarePlayerBridge;->b(Lorg/chromium/content_public/browser/WebContents;ILjava/lang/String;ZLorg/chromium/base/Callback;)V
                :end_touch
                return-void
            """.trimIndent(),
        )

        gestureClass.methods.add(onLongPressMethod)
        gestureClass.methods.add(handleTouchMethod)

        val onTouchMethod = PlayerOnTouchFingerprint.method
        onTouchMethod.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p1 }, Lt81;->handle2xTouch(Lv81;Landroid/view/MotionEvent;)V
            """.trimIndent(),
        )
    }
}
