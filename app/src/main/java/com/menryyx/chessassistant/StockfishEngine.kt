package com.menryyx.chessassistant

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter

/**
 * UCI wrapper for a bundled Stockfish binary (libstockfish.so in jniLibs/arm64-v8a).
 * Works with Stockfish 19 or any standard UCI Stockfish ARM64 build.
 */
class StockfishEngine(private val context: Context) {

    private var process: Process? = null
    private var reader: BufferedReader? = null
    private var writer: BufferedWriter? = null
    private val mutex = Mutex()

    @Volatile
    private var isInitialized = false

    suspend fun start(): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (isInitialized && process?.isAlive == true) {
                return@withContext Result.success(Unit)
            }
            shutdownLocked()

            val binary = File(context.applicationInfo.nativeLibraryDir, "libstockfish.so")
            if (!binary.exists() || !binary.canExecute()) {
                return@withContext Result.failure(
                    IllegalStateException("Stockfish binary missing (jniLibs/arm64-v8a/libstockfish.so)")
                )
            }

            return@withContext try {
                val pb = ProcessBuilder(binary.absolutePath).redirectErrorStream(true)
                val proc = pb.start()
                process = proc
                reader = BufferedReader(InputStreamReader(proc.inputStream))
                writer = BufferedWriter(OutputStreamWriter(proc.outputStream))

                sendLocked("uci")
                val uciOk = readUntilLocked("uciok", maxLines = 400)
                if (!uciOk) {
                    shutdownLocked()
                    return@withContext Result.failure(IllegalStateException("Stockfish did not reply uciok"))
                }

                sendLocked("setoption name Threads value 2")
                sendLocked("setoption name Hash value 32")
                sendLocked("isready")
                val readyOk = readUntilLocked("readyok", maxLines = 100)
                if (!readyOk) {
                    shutdownLocked()
                    return@withContext Result.failure(IllegalStateException("Stockfish did not reply readyok"))
                }

                isInitialized = true
                Result.success(Unit)
            } catch (e: Exception) {
                shutdownLocked()
                Result.failure(e)
            }
        }
    }

    suspend fun analyzeFen(fen: String, moveTimeMs: Int = 750): Result<EngineResult> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (!isInitialized || process?.isAlive != true) {
                    return@withContext Result.failure(IllegalStateException("Stockfish is not running"))
                }

                return@withContext try {
                    sendLocked("stop")
                    sendLocked("position fen $fen")
                    sendLocked("go movetime $moveTimeMs")

                    var bestMove: String? = null
                    var lastScore: String? = null
                    val r = reader ?: return@withContext Result.failure(
                        IllegalStateException("Engine reader unavailable")
                    )

                    var lines = 0
                    while (lines < 5000) {
                        val line = r.readLine() ?: break
                        lines++
                        if (line.startsWith("info ")) {
                            parseScore(line)?.let { lastScore = it }
                        } else if (line.startsWith("bestmove ")) {
                            val parts = line.split(' ')
                            bestMove = parts.getOrNull(1)
                            break
                        }
                    }

                    if (bestMove == null) {
                        Result.failure(IllegalStateException("No bestmove received"))
                    } else if (bestMove == "(none)") {
                        Result.success(EngineResult(null, "Game over", isGameOver = true))
                    } else {
                        Result.success(EngineResult(bestMove, lastScore, isGameOver = false))
                    }
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
        }

    fun stopSearch() {
        try {
            if (process?.isAlive == true) {
                writer?.apply {
                    write("stop\n")
                    flush()
                }
            }
        } catch (_: Exception) {
            // Ignore write errors during stop.
        }
    }

    fun shutdown() {
        try {
            if (process?.isAlive == true) {
                writer?.apply {
                    write("quit\n")
                    flush()
                }
            }
        } catch (_: Exception) {
            // Ignore.
        }
        shutdownLocked()
    }

    private fun shutdownLocked() {
        isInitialized = false
        try {
            reader?.close()
        } catch (_: Exception) {
        }
        try {
            writer?.close()
        } catch (_: Exception) {
        }
        try {
            process?.destroy()
        } catch (_: Exception) {
        }
        reader = null
        writer = null
        process = null
    }

    private fun sendLocked(cmd: String) {
        val w = writer ?: throw IllegalStateException("Engine writer unavailable")
        w.write(cmd)
        w.newLine()
        w.flush()
    }

    private fun readUntilLocked(token: String, maxLines: Int): Boolean {
        val r = reader ?: return false
        for (i in 0 until maxLines) {
            val line = r.readLine() ?: return false
            if (line.trim() == token) return true
        }
        return false
    }

    private fun parseScore(infoLine: String): String? {
        val parts = infoLine.split(' ')
        val idx = parts.indexOf("score")
        if (idx == -1 || idx + 2 >= parts.size) return null
        val type = parts[idx + 1]
        val value = parts[idx + 2].toIntOrNull() ?: return null
        return when (type) {
            "cp" -> String.format("%+.2f", value / 100.0)
            "mate" -> if (value >= 0) "M$value" else "-M${-value}"
            else -> null
        }
    }
}
