package app.forkbook.ui.video

import app.forkbook.core.data.video.VideoPreview
import app.forkbook.core.importer.VideoLink

/**
 * What a recipe page knows about its video before Play (Phase 8.15). [previews]: "Show video previews" is on, so
 * [preview] may hold YouTube's or Vimeo's picture, title and whether the video plays here. Off, nothing was loaded.
 */
data class VideoUi(val link: VideoLink, val previews: Boolean, val preview: VideoPreview? = null)

/** Where the card is. Kept across rotation and process death. */
enum class PlayState {
    /** The card, with its play button. */
    READY,

    /** Playing inline, in a 16:9 frame. */
    PLAYING,

    /** Play was tapped with no connection: a message says so, and the photo stays. */
    OFFLINE,

    /** Its uploader doesn't let it play in other apps. */
    BLOCKED,

    /** The player couldn't play it: private, removed, or a file it can't read. */
    FAILED,
}

/** The card's states, worked out here so they're unit-tested (Phase 8.15). Pure. */
object VideoPlayback {

    /** Where the video starts: ready to play, or known not to play here. */
    fun initial(ui: VideoUi): PlayState = if (ui.preview?.embeddable == false) PlayState.BLOCKED else PlayState.READY

    /** Play tapped: a video that plays here starts, if there's a connection. Links that don't are opened instead, by the card. */
    fun play(ui: VideoUi, online: Boolean): PlayState = when {
        !ui.link.playsInApp -> PlayState.READY
        ui.preview?.embeddable == false -> PlayState.BLOCKED
        !online -> PlayState.OFFLINE
        else -> PlayState.PLAYING
    }

    /**
     * A player's error. YouTube's IFrame player says 101 or 150 when the uploader doesn't allow embedding, and 153 when
     * it can't tell which app is asking; 2, 5 and 100 for a bad id, an HTML5 problem, or a private or removed video.
     * Vimeo's player and the file player say [GENERIC].
     */
    fun error(code: Int): PlayState = when (code) {
        YT_NOT_EMBEDDABLE, YT_NOT_EMBEDDABLE_TOO, YT_NO_REFERRER -> PlayState.BLOCKED
        else -> PlayState.FAILED
    }

    /** Whether the photo's button opens the video in its app or site ("Open in …") rather than playing it. */
    fun opensOutside(ui: VideoUi, state: PlayState): Boolean =
        !ui.link.playsInApp || state == PlayState.BLOCKED || state == PlayState.FAILED

    const val GENERIC = -1
    private const val YT_NOT_EMBEDDABLE = 101
    private const val YT_NOT_EMBEDDABLE_TOO = 150
    private const val YT_NO_REFERRER = 153
}
