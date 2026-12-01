package dev.twitchpatches.patches.twitch.productivity

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import dev.twitchpatches.patches.twitch.channelpoints.addBridge
import dev.twitchpatches.patches.twitch.channelpoints.resolvePlayerHooks
import dev.twitchpatches.patches.twitch.settings.settingsPatch
import dev.twitchpatches.patches.twitch.shared.*

private const val RUNTIME = "Ldev/twitchpatches/extension/productivity/ProductivityRuntime;"
private const val MEDIA_PLAYER = "Lcom/amazonaws/ivs/player/MediaPlayer;"
private const val IMPORT_ACTIVITY = "dev.twitchpatches.extension.productivity.GateImportActivity"

private val twitchProductivityManifestPatch = resourcePatch(
    name = "Twitch productivity manifest",
    description = "Adds the private report importer required by the Twitch productivity guard.",
) {
    compatibleWith(TwitchTarget.compatibility)
    execute {
        document("AndroidManifest.xml").use { manifest ->
            val root = manifest.documentElement
            val applicationElement = root.getElementsByTagName("application").item(0) as org.w3c.dom.Element
            if (!applicationElement.hasNamedChild("activity", IMPORT_ACTIVITY)) {
                applicationElement.appendChild(manifest.createElement("activity").apply {
                    setAttribute("android:name", IMPORT_ACTIVITY)
                    setAttribute("android:exported", "false")
                    setAttribute("android:excludeFromRecents", "true")
                })
            }
            val queries = (root.getElementsByTagName("queries").item(0) as? org.w3c.dom.Element)
                ?: manifest.createElement("queries").also(root::appendChild)
            if (!queries.hasNamedChild("package", "com.google.android.youtube")) {
                queries.appendChild(manifest.createElement("package").apply {
                    setAttribute("android:name", "com.google.android.youtube")
                })
            }
        }
    }
}

private fun org.w3c.dom.Element.hasNamedChild(tagName: String, name: String): Boolean {
    val nodes = getElementsByTagName(tagName)
    return (0 until nodes.length).any { index ->
        (nodes.item(index) as? org.w3c.dom.Element)?.getAttribute("android:name") == name
    }
}

@Suppress("unused")
val twitchProductivityPatch = bytecodePatch(
    name = "Twitch viewing limit",
    description = "Permanently unlocks Twitch viewing time only after a verified phone-off period.",
    default = true,
) {
    compatibleWith(TwitchTarget.compatibility)
    dependsOn(settingsPatch, twitchProductivityManifestPatch)
    execute {
        val player = resolvePlayerHooks()
        val application = classDefBy("Ltv/twitch/android/app/consumer/TwitchApplication;").methods.filter {
            it.name == "onCreate" && it.isInstance(emptyList(), "V") &&
                it.code().any { instruction -> instruction.opcode == Opcode.RETURN_VOID }
        }.uniqueHook("productivity limit initialization")
        val stateBridge = addBridge(player.player.type, "twitchPatchesProductivityState",
            listOf(player.player.type, player.state.parameterTypes.single().toString()), 2, """
                const/4 v0, 0x0
                sget-object v1, ${player.playing.definingClass}->${player.playing.name}:${player.playing.type}
                if-ne p1, v1, :report
                const/4 v0, 0x1
                :report
                invoke-static {p0, v0}, $RUNTIME->state(${MEDIA_PLAYER}Z)V
                return-void
            """)
        mutableClassDefBy(player.player.type).methods.single { it.reference == player.state.reference }
            .addInstruction(0, "invoke-static/range {p0 .. p1}, $stateBridge")
        mutableClassDefBy(player.player.type).methods.single { it.reference == player.release.reference }
            .addInstruction(0, "invoke-static {p0}, $RUNTIME->release($MEDIA_PLAYER)V")
        val method = mutableClassDefBy(application.definingClass).methods.single { it.reference == application.reference }
        method.code().withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }.map { it.index }.asReversed().forEach {
            method.insertAtReturn(it, "invoke-static/range {p0 .. p0}, $RUNTIME->initialize(Landroid/app/Application;)V")
        }
    }
}
