package com.menryyx.chessassistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.util.AttributeSet
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Transparent non-interactive overlay that draws move arrows:
 * white fill with a crisp black outline.
 */
class ArrowOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var boardRect: BoardRect? = null
    private var viewportWidth: Float = 0f
    private var viewportHeight: Float = 0f
    private var isFlipped: Boolean = false
    private var moveUci: String? = null

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val arrowPath = Path()

    fun updateGeometry(state: ChessBoardState) {
        boardRect = state.rect
        viewportWidth = state.viewportWidth
        viewportHeight = state.viewportHeight
        isFlipped = state.isFlipped
        invalidate()
    }

    fun showMove(uciMove: String?, state: ChessBoardState) {
        moveUci = uciMove?.takeIf { it.length >= 4 && it != "(none)" }
        boardRect = state.rect
        viewportWidth = state.viewportWidth
        viewportHeight = state.viewportHeight
        isFlipped = state.isFlipped
        invalidate()
    }

    fun clearArrow() {
        if (moveUci != null) {
            moveUci = null
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val uci = moveUci ?: return
        val rect = boardRect ?: return
        if (viewportWidth <= 0f || viewportHeight <= 0f || rect.width <= 0f || rect.height <= 0f) return

        val from = parseSquare(uci.substring(0, 2)) ?: return
        val to = parseSquare(uci.substring(2, 4)) ?: return

        val scaleX = width.toFloat() / viewportWidth
        val scaleY = height.toFloat() / viewportHeight

        val start = squareCenterToPx(from.first, from.second, rect, scaleX, scaleY)
        val end = squareCenterToPx(to.first, to.second, rect, scaleX, scaleY)

        val dx = end.x - start.x
        val dy = end.y - start.y
        val len = hypot(dx, dy)
        if (len < 8f) return

        val sqSize = (rect.width * scaleX) / 8f
        val shaftHalf = (sqSize * 0.14f).coerceIn(5f, 18f)
        val headHalf = (sqSize * 0.34f).coerceIn(13f, 40f)
        val headLen = (sqSize * 0.48f).coerceIn(18f, 54f).coerceAtMost(len * 0.65f)
        outlinePaint.strokeWidth = (sqSize * 0.065f).coerceIn(2.5f, 6f)

        val angle = atan2(dy, dx)
        val cosA = cos(angle)
        val sinA = sin(angle)

        // Unit normal perpendicular to arrow direction
        val nx = -sinA
        val ny = cosA

        // Slightly shorten tip so it sits cleanly inside destination square
        val tipX = end.x - cosA * (sqSize * 0.06f)
        val tipY = end.y - sinA * (sqSize * 0.06f)
        val baseX = tipX - cosA * headLen
        val baseY = tipY - sinA * headLen

        arrowPath.reset()
        // Start left corner
        arrowPath.moveTo(start.x + nx * shaftHalf, start.y + ny * shaftHalf)
        // Shaft to head base (left)
        arrowPath.lineTo(baseX + nx * shaftHalf, baseY + ny * shaftHalf)
        // Head flare (left)
        arrowPath.lineTo(baseX + nx * headHalf, baseY + ny * headHalf)
        // Arrow tip
        arrowPath.lineTo(tipX, tipY)
        // Head flare (right)
        arrowPath.lineTo(baseX - nx * headHalf, baseY - ny * headHalf)
        // Shaft to head base (right)
        arrowPath.lineTo(baseX - nx * shaftHalf, baseY - ny * shaftHalf)
        // Start right corner
        arrowPath.lineTo(start.x - nx * shaftHalf, start.y - ny * shaftHalf)
        arrowPath.close()

        canvas.drawPath(arrowPath, fillPaint)
        canvas.drawPath(arrowPath, outlinePaint)
    }

    private fun parseSquare(sq: String): Pair<Int, Int>? {
        if (sq.length != 2) return null
        val file = (sq[0].lowercaseChar() - 'a') + 1
        val rank = sq[1] - '0'
        if (file !in 1..8 || rank !in 1..8) return null
        return file to rank
    }

    private fun squareCenterToPx(
        file: Int,
        rank: Int,
        rect: BoardRect,
        scaleX: Float,
        scaleY: Float
    ): PointF {
        val col = if (isFlipped) 8 - file else file - 1
        val row = if (isFlipped) rank - 1 else 8 - rank

        val sqW = rect.width / 8f
        val sqH = rect.height / 8f

        val cssX = rect.left + (col + 0.5f) * sqW
        val cssY = rect.top + (row + 0.5f) * sqH
        return PointF(cssX * scaleX, cssY * scaleY)
    }
}
