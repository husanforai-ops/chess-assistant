package com.menryyx.chessassistant

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var arrowOverlay: ArrowOverlayView
    private lateinit var statusMessageText: TextView
    private lateinit var toggleButton: Button

    private lateinit var engine: StockfishEngine
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var analysisEnabled = false
    private var analysisJob: Job? = null
    private var lastSignature: String? = null
    private var pageLoaded = false
    private var waitingForManualCheck = false
    private val requestGen = AtomicInteger(0)

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.chessWebView)
        arrowOverlay = findViewById(R.id.arrowOverlay)
        statusMessageText = findViewById(R.id.statusMessageText)
        toggleButton = findViewById(R.id.toggleAnalysisButton)

        engine = StockfishEngine(this)

        setupWebView()
        setupToggleButton()

        setStatus("Loading chess.com...")
        webView.loadUrl("https://www.chess.com/")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val settings: WebSettings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

        webView.addJavascriptInterface(
            ChessJsBridge { state ->
                runOnUiThread { handleBoardState(state) }
            },
            "AndroidBridge"
        )

        webView.webChromeClient = WebChromeClient()
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                pageLoaded = false
                lastSignature = null
                requestGen.incrementAndGet()
                analysisJob?.cancel()
                engine.stopSearch()
                arrowOverlay.clearArrow()
                if (analysisEnabled) {
                    setStatus("Navigating — checking for board...")
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                pageLoaded = true
                webView.evaluateJavascript(ChessJsBridge.SCRAPER_JS, null)
                if (!analysisEnabled) {
                    setStatus(getString(R.string.status_idle))
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    setStatus("Error loading page")
                    disableAnalysis("Page load error — analysis stopped")
                }
            }
        }
    }

    private fun setupToggleButton() {
        updateButtonUi()
        toggleButton.setOnClickListener {
            if (analysisEnabled) {
                disableAnalysis(getString(R.string.status_idle))
            } else {
                enableAnalysis()
            }
        }
    }

    private fun enableAnalysis() {
        if (!pageLoaded) {
            setStatus("Error: page is still loading")
            return
        }

        analysisEnabled = true
        waitingForManualCheck = true
        lastSignature = null
        updateButtonUi()
        setStatus("Checking for chess board...")

        // Re-inject scraper and immediately request a snapshot.
        webView.evaluateJavascript(ChessJsBridge.SCRAPER_JS, null)
    }

    private fun disableAnalysis(message: String) {
        analysisEnabled = false
        waitingForManualCheck = false
        lastSignature = null
        requestGen.incrementAndGet()
        analysisJob?.cancel()
        engine.stopSearch()
        arrowOverlay.clearArrow()
        updateButtonUi()
        setStatus(message)
    }

    private fun handleBoardState(state: ChessBoardState) {
        if (state.error != null) {
            arrowOverlay.clearArrow()
            if (analysisEnabled) {
                disableAnalysis("Error: ${state.error}")
            }
            return
        }

        if (!analysisEnabled) {
            return
        }

        // 1. No board on page -> automatically report error & disable
        if (!state.boardFound) {
            disableAnalysis("Error: no chess board detected on this page")
            return
        }

        // 2. Board hidden / zero size
        if (!state.isRectVisible()) {
            arrowOverlay.clearArrow()
            if (waitingForManualCheck) {
                disableAnalysis("Error: board is not visible")
            } else {
                setStatus("Board is not visible")
            }
            return
        }

        // 3. Game over modal detected
        if (state.gameOver) {
            arrowOverlay.clearArrow()
            disableAnalysis("Game over — no moves to analyze")
            return
        }

        waitingForManualCheck = false
        arrowOverlay.updateGeometry(state)

        // Avoid re-running Stockfish if only scroll/resize changed
        val sig = state.positionSignature()
        if (sig == lastSignature) {
            return
        }
        lastSignature = sig

        // 4. Build and validate FEN
        val fen = FenBuilder.build(state)
        if (fen == null) {
            arrowOverlay.clearArrow()
            setStatus("Error: could not read board position")
            return
        }

        // 5. Run Stockfish analysis with generation guard against stale results
        val gen = requestGen.incrementAndGet()
        analysisJob?.cancel()
        setStatus("Analyzing...")

        analysisJob = uiScope.launch {
            val startRes = engine.start()
            if (startRes.isFailure) {
                if (gen == requestGen.get()) {
                    val reason = startRes.exceptionOrNull()?.message ?: "engine failed to start"
                    disableAnalysis("Error: $reason")
                }
                return@launch
            }

            val result = engine.analyzeFen(fen, moveTimeMs = 750)
            if (gen != requestGen.get() || !analysisEnabled) return@launch

            result.onSuccess { engineRes ->
                if (engineRes.isGameOver || engineRes.bestMoveUci == null) {
                    arrowOverlay.clearArrow()
                    disableAnalysis("Game over — no legal moves")
                } else {
                    val move = engineRes.bestMoveUci
                    val from = move.take(2)
                    val to = move.drop(2).take(2)
                    val eval = engineRes.scoreText?.let { " ($it)" } ?: ""
                    arrowOverlay.showMove(move, state)
                    setStatus("Best: $from → $to$eval")
                }
            }.onFailure { err ->
                arrowOverlay.clearArrow()
                setStatus("Error: ${err.message ?: "analysis failed"}")
            }
        }
    }

    private fun updateButtonUi() {
        if (analysisEnabled) {
            toggleButton.text = getString(R.string.analysis_on)
            toggleButton.background = ContextCompat.getDrawable(this, R.drawable.bg_bw_button_on)
            toggleButton.setTextColor(Color.BLACK)
        } else {
            toggleButton.text = getString(R.string.analysis_off)
            toggleButton.background = ContextCompat.getDrawable(this, R.drawable.bg_bw_button_off)
            toggleButton.setTextColor(Color.WHITE)
        }
    }

    private fun setStatus(text: String) {
        statusMessageText.text = text
    }

    override fun onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        requestGen.incrementAndGet()
        analysisJob?.cancel()
        uiScope.cancel()
        engine.shutdown()
        webView.destroy()
        super.onDestroy()
    }
}
