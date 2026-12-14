package com.example.puttogether.haptics

/** What just happened, in words the haptics engine maps to a feel. */
enum class HapticEvent {
    /** A control was tapped. */
    TAP,

    /** A piece was picked up. */
    PICK_UP,

    /** A piece joined its neighbour. */
    SNAP,

    /** One drop closed several gaps at once. */
    MULTI_SNAP,

    /** A piece locked into the frame. */
    LOCK,

    /** The whole border is joined. */
    BORDER_DONE,

    /** The puzzle is finished. */
    COMPLETE,

    /** That piece is being held by someone else. */
    DENIED,

    /** Someone joined the room. */
    PLAYER_JOINED,
}

/** Plays haptic feedback for an event. Swap the implementation in AppContainer. */
interface Haptics {
    fun play(event: HapticEvent)

    object None : Haptics {
        override fun play(event: HapticEvent) = Unit
    }
}
