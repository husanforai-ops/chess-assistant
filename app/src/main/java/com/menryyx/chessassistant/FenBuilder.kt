package com.menryyx.chessassistant

object FenBuilder {

    /**
     * Converts a validated ChessBoardState into a FEN string.
     * Returns null if the board state is incomplete or invalid (e.g. missing kings, >32 pieces).
     */
    fun build(state: ChessBoardState): String? {
        if (!state.boardFound || state.pieces.size > 32) return null

        val grid = Array(8) { Array<Char?>(8) { null } }
        var whiteKings = 0
        var blackKings = 0

        for (p in state.pieces) {
            if (p.file !in 1..8 || p.rank !in 1..8) return null
            val fenChar = pieceCodeToFenChar(p.code) ?: return null
            val row = 8 - p.rank
            val col = p.file - 1
            if (grid[row][col] != null) return null // overlapping pieces
            grid[row][col] = fenChar
            if (fenChar == 'K') whiteKings++
            if (fenChar == 'k') blackKings++
        }

        if (whiteKings != 1 || blackKings != 1) return null

        val ranks = StringBuilder()
        for (row in 0 until 8) {
            var emptyCount = 0
            for (col in 0 until 8) {
                val c = grid[row][col]
                if (c == null) {
                    emptyCount++
                } else {
                    if (emptyCount > 0) {
                        ranks.append(emptyCount)
                        emptyCount = 0
                    }
                    ranks.append(c)
                }
            }
            if (emptyCount > 0) ranks.append(emptyCount)
            if (row < 7) ranks.append('/')
        }

        val turn = if (state.sideToMove == 'b') 'b' else 'w'
        // Conservative defaults for castling/en-passant/clocks when scraped purely from DOM.
        return "$ranks $turn - - 0 1"
    }

    private fun pieceCodeToFenChar(code: String): Char? {
        if (code.length != 2) return null
        val color = code[0].lowercaseChar()
        val type = code[1].lowercaseChar()
        if (type !in "pnbrqk") return null
        return when (color) {
            'w' -> type.uppercaseChar()
            'b' -> type
            else -> null
        }
    }
}
