package io.github.playverse.mission.api

import net.fabricmc.fabric.api.event.Event
import net.fabricmc.fabric.api.event.EventFactory

/** Events fired on the server thread. */
object MissionEvents {

    /** Fired after a mission is completed and its rewards are given. Repeatable missions fire once per completion. */
    @JvmField
    val COMPLETED: Event<Completed> = EventFactory.createArrayBacked(Completed::class.java) { listeners ->
        Completed { mission, owner -> listeners.forEach { it.onCompleted(mission, owner) } }
    }

    /** Listener for [COMPLETED]. */
    fun interface Completed {
        /** Called with the mission and the player or team that completed it. */
        fun onCompleted(mission: Mission<*>, owner: MissionOwner)
    }
}
