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
    name = "Long press for 2x speed",
    description = "Hold anywhere on the Bare Browser fullscreen player to play at 2x speed, release to restore.",
    default = false,
) {
    execute {
        val gestureClass = PlayerGestureListenerFingerprint.classDef

        val onLongPressMethod = ImmutableMethod(
            gestureClass.type,
            "onLongPress",
            listOf(ImmutableMethodParameter("Landroid/view/MotionEvent;", null, "motionEvent")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.FINAL.value,
            null,
            null,
            ImmutableMethodImplementation(6, emptyList(), null, null),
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
                const/4 v1, 0x0
                invoke-virtual { v0, v1 }, Landroid/view/View;->performHapticFeedback(I)Z
                const-string v1, "2×"
                invoke-virtual { v0, v1 }, Lv81;->o(Ljava/lang/String;)V
                iget-object v1, v0, Lv81;->r:Lc81;
                const-string v2, "const v=bp.v;if(!v)return null;bp.origRate=v.playbackRate;v.playbackRate=2;return true;"
                invoke-static { v2 }, Le81;->a(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v2
                const/4 v3, 0x0
                invoke-virtual { v1, v2, v3 }, Lc81;->g(Ljava/lang/String;Z)V
                :end_long_press
                return-void
            """.trimIndent(),
        )

        val handleReleaseMethod = ImmutableMethod(
            gestureClass.type,
            "handle2xRelease",
            listOf(
                ImmutableMethodParameter("Lv81;", null, "view"),
                ImmutableMethodParameter("Landroid/view/MotionEvent;", null, "event"),
            ),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(6, emptyList(), null, null),
        ).toMutable()

        handleReleaseMethod.addInstructions(
            0,
            """
                iget-byte v0, p0, Lv81;->m0:B
                const/4 v1, 0x5
                if-ne v0, v1, :end_release
                invoke-virtual { p1 }, Landroid/view/MotionEvent;->getActionMasked()I
                move-result v0
                const/4 v1, 0x1
                if-eq v0, v1, :do_release
                const/4 v1, 0x3
                if-ne v0, v1, :end_release
                :do_release
                iget-object v0, p0, Lv81;->r:Lc81;
                const-string v1, "const v=bp.v;if(!v)return null;v.playbackRate=bp.origRate||1;bp.origRate=null;return true;"
                invoke-static { v1 }, Le81;->a(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v1
                const/4 v2, 0x0
                invoke-virtual { v0, v1, v2 }, Lc81;->g(Ljava/lang/String;Z)V
                :end_release
                return-void
            """.trimIndent(),
        )

        gestureClass.methods.add(onLongPressMethod)
        gestureClass.methods.add(handleReleaseMethod)

        val onTouchMethod = PlayerOnTouchFingerprint.method
        onTouchMethod.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p1 }, Lt81;->handle2xRelease(Lv81;Landroid/view/MotionEvent;)V
            """.trimIndent(),
        )
    }
}
