package com.example.puttogether.ui.play

import androidx.compose.ui.graphics.Path
import com.example.puttogether.core.model.Outline

/** A piece's outline (puzzle units) as a Compose path in the same units. */
fun Outline.toComposePath(): Path {
    val path = Path()
    path.moveTo(start.x.toFloat(), start.y.toFloat())
    for (s in segments) {
        path.cubicTo(
            s.c1.x.toFloat(), s.c1.y.toFloat(),
            s.c2.x.toFloat(), s.c2.y.toFloat(),
            s.end.x.toFloat(), s.end.y.toFloat(),
        )
    }
    path.close()
    return path
}
