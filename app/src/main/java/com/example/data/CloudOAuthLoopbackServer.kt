package com.example.data

import android.net.Uri
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * RFC 8252 loopback HTTP callback server bound strictly to 127.0.0.1.
 * Prefers deterministic port 8765 (with automatic fallback to an ephemeral port if busy) so it
 * works with both Google Desktop App clients (any loopback port) and Web OAuth clients with
 * http://127.0.0.1:8765/oauth2callback registered.
 * Supports both authorization-code callbacks (?code=...&state=...) and client-side fragment
 * callbacks (#access_token=...&state=...) via an automatic local fragment bridge.
 */
class CloudOAuthLoopbackServer(
    private val preferredPort: Int = DEFAULT_LOOPBACK_PORT,
    private val onCallbackReceived: (Uri) -> Unit
) {
    private var serverSocket: ServerSocket? = null
    private var workerThread: Thread? = null
    private val running = AtomicBoolean(false)

    @Volatile
    var redirectUri: String = ""
        private set

    fun start(timeoutMs: Int = 180_000): String {
        stop()
        val loopbackAddr = InetAddress.getByName("127.0.0.1")
        val sock = runCatching {
            ServerSocket(preferredPort, 4, loopbackAddr)
        }.getOrElse {
            ServerSocket(0, 4, loopbackAddr)
        }.apply {
            soTimeout = timeoutMs
        }
        serverSocket = sock
        running.set(true)
        val uri = "http://127.0.0.1:${sock.localPort}/oauth2callback"
        redirectUri = uri

        workerThread = Thread({
            val deadline = System.currentTimeMillis() + timeoutMs
            try {
                while (running.get() && !sock.isClosed && System.currentTimeMillis() < deadline) {
                    val client = try {
                        sock.accept()
                    } catch (_: SocketTimeoutException) {
                        break
                    } catch (_: Exception) {
                        break
                    }
                    val handled = handleClient(client, sock.localPort)
                    if (handled) break
                }
            } finally {
                stop()
            }
        }, "cloud-oauth-loopback").apply {
            isDaemon = true
            start()
        }
        return uri
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        workerThread = null
    }

    private fun handleClient(
        socket: Socket,
        port: Int
    ): Boolean {
        return try {
            socket.soTimeout = 5_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine().orEmpty()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
            }
            val parts = requestLine.split(' ')
            val target = parts.getOrNull(1).orEmpty()

            if (!target.startsWith("/oauth2callback")) {
                writeHttpResponse(
                    socket,
                    status = "404 Not Found",
                    contentType = "text/plain; charset=utf-8",
                    body = "Not found"
                )
                return false
            }

            val fullUri = Uri.parse("http://127.0.0.1:$port$target")
            val hasCode = !fullUri.getQueryParameter("code").isNullOrBlank()
            val hasToken = !fullUri.getQueryParameter("access_token").isNullOrBlank()
            val hasError = !fullUri.getQueryParameter("error").isNullOrBlank()

            // For response_type=token, Google appends #access_token=... in the browser fragment,
            // which is not sent in the initial HTTP request line. Serve a tiny bridge page that
            // forwards window.location.hash to /oauth2callback/fragment?... on this same loopback socket.
            if (!hasCode && !hasToken && !hasError && !target.startsWith("/oauth2callback/fragment")) {
                writeHttpResponse(
                    socket,
                    status = "200 OK",
                    contentType = "text/html; charset=utf-8",
                    body = buildFragmentBridgeHtml()
                )
                return false
            }

            val html = buildReturnHtml(hasError)
            writeHttpResponse(
                socket,
                status = "200 OK",
                contentType = "text/html; charset=utf-8",
                body = html
            )
            onCallbackReceived(fullUri)
            true
        } catch (_: Exception) {
            false
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun writeHttpResponse(
        socket: Socket,
        status: String,
        contentType: String,
        body: String
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 ").append(status).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(bytes.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        val out = socket.getOutputStream()
        out.write(headers.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }

    private fun buildFragmentBridgeHtml(): String = """
        <!DOCTYPE html>
        <html>
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1" />
          <title>Completing sign-in...</title>
          <script>
            (function() {
              var hash = window.location.hash || "";
              if (hash.length > 1) {
                window.location.replace("/oauth2callback/fragment?" + hash.substring(1));
              } else {
                window.location.replace("/oauth2callback/fragment?error=missing_token");
              }
            })();
          </script>
        </head>
        <body><p>Completing sign-in...</p></body>
        </html>
    """.trimIndent()

    private fun buildReturnHtml(hasError: Boolean): String {
        val title = if (hasError) "Sign-in cancelled" else "Connected to Ex.plorer"
        val msg = if (hasError) {
            "Authorization was cancelled or denied. You can close this tab and return to Ex.plorer."
        } else {
            "Authorization received. Returning you to Ex.plorer now..."
        }
        val deepLink = "${CloudOAuthHelper.REDIRECT_URI}?loopback=1"
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <title>$title</title>
              <style>
                body { font-family: system-ui, -apple-system, sans-serif; padding: 32px 20px; text-align: center; background: #f8fafc; color: #0f172a; }
                .card { max-width: 420px; margin: 40px auto; padding: 24px; background: #fff; border-radius: 16px; box-shadow: 0 4px 20px rgba(0,0,0,0.08); }
                a.btn { display: inline-block; margin-top: 16px; padding: 12px 20px; background: #1a73e8; color: #fff; text-decoration: none; border-radius: 10px; font-weight: 600; }
              </style>
              <script>
                setTimeout(function() { window.location.href = "$deepLink"; }, 250);
              </script>
            </head>
            <body>
              <div class="card">
                <h2>$title</h2>
                <p>$msg</p>
                <a class="btn" href="$deepLink">Return to Ex.plorer</a>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    companion object {
        const val DEFAULT_LOOPBACK_PORT = 8765
    }
}
