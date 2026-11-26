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
    description = "Adds a Cast button to the Bare Browser fullscreen player top bar using native Remote Playback API.",
    default = false,
) {
    execute {
        val playerClass = PlayerLayoutBarsFingerprint.classDef

        if (!playerClass.interfaces.contains("Landroid/view/View\$OnClickListener;")) {
            playerClass.interfaces.add("Landroid/view/View\$OnClickListener;")
        }

        val onClickMethod = ImmutableMethod(
            playerClass.type,
            "onClick",
            listOf(ImmutableMethodParameter("Landroid/view/View;", null, "view")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.FINAL.value,
            null,
            null,
            ImmutableMethodImplementation(6, emptyList(), null, null),
        ).toMutable()

        onClickMethod.addInstructions(
            0,
            """
                const-string v0, "Cast"
                invoke-virtual { p0, v0 }, Lv81;->o(Ljava/lang/String;)V
                iget-object v0, p0, Lv81;->r:Lc81;
                if-eqz v0, :end_click
                const-string v1, "const v=bp.v;if(!v)return null;v.disableRemotePlayback=false;v.removeAttribute('disableremoteplayback');if(v.remote&&v.remote.prompt){v.remote.prompt().catch(()=>{});}return true;"
                invoke-static { v1 }, Le81;->a(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v1
                const/4 v2, 0x1
                invoke-virtual { v0, v1, v2 }, Lc81;->g(Ljava
