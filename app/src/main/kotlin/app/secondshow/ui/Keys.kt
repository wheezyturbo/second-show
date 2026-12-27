package app.secondshow.ui

import androidx.compose.ui.graphics.vector.ImageVector

/** Every button that can stand on the glass. Its owner chooses which do, and where. */
enum class GlassKey(val id: String, val label: String, val icon: () -> ImageVector) {
    Subtitles("subtitles", "Subtitles", { Icons.Subtitles }),
    Sound("sound", "Sound", { Icons.Sound }),
    More("more", "More", { Icons.More }),
    Lock("lock", "Lock", { Icons.Lock }),
    Speed("speed", "Speed", { Icons.Speed }),
    Pip("pip", "Small window", { Icons.Pip }),
    Rotate("rotate", "Turn", { Icons.Rotate }),
    Fit("fit", "Fit or fill", { Icons.Fit }),
    Picture("picture", "Picture and Anime4K", { Icons.Wand }),
    Shape("shape", "Shape and zoom", { Icons.Shape }),
    Queue("queue", "Up next", { Icons.Reels }),
    Chapters("chapters", "Chapters", { Icons.List }),
    Leap("leap", "Long skip", { Icons.Leap }),
    StepBack("step-back", "One frame back", { Icons.StepBack }),
    StepOn("step-on", "One frame on", { Icons.StepOn }),
    Repeat("repeat", "Repeat", { Icons.Repeat }),
    Shuffle("shuffle", "Shuffle", { Icons.Shuffle }),
    Loop("loop", "Loop a part", { Icons.Loop }),
    Mirror("mirror", "Mirror", { Icons.Mirror }),
    Upside("upside", "Upside down", { Icons.Upside }),
    Snap("snap", "Save this frame", { Icons.Camera }),
    Ears("ears", "Sound only", { Icons.Ears }),
    Engine("engine", "Engine", { Icons.Chip }),
    Sleep("sleep", "Sleep timer", { Icons.Moon }),
    Stats("stats", "Playback check", { Icons.Bars });

    companion object {
        fun of(text: String): List<GlassKey> = text.split(',').mapNotNull { id -> entries.firstOrNull { it.id == id.trim() } }.distinct()
        fun text(keys: List<GlassKey>) = keys.joinToString(",") { it.id }
    }
}
