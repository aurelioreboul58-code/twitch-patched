package dev.twitchpatches.patches.twitch.productivity

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import dev.twitchpatches.patches.twitch.channelpoints.addBridge
import dev.twitchpatches.patches.twitch.channelpoints.resolvePlayerHooks
import dev.twitchpatches.patches.twitch.settings.settingsPatch
import dev.twitchpatches.patches.twitch.shared.*

private const val RUNTIME = "Ldev/twitchpatches/extension/productivity/ProductivityRuntime;"
private const val MEDIA_PLAYER = "Lcom/amazonaws/ivs/player/MediaPlayer;"

@Suppress("unused")
val twitchProductivityPatch = bytecodePatch(
    name = "Twitch viewing limit",
    description = "Adds a permanent weekday/weekend productivity guard with gradual desaturation, stream delays, audio-only mode and overnight playback cutoff.",
    default = true,
) {
    compatibleWith(TwitchTarget.compatibility)
    dependsOn(settingsPatch)
    execute {
        val player = resolvePlayerHooks()
        val application = classDefBy("Ltv/twitch/android/app/consumer/TwitchApplication;").methods.filter {
            it.name == "onCreate" && it.isInstance(emptyList(), "V") &&
                it.code().any { instruction -> instruction.opcode == Opcode.RETURN_VOID }
        }.uniqueHook("productivity limit initialization")
        val configureBridge = addBridge(
            player.player.type,
            "twitchPatchesProductivityConfigure",
            listOf(player.player.type) + player.configure.parameterTypes.map { it.toString() },
            2,
            """
                const/4 v0, 0x0
                if-eqz p2, :report
                invoke-virtual {p2}, ${player.metadataChannel.reference}
                move-result-object v0
                :report
                invoke-static {p0, v0}, $RUNTIME->configure(${MEDIA_PLAYER}Ljava/lang/Object;)V
                return-void
            """,
        )
        val stateBridge = addBridge(
            player.player.type,
            "twitchPatchesProductivityState",
            listOf(player.player.type, player.state.parameterTypes.single().toString()),
            2,
            """
                const/4 v0, 0x0
                sget-object v1, ${player.playing.definingClass}->${player.playing.name}:${player.playing.type}
                if-ne p1, v1, :report
                const/4 v0, 0x1
                :report
                invoke-static {p0, v0}, $RUNTIME->state(${MEDIA_PLAYER}Z)V
                return-void
            """,
        )
        mutableClassDefBy(player.player.type).methods.single { it.reference == player.configure.reference }
            .addInstruction(0, "invoke-static/range {p0 .. p2}, $configureBridge")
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
