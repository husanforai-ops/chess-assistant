package com.menryyx.chessassistant

import android.webkit.JavascriptInterface
import org.json.JSONObject

class ChessJsBridge(
    private val onBoardState: (ChessBoardState) -> Unit
) {

    @JavascriptInterface
    fun onSnapshot(json: String) {
        try {
            val obj = JSONObject(json)
            val boardFound = obj.optBoolean("boardFound", false)
            val gameOver = obj.optBoolean("gameOver", false)
            val isFlipped = obj.optBoolean("isFlipped", false)
            val sideStr = obj.optString("sideToMove", "w")
            val sideToMove = if (sideStr.startsWith("b", ignoreCase = true)) 'b' else 'w'
            val vw = obj.optDouble("viewportWidth", 0.0).toFloat()
            val vh = obj.optDouble("viewportHeight", 0.0).toFloat()
            val error = obj.optString("error", "").takeIf { it.isNotBlank() }

            val rectObj = obj.optJSONObject("rect")
            val rect = if (rectObj != null) {
                BoardRect(
                    left = rectObj.optDouble("left", 0.0).toFloat(),
                    top = rectObj.optDouble("top", 0.0).toFloat(),
                    width = rectObj.optDouble("width", 0.0).toFloat(),
                    height = rectObj.optDouble("height", 0.0).toFloat()
                )
            } else {
                null
            }

            val pieces = mutableListOf<PiecePlacement>()
            val arr = obj.optJSONArray("pieces")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val p = arr.optJSONObject(i) ?: continue
                    val code = p.optString("code", "")
                    val file = p.optInt("file", -1)
                    val rank = p.optInt("rank", -1)
                    if (code.length == 2 && file in 1..8 && rank in 1..8) {
                        pieces.add(PiecePlacement(code, file, rank))
                    }
                }
            }

            onBoardState(
                ChessBoardState(
                    boardFound = boardFound,
                    gameOver = gameOver,
                    isFlipped = isFlipped,
                    sideToMove = sideToMove,
                    viewportWidth = vw,
                    viewportHeight = vh,
                    rect = rect,
                    pieces = pieces,
                    error = error
                )
            )
        } catch (e: Exception) {
            onBoardState(
                ChessBoardState(
                    boardFound = false,
                    gameOver = false,
                    isFlipped = false,
                    sideToMove = 'w',
                    viewportWidth = 0f,
                    viewportHeight = 0f,
                    rect = null,
                    pieces = emptyList(),
                    error = "Failed to parse board snapshot"
                )
            )
        }
    }

    companion object {
        /**
         * Read-only DOM scraper for chess.com WebView.
         * Reports board visibility, bounding rect, orientation, pieces, and game-over state.
         */
        val SCRAPER_JS: String = """
            (function() {
              function findBoard() {
                return document.querySelector('wc-chess-board') ||
                       document.querySelector('chess-board') ||
                       document.querySelector('.board');
              }

              function detectGameOver() {
                return Boolean(
                  document.querySelector('.game-over-modal-content') ||
                  document.querySelector('.board-modal-container-container') ||
                  document.querySelector('[data-cy="game-over-modal"]')
                );
              }

              function inferSideToMove() {
                var moves = document.querySelectorAll('.main-line-row .node, [data-ply]');
                if (moves && moves.length > 0) {
                  return (moves.length % 2 === 0) ? 'w' : 'b';
                }
                return 'w';
              }

              function buildSnapshot() {
                var board = findBoard();
                var vw = window.innerWidth || document.documentElement.clientWidth || 0;
                var vh = window.innerHeight || document.documentElement.clientHeight || 0;

                if (!board) {
                  return {
                    boardFound: false,
                    gameOver: false,
                    isFlipped: false,
                    sideToMove: 'w',
                    viewportWidth: vw,
                    viewportHeight: vh,
                    rect: null,
                    pieces: []
                  };
                }

                var r = board.getBoundingClientRect();
                var isFlipped = board.classList.contains('flipped');
                var pieceEls = board.querySelectorAll('.piece');
                var pieces = [];

                for (var i = 0; i < pieceEls.length; i++) {
                  var cls = pieceEls[i].className || '';
                  var tokens = cls.split(/\s+/);
                  var code = null;
                  var file = -1;
                  var rank = -1;
                  for (var j = 0; j < tokens.length; j++) {
                    var t = tokens[j];
                    if (/^[wb][pnbrqk]$/.test(t)) {
                      code = t;
                    } else if (/^square-[1-8][1-8]$/.test(t)) {
                      file = parseInt(t.charAt(7), 10);
                      rank = parseInt(t.charAt(8), 10);
                    }
                  }
                  if (code && file >= 1 && rank >= 1) {
                    pieces.push({ code: code, file: file, rank: rank });
                  }
                }

                return {
                  boardFound: true,
                  gameOver: detectGameOver(),
                  isFlipped: isFlipped,
                  sideToMove: inferSideToMove(),
                  viewportWidth: vw,
                  viewportHeight: vh,
                  rect: { left: r.left, top: r.top, width: r.width, height: r.height },
                  pieces: pieces
                };
              }

              window.__menryyxSnapshot = function() {
                try {
                  if (window.AndroidBridge && window.AndroidBridge.onSnapshot) {
                    window.AndroidBridge.onSnapshot(JSON.stringify(buildSnapshot()));
                  }
                } catch (e) {}
              };

              if (!window.__menryyxInstalled) {
                window.__menryyxInstalled = true;
                var timer = null;
                function schedule() {
                  if (timer) clearTimeout(timer);
                  timer = setTimeout(window.__menryyxSnapshot, 80);
                }
                var observer = new MutationObserver(schedule);
                observer.observe(document.documentElement, { childList: true, subtree: true, attributes: true });
                window.addEventListener('scroll', schedule, { passive: true });
                window.addEventListener('resize', schedule, { passive: true });
              }

              window.__menryyxSnapshot();
            })();
        """.trimIndent()
    }
}
