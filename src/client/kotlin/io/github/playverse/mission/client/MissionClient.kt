package io.github.playverse.mission.client


internal object MissionClient {

    fun onInitializeClient() {
        ClientSettings
        MissionHud.register()
        if (!Platform.isLoaded("universal_window")) return
        MissionScreen.register()
        MissionEditor.register()
    }
}
