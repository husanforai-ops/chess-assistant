package com.menryyx.chessassistant

data class BoardRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)

data class PiecePlacement(
    val code: String, // e.g. "wp", "bk", "wn"
    val file: Int,    // 1..8 (a..h)
    val rank: Int     // 1..8 (1..8)
)

data class ChessBoardState(
    val boardFound: Boolean,
    val gameOver: Boolean,
    val isFlipped: Boolean,
    val sideToMove: Char, // 'w' or 'b'
    val viewportWidth: Float,
    val viewportHeight: Float,
    val rect: BoardRect?,
    val pieces: List<PiecePlacement>,
    val error: String? = null
) {
    fun isRectVisible(): Boolean {
        val r = rect ?: return false
        return r.width > 16f && r.height > 16f && viewportWidth > 0f && viewportHeight > 0f
    }

    fun positionSignature(): String {
        val sorted = pieces.sortedWith(compareBy({ it.rank }, { it.file }, { it.code }))
            .joinToString(",") { "${it.code}@${it.file}${it.rank}" }
        return "$sideToMove|$isFlipped|$gameOver|$sorted"
    }
}

data class EngineResult(
    val bestMoveUci: String?,
    val scoreText: String?,
    val isGameOver: Boolean = false
)
