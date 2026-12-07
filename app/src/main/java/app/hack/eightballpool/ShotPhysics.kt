package app.hack.eightballpool

import kotlin.math.*

/**
 * Deterministic 2-D pool guide geometry. Coordinates are normalized to the detected
 * play-field rectangle. This is visual guidance only; it does not control the game.
 */
internal object ShotPhysics {
    data class Point(val x: Float, val y: Float)
    data class Ball(val id: Int, val center: Point, val radius: Float, val isCue: Boolean)
    data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float)
    data class Guide(
        val cue: Point, val ghost: Point, val objectBall: Point,
        val objectEnd: Point, val cueEnd: Point, val pocket: Point,
        val confidence: Float
    )

    private fun distance(a: Point, b: Point) = hypot(a.x-b.x, a.y-b.y)
    private fun unit(a: Point, b: Point): Point {
        val d = max(0.001f, distance(a,b))
        return Point((b.x-a.x)/d, (b.y-a.y)/d)
    }
    private fun clamp(v: Float, lo: Float, hi: Float) = max(lo, min(hi, v))

    fun bestGuide(balls: List<Ball>, bounds: Bounds): Guide? {
        val cue = balls.firstOrNull { it.isCue } ?: return null
        val objects = balls.filter { !it.isCue && distance(it.center, cue.center) > cue.radius * 1.8f }
        if (objects.isEmpty()) return null
        val r = cue.radius.coerceAtLeast(2f)
        val pockets = listOf(
            Point(bounds.left,bounds.top), Point((bounds.left+bounds.right)/2f,bounds.top),
            Point(bounds.right,bounds.top), Point(bounds.left,bounds.bottom),
            Point((bounds.left+bounds.right)/2f,bounds.bottom), Point(bounds.right,bounds.bottom)
        )
        var best: Guide? = null
        var bestCost = Float.MAX_VALUE
        for (obj in objects) for (pocket in pockets) {
            val out = unit(obj.center, pocket)
            val ghost = Point(obj.center.x - out.x * r * 2f, obj.center.y - out.y * r * 2f)
            if (ghost.x !in bounds.left..bounds.right || ghost.y !in bounds.top..bounds.bottom) continue
            val cueDir = unit(cue.center, ghost)
            val cueEnd = rayEnd(cue.center, cueDir, bounds, r)
            val objectEnd = rayEnd(obj.center, out, bounds, r)
            val cueDist = distance(cue.center, ghost)
            val objDist = distance(obj.center, pocket)
            val blocked = objects.count { it.id != obj.id && pointSegmentDistance(it.center, cue.center, ghost) < r*2.15f }
            val blockedOut = objects.count { it.id != obj.id && pointSegmentDistance(it.center, obj.center, pocket) < r*2.15f }
            val cost = cueDist + objDist * .72f + (blocked + blockedOut) * r * 9f
            if (cost < bestCost) {
                bestCost = cost
                val confidence = (1f - (blocked + blockedOut) * .22f).coerceIn(.12f,.92f)
                // Approximate cue-ball tangent after impact; spin and speed are not inferred.
                val dot = cueDir.x*out.x + cueDir.y*out.y
                val tangent = Point(cueDir.x - dot*out.x, cueDir.y - dot*out.y)
                val tLen = hypot(tangent.x,tangent.y).coerceAtLeast(.001f)
                val cueAfter = Point(tangent.x/tLen,tangent.y/tLen)
                best = Guide(cue.center, ghost, obj.center, objectEnd,
                    rayEnd(ghost,cueAfter,bounds,r), pocket, confidence)
            }
        }
        return best
    }

    private fun rayEnd(start: Point, dir: Point, b: Bounds, radius: Float): Point {
        var t = Float.MAX_VALUE
        if (dir.x > .0001f) t = min(t,(b.right-radius-start.x)/dir.x)
        if (dir.x < -.0001f) t = min(t,(b.left+radius-start.x)/dir.x)
        if (dir.y > .0001f) t = min(t,(b.bottom-radius-start.y)/dir.y)
        if (dir.y < -.0001f) t = min(t,(b.top+radius-start.y)/dir.y)
        if (!t.isFinite() || t < 0f) t = 0f
        return Point(clamp(start.x+dir.x*t,b.left+radius,b.right-radius),
            clamp(start.y+dir.y*t,b.top+radius,b.bottom-radius))
    }

    private fun pointSegmentDistance(p: Point, a: Point, b: Point): Float {
        val dx=b.x-a.x; val dy=b.y-a.y
        val len2=dx*dx+dy*dy
        if (len2 < .001f) return distance(p,a)
        val t=(((p.x-a.x)*dx+(p.y-a.y)*dy)/len2).coerceIn(0f,1f)
        return hypot(p.x-(a.x+t*dx),p.y-(a.y+t*dy))
    }
}
