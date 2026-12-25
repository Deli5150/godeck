package com.godeck.launcher.data

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@Serializable
private data class GtGame(
    val name: String = "",
    val image: String? = null,
    val lastPlayed: String? = null,
    val score: String? = null,
    val unlocked: Int? = null,
    val percent: String? = null,
)

@Serializable
private data class GtPage(
    val found: Boolean = false,
    val name: String? = null,
    val avatar: String? = null,
    val gamerscore: String? = null,
    val gamesPlayed: String? = null,
    val games: List<GtGame> = emptyList(),
    val historyPrivate: Boolean = false,
    val error: String? = null,
)

/**
 * Your Xbox gamertag's public page on xboxgamertag.com: gamerscore, games played and how far
 * you are in each. No Xbox Live API and no sign-in, only your gamertag. The site checks for
 * bots the way browsers pass by themselves, so it's read in a hidden WebView kept invisibly
 * behind GoDeck's screen.
 */
@SuppressLint("SetJavaScriptEnabled")
object XboxGamertag {
    private const val SITE = "https://xboxgamertag.com"
    private const val UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private val main = Handler(Looper.getMainLooper())
    private val ids = AtomicInteger()
    private var host: WeakReference<Activity>? = null
    private var web: WebView? = null
    @Volatile private var waiting: Pair<Int, (String) -> Unit>? = null
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val release = Runnable {
        web?.let { (it.parent as? android.view.ViewGroup)?.removeView(it); it.destroy() }
        web = null
    }

    fun attach(activity: Activity) { host = WeakReference(activity) }
    fun detach(activity: Activity) { if (host?.get() === activity) { host = null; main.post(release) } }

    private object Bridge {
        @JavascriptInterface
        fun done(id: Int, result: String) {
            val w = waiting
            if (w != null && w.first == id) { waiting = null; w.second(result) }
        }
    }

    /** The page's address for [gamertag]. Spaces stay spaces: the dashed form can leave out the game history. */
    fun pageUrl(gamertag: String) = "$SITE/search/" + android.net.Uri.encode(gamertag.trim())

    suspend fun load(gamertag: String): PlatformCard = withContext(Dispatchers.IO) {
        if (gamertag.isBlank()) throw ProfileException("Enter your Xbox gamertag.")
        val p = read(pageUrl(gamertag))
        p.error?.let { throw ProfileException(it) }
        if (!p.found) throw ProfileException("Couldn't find the gamertag \"$gamertag\" on xboxgamertag.com.")
        PlatformCard(
            source = "Xbox",
            name = p.name ?: gamertag,
            avatar = p.avatar,
            stats = buildList {
                p.gamerscore?.let { add("Gamerscore" to it) }
                p.gamesPlayed?.takeIf { it != "0" || p.games.isNotEmpty() }?.let { add("Games played" to it) }
            },
            games = p.games.take(12).map { g ->
                val score = g.score?.split('/')?.map { it.trim().replace(",", "") }
                PlatformGame(
                    name = g.name,
                    image = g.image,
                    achieved = g.unlocked,
                    detail = listOfNotNull(
                        g.lastPlayed,
                        score?.takeIf { it.size == 2 }?.let { "${it[0]} / ${it[1]} G" },
                        g.percent?.takeIf { it.isNotBlank() }?.let { "$it complete" },
                    ).joinToString(" · ").ifBlank { null },
                )
            },
            achievements = emptyList(),
            note = if (p.historyPrivate && p.games.isEmpty()) "Your game history is private on Xbox, so only your gamerscore shows. Set \"Game and app history\" to Everyone in your Xbox privacy settings to show your games." else null,
        )
    }

    private fun read(url: String): GtPage {
        val latch = CountDownLatch(1)
        var out: String? = null
        val id = ids.incrementAndGet()
        waiting = id to { r: String -> out = r; latch.countDown() }
        main.post {
            main.removeCallbacks(release)
            val w = web ?: create().also { web = it }
            w.tag = id
            w.loadUrl(url)
        }
        val ok = latch.await(40, TimeUnit.SECONDS)
        waiting = null
        main.post { main.removeCallbacks(release); main.postDelayed(release, 60_000L) }
        if (!ok) throw ProfileException("xboxgamertag.com didn't answer in time. Try again later.")
        return json.decodeFromString(GtPage.serializer(), out ?: "{}")
    }

    private fun create(): WebView = WebView(host?.get() ?: throw ProfileException("GoDeck isn't on screen.")).apply {
        alpha = 0f
        isFocusable = false
        isFocusableInTouchMode = false
        importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        host?.get()?.findViewById<android.view.ViewGroup>(android.R.id.content)
            ?.addView(this, 0, android.widget.FrameLayout.LayoutParams(1280, 800))
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.blockNetworkImage = true
        settings.userAgentString = UA
        if (parent == null) layout(0, 0, 1280, 800)
        addJavascriptInterface(Bridge, "GoDeckGt")
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                val id = view.tag as? Int ?: return
                view.evaluateJavascript(script(id), null)
            }
        }
    }

    /** Waits out the bot check (which reloads the page), then reads the gamertag page. */
    private fun script(id: Int) = """
        (async () => {
          const report = (o) => GoDeckGt.done($id, JSON.stringify(o));
          const sleep = (ms) => new Promise(r => setTimeout(r, ms));
          try {
            const checking = () => /just a moment|checking|verify|attention required/i.test(document.title);
            for (let i = 0; i < 30 && checking(); i++) await sleep(500);
            if (checking()) return; // the check reloads the page; this runs again then
            for (let i = 0; i < 10 && !document.querySelector('h1'); i++) await sleep(300);
            // The game history fills in after the page loads.
            const priv = () => /game history set to private/i.test(document.body.innerText);
            for (let i = 0; i < 16 && document.querySelector('h1') && !document.querySelector('.game-card') && !priv(); i++) await sleep(500);
            const h1 = document.querySelector('h1');
            const details = {};
            document.querySelectorAll('.profile-detail-item').forEach(d => {
              const label = (d.querySelector('span')?.textContent || '').trim();
              details[label] = d.textContent.replace(label, '').trim();
            });
            if (!h1 || !Object.keys(details).length) {
              if (/403|forbidden|denied|blocked/i.test(document.title)) report({ error: 'xboxgamertag.com turned GoDeck away. Try again later.' });
              else report({ found: false });
              return;
            }
            const unproxy = (u) => {
              if (!u) return null;
              try { return new URL(u, location.href).href; } catch (e) { return u; }
            };
            const avatar = [...document.images].map(i => i.getAttribute('src')).find(s => s && s.includes('xboxlive.com'));
            const games = [...document.querySelectorAll('.game-card')].map(c => {
              const rows = {};
              c.querySelectorAll('.row').forEach(r => {
                const k = (r.querySelector('.badge')?.textContent || '').trim();
                const v = (r.querySelector('.font-weight-bold')?.textContent || '').trim();
                if (k) rows[k] = v;
              });
              const bg = (c.querySelector('.game-card-cover')?.getAttribute('style') || '').match(/url\(['"]?([^'")]+)/);
              const title = c.querySelector('h3 a') || c.querySelector('h3');
              const name = [...title.childNodes].filter(n => n.nodeType === 3).map(n => n.textContent).join('').trim() || title.textContent.trim();
              const p = [...c.querySelectorAll('p')].map(x => x.textContent.trim());
              return {
                name,
                image: bg ? unproxy(bg[1]) : null,
                lastPlayed: p.find(t => /^Last played/i.test(t)) || null,
                score: rows['Gamerscore'] || null,
                unlocked: parseInt(rows['Achievements']) || null,
                percent: (c.querySelector('.progress-bar')?.textContent || '').trim() || null,
              };
            }).filter(g => g.name);
            report({ found: true, name: h1.textContent.trim(), avatar: unproxy(avatar),
                     gamerscore: details['Gamerscore'] || null, gamesPlayed: details['Games Played'] || null, games,
                     historyPrivate: /game history set to private/i.test(document.body.innerText) });
          } catch (e) { report({ error: String(e) }); }
        })();
    """.trimIndent()
}
