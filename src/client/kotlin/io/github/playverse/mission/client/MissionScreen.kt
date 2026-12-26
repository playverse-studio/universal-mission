package io.github.playverse.mission.client

import com.mojang.blaze3d.platform.InputConstants
import icyllis.modernui.mc.MuiModApi
import io.github.playverse.mission.network.MissionSnapshot
import io.github.playverse.mission.network.MissionSnapshotPayload
import io.github.playverse.mission.network.MissionWatchPayload
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

// Only touch this class when Modern UI is installed.
internal object MissionScreen {

    private val openKey = KeyMapping("key.universal_mission.open", InputConstants.KEY_G, "key.categories.universal_mission")

    @Volatile
    private var fragment: MissionFragment? = null

    fun register() {
        KeyBindingHelper.registerKeyBinding(openKey)
        ClientTickEvents.END_CLIENT_TICK.register { client ->
            while (openKey.consumeClick()) if (client.screen == null) request(client)
        }
        ClientPlayNetworking.registerGlobalReceiver(MissionSnapshotPayload.TYPE) { payload, _ ->
            if (payload.open && fragment == null) open(payload.snapshot)
            else fragment?.let { MuiModApi.postToUiThread { it.update(payload.snapshot) } }
        }
    }

    fun open(snapshot: MissionSnapshot?) {
        val fragment = MissionFragment(snapshot, ::onClosed)
        this.fragment = fragment
        MuiModApi.openScreen(fragment)
    }

    private fun request(client: Minecraft) {
        if (!ClientPlayNetworking.canSend(MissionWatchPayload.TYPE)) {
            client.player?.displayClientMessage(Component.translatable("universal_mission.unavailable"), true)
            return
        }
        open(null)
        ClientPlayNetworking.send(MissionWatchPayload(true))
    }

    private fun onClosed(closed: MissionFragment) = Minecraft.getInstance().execute {
        if (fragment !== closed) return@execute
        fragment = null
        if (ClientPlayNetworking.canSend(MissionWatchPayload.TYPE)) ClientPlayNetworking.send(MissionWatchPayload(false))
    }
}
