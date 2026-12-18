package labyrinth.core

import kotlin.math.*

/** Независимый от физики «оракул» для тестов: брутфорс-зазор до всех стенок по определению капсулы. */
object Oracle {
    /** Расстояние от центра шарика до ближайшей осевой линии стенки минус (r + t/2). <0 — шарик вдавлен в стенку. */
    fun minGap(maze: Maze, x: Double, y: Double, ballRadius: Double): Double {
        val rc = ballRadius + maze.wallThickness / 2
        val rho = hypot(x, y)
        var phi = atan2(y, x)
        if (phi < 0) phi += TWO_PI
        var best = Double.MAX_VALUE
        for (a in maze.arcs) {
            var inSpan = a.isFull
            if (!inSpan) {
                var d = phi - a.startAngle
                if (d < 0) d += TWO_PI
                inSpan = d <= a.sweep
            }
            val dist = if (inSpan) abs(rho - a.radius) else min(hypot(x - a.sx, y - a.sy), hypot(x - a.ex, y - a.ey))
            best = min(best, dist)
        }
        for (w in maze.radials) {
            val t = ((x - w.sx) * w.ux + (y - w.sy) * w.uy).coerceIn(0.0, w.length)
            best = min(best, hypot(x - (w.sx + t * w.ux), y - (w.sy + t * w.uy)))
        }
        return best - rc
    }
}
