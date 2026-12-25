package com.godeck.launcher.data.community

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Reddit's website asked for a human check (and no mirror could stand in). */
class RedditCaptchaException : Exception("Reddit asked for a human check")

@Serializable
internal data class WebPost(
    val id: String = "",
    val type: String? = null,
    val href: String? = null,
    val title: String = "",
    val author: String? = null,
    val permalink: String? = null,
    val nsfw: Boolean = false,
    val flair: String? = null,
    val imgs: List<String> = emptyList(),
    /** Every image of a gallery post, full size. */
    val gallery: List<String> = emptyList(),
    val video: String? = null,
    val poster: String? = null,
)

@Serializable
private data class WebResult(
    val posts: List<WebPost> = emptyList(),
    val next: String? = null,
    val error: String? = null,
)

/**
 * Reads a subreddit from the web the way a browser does, in a hidden WebView (Android's
 * built-in browser engine) kept invisibly behind GoDeck's UI. Used when the archive is down and
 * Reddit refuses GoDeck's plain requests.
 *
 * 1. Reddit's own site: the subreddit page, then the post pages its infinite scroll loads.
 * 2. When Reddit asks for its "I'm not a robot" check (it does on networks it distrusts, and that
 *    check needs a person), public Redlib mirrors of Reddit. Their bot check (Anubis) is an
 *    automatic proof-of-work any browser passes by itself. The mirror that worked is tried first
 *    next time.
 *
 * Cursors: "wb:<Reddit page path>" or "rl:<mirror page URL>".
 */
@SuppressLint("SetJavaScriptEnabled")
internal object RedditWeb {
    private const val TAG = "GoDeckRedditWeb"
    private const val HOME = "https://www.reddit.com"
    private const val IDLE_MS = 90_000L
    /** Reddit asked for its human check: go straight to the mirrors for this long. */
    private const val REDDIT_PAUSE_MS = 60L * 60 * 1000
    private const val MIRRORS_PER_LOAD = 4
    const val UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    /** Redlib instances known to be up; the public list adds to these. */
    private val KNOWN_MIRRORS = listOf(
        "https://redlib.hbubli.cc", "https://redlib.privadency.com", "https://redlib.utilibre.org",
        "https://redlib.nadeko.net", "https://redlib.cow.rip", "https://redlib.tiekoetter.com", "https://safereddit.com",
    )
    private const val MIRROR_LIST_URL = "https://raw.githubusercontent.com/redlib-org/redlib-instances/main/instances.json"

    private lateinit var app: Context
    private val prefs by lazy { app.getSharedPreferences("reddit_web", Context.MODE_PRIVATE) }
    private val main = Handler(Looper.getMainLooper())
    private var web: WebView? = null
    /** Origin of the page the WebView is on. */
    private var origin: String? = null
    private val waitingForPage = mutableListOf<() -> Unit>()
    /** Script to run on every page the current visit lands on (bot checks reload the page). */
    private var onLoad: (() -> Unit)? = null
    private val results = ConcurrentHashMap<Int, (String) -> Unit>()
    private val ids = AtomicInteger()
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; coerceInputValues = true }
    @Volatile private var redditPausedUntil = 0L
    private val release = Runnable {
        web?.let { (it.parent as? android.view.ViewGroup)?.removeView(it); it.destroy() }
        web = null; origin = null; onLoad = null; waitingForPage.clear()
    }
    private var host: java.lang.ref.WeakReference<android.app.Activity>? = null

    fun init(ctx: Context) { app = ctx.applicationContext }

    /**
     * The screen to keep the WebView on (invisibly, behind GoDeck's own UI). A page that isn't on
     * any screen looks hidden to the site, which bot checks treat as suspicious.
     */
    fun attach(activity: android.app.Activity) { host = java.lang.ref.WeakReference(activity) }
    fun detach(activity: android.app.Activity) {
        if (host?.get() === activity) { host = null; main.post(release) }
    }

    /** Tries Reddit itself again on the next load (the user asked to verify). */
    fun retryReddit() { redditPausedUntil = 0L }

    private object Bridge {
        @JavascriptInterface
        fun done(id: Int, result: String) { results.remove(id)?.invoke(result) }
    }

    /**
     * One page of [sub]'s top posts this year, from [cursor] (null for the first page). Returns
     * the posts and the next page's cursor. Blocks; call from a background thread.
     */
    fun page(sub: String, cursor: String?): Pair<List<WebPost>, String?> {
        when {
            cursor?.startsWith("wb:") == true -> {
                val r = onReddit { id -> fetchScript(id, cursor.removePrefix("wb:")) }
                r.error?.let { throw errorOf(it) }
                return r.posts to r.next?.let { "wb:$it" }
            }
            cursor?.startsWith("rl:") == true -> return mirrorPage(cursor.removePrefix("rl:"))
        }
        var captcha: RedditCaptchaException? = null
        if (System.currentTimeMillis() > redditPausedUntil) {
            try {
                val r = visit("$HOME/r/${Net.enc(sub)}/top/?t=year", 40L, viaHome = true) { id -> redditScript(id) }
                r.error?.let { throw errorOf(it) }
                return r.posts to r.next?.let { "wb:$it" }
            } catch (e: RedditCaptchaException) {
                Log.i(TAG, "Reddit asked for its human check; using mirrors for a while")
                redditPausedUntil = System.currentTimeMillis() + REDDIT_PAUSE_MS
                captcha = e
            } catch (e: Exception) {
                Log.w(TAG, "Reddit's site failed for r/$sub: $e")
            }
        }
        var last: Exception? = captcha
        for (m in mirrors().take(MIRRORS_PER_LOAD)) {
            try {
                val page = mirrorPage("$m/r/${Net.enc(sub)}/top?t=year")
                if (prefs.getString("mirror", null) != m) prefs.edit().putString("mirror", m).apply()
                return page
            } catch (e: Exception) {
                Log.w(TAG, "mirror $m failed for r/$sub: $e")
                last = e
                // Put a failing mirror at the back of the line.
                if (prefs.getString("mirror", null) == m) prefs.edit().remove("mirror").apply()
            }
        }
        throw last ?: java.io.IOException("No source answered")
    }

    private fun mirrorPage(url: String): Pair<List<WebPost>, String?> {
        val base = Regex("^https?://[^/]+").find(url)?.value ?: throw java.io.IOException("bad mirror URL")
        val r = visit(url, 35L, viaHome = false) { id -> mirrorScript(id) }
        r.error?.let { throw errorOf(it) }
        val posts = r.posts.map { p ->
            p.copy(
                href = unproxy(p.href, base),
                permalink = p.permalink?.let { if (it.startsWith("/r/")) "https://www.reddit.com$it" else it },
                imgs = p.imgs.mapNotNull { unproxy(it, base) },
                gallery = p.gallery.mapNotNull { unproxy(it, base) },
                video = unproxy(p.video, base),
                poster = unproxy(p.poster, base),
            )
        }
        return posts to r.next?.let { "rl:$it" }
    }

    private fun errorOf(e: String): Exception = when {
        e == "captcha" -> RedditCaptchaException()
        e.startsWith("http ") -> HttpError(e.removePrefix("http ").toIntOrNull() ?: 503)
        else -> java.io.IOException(e)
    }

    /** Mirrors to try: the one that last worked, the known ones, then the public list. */
    private fun mirrors(): List<String> {
        val listed = prefs.getString("mirror_list", null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        if (System.currentTimeMillis() - prefs.getLong("mirror_list_at", 0L) > 24L * 60 * 60 * 1000) {
            runCatching {
                val arr = Net.json.parseToJsonElement(Net.get(MIRROR_LIST_URL)).jsonObject["instances"] as? JsonArray
                val urls = arr.orEmpty().mapNotNull { (it as? JsonObject)?.get("url") as? JsonPrimitive }
                    .mapNotNull { it.contentOrNull?.trimEnd('/')?.takeIf { u -> u.startsWith("https://") } }
                prefs.edit().putString("mirror_list", urls.joinToString("\n")).putLong("mirror_list_at", System.currentTimeMillis()).apply()
                return (listOfNotNull(prefs.getString("mirror", null)) + KNOWN_MIRRORS + urls).distinct()
            }
        }
        return (listOfNotNull(prefs.getString("mirror", null)) + KNOWN_MIRRORS + listed).distinct()
    }

    /** A Redlib media path back to Reddit's own address (images load straight from Reddit's CDN). */
    private fun unproxy(u: String?, base: String): String? {
        if (u.isNullOrBlank()) return null
        val p = u.removePrefix(base)
        fun after(prefix: String) = p.removePrefix(prefix)
        return when {
            p.startsWith("/img/") -> "https://i.redd.it/" + after("/img/")
            p.startsWith("/preview/pre/") -> "https://preview.redd.it/" + after("/preview/pre/")
            p.startsWith("/preview/external-pre/") -> "https://external-preview.redd.it/" + after("/preview/external-pre/")
            p.startsWith("/vid/") -> after("/vid/").split('/', limit = 2).let { "https://v.redd.it/${it[0]}/DASH_${it.getOrElse(1) { "720.mp4" }}" }
            p.startsWith("/hls/") -> "https://v.redd.it/" + after("/hls/")
            p.startsWith("/thumb/a/") -> "https://a.thumbs.redditmedia.com/" + after("/thumb/a/")
            p.startsWith("/thumb/b/") -> "https://b.thumbs.redditmedia.com/" + after("/thumb/b/")
            p.startsWith("/") -> base + p
            else -> u
        }
    }

    // ------------------------------------------------------------------ WebView plumbing

    /**
     * Opens [url] in the hidden WebView and runs [script] on each page it lands on, until the
     * script reports. [viaHome]: arrive through Reddit's front page, as a visitor would.
     */
    private fun visit(url: String, timeoutS: Long, viaHome: Boolean, script: (Int) -> String): WebResult = waitFor(timeoutS) { id ->
        main.post {
            main.removeCallbacks(release)
            val w = web ?: create().also { web = it }
            val go = { onLoad = { w.evaluateJavascript(script(id), null) }; w.loadUrl(url) }
            if (!viaHome || origin == HOME) go() else {
                waitingForPage += go
                w.loadUrl("$HOME/")
            }
        }
    }

    /** Runs a script on a Reddit page (opening Reddit first if the WebView is elsewhere). */
    private fun onReddit(script: (Int) -> String): WebResult = waitFor(30L) { id ->
        main.post {
            main.removeCallbacks(release)
            val w = web ?: create().also { web = it }
            val go = { w.evaluateJavascript(script(id), null); Unit }
            if (origin == HOME) go() else {
                waitingForPage += go
                w.loadUrl("$HOME/")
            }
        }
    }

    private fun waitFor(timeoutS: Long, start: (Int) -> Unit): WebResult {
        val latch = CountDownLatch(1)
        var out: String? = null
        val id = ids.incrementAndGet()
        results[id] = { out = it; latch.countDown() }
        start(id)
        val ok = latch.await(timeoutS, TimeUnit.SECONDS)
        results.remove(id)
        main.post { onLoad = null; waitingForPage.clear(); main.removeCallbacks(release); main.postDelayed(release, IDLE_MS) }
        if (!ok) throw java.io.IOException("The site didn't answer in time")
        return json.decodeFromString(WebResult.serializer(), out ?: "{}")
    }

    private fun create(): WebView = WebView(host?.get() ?: app).apply {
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
        settings.mediaPlaybackRequiresUserGesture = true
        settings.userAgentString = UA
        // Not on a screen: give it a size so the page still lays out.
        if (parent == null) layout(0, 0, 1280, 800)
        addJavascriptInterface(Bridge, "GoDeckWeb")
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                origin = Regex("^https?://[^/]+").find(url)?.value
                val queued = waitingForPage.toList(); waitingForPage.clear()
                queued.forEach { it() }
                onLoad?.invoke()
            }
        }
    }

    // ------------------------------------------------------------------ page scripts

    private fun wrap(id: Int, body: String) = """
        (async () => {
          const report = (o) => GoDeckWeb.done($id, JSON.stringify(o));
          const sleep = (ms) => new Promise(r => setTimeout(r, ms));
          try {
            $body
          } catch (e) { report({ error: String(e) }); }
        })();
    """.trimIndent()

    /** Reading posts from Reddit's own pages. */
    private val redditHelpers = """
            const isCaptcha = (d) => /Prove your humanity/i.test(d.title) || !!d.querySelector('reputation-recaptcha form, .g-recaptcha, iframe[src*="recaptcha"]');
            const parse = (d) => {
              const next = [...d.querySelectorAll('faceplate-partial')].map(p => p.getAttribute('src'))
                .find(s => s && s.includes('more-posts')) || null;
              const posts = [...d.querySelectorAll('shreddit-post')].map(p => {
                const v = p.querySelector('shreddit-player-2, shreddit-player');
                return {
                  id: (p.getAttribute('id') || '').replace(/^t3_/, ''),
                  type: p.getAttribute('post-type'),
                  href: p.getAttribute('content-href'),
                  title: p.getAttribute('post-title') || '',
                  author: p.getAttribute('author'),
                  permalink: p.getAttribute('permalink'),
                  nsfw: p.hasAttribute('nsfw') || p.hasAttribute('over18'),
                  flair: (p.querySelector('shreddit-post-flair')?.textContent || '').trim() || null,
                  imgs: [...p.querySelectorAll('img')].map(i => i.getAttribute('src') || i.getAttribute('data-lazy-src')).filter(Boolean),
                  video: v ? v.getAttribute('src') : null,
                  poster: v ? v.getAttribute('poster') : null,
                };
              });
              return { posts, next };
            };
            const read = async (url) => {
              const r = await fetch(url, { credentials: 'include' });
              const t = await r.text();
              const d = new DOMParser().parseFromString(t, 'text/html');
              if (!d.querySelector('shreddit-post') && isCaptcha(d)) return { error: 'captcha' };
              if (!r.ok) return { error: 'http ' + r.status };
              return parse(d);
            };
    """

    /** The subreddit page the WebView is on, plus the page after it. */
    private fun redditScript(id: Int) = wrap(id, """
            $redditHelpers
            // Wait for the posts; Reddit's check page gets a moment to pass by itself.
            for (let i = 0; i < 16 && !document.querySelector('shreddit-post'); i++) await sleep(500);
            if (!document.querySelector('shreddit-post')) {
              report(isCaptcha(document) ? { error: 'captcha' } : { posts: [], next: null });
              return;
            }
            let res = parse(document);
            // Reddit's first page holds only a few posts: take the next one along.
            if (res.next) {
              const more = await read(res.next);
              if (!more.error) res = { posts: res.posts.concat(more.posts), next: more.next };
            }
            report(res);
    """)

    private fun fetchScript(id: Int, path: String) = wrap(id, """
            $redditHelpers
            report(await read(${JsonPrimitive(path)}));
    """)

    /** A Redlib listing page (after its automatic bot check), with every image of galleries. */
    private fun mirrorScript(id: Int) = wrap(id, """
            const checking = () => /not a bot|checking|verifying|just a moment|making sure/i.test(document.title);
            for (let i = 0; i < 60 && !document.querySelector('div.post') && (checking() || !document.querySelector('main')); i++) await sleep(500);
            if (checking()) return; // still on the check: this script runs again when it finishes
            if (/oh noes|error|denied|forbidden|too many/i.test(document.title) && !document.querySelector('div.post')) {
              report({ error: 'mirror: ' + document.title });
              return;
            }
            const text = (e) => (e?.textContent || '').trim() || null;
            const posts = [...document.querySelectorAll('div.post')].filter(p => !p.classList.contains('stickied')).map(p => {
              const t = p.querySelector('h2.post_title > a:not(.post_flair)');
              const img = p.querySelector('.post_media_content a.post_media_image');
              const vid = p.querySelector('.post_media_content video');
              const thumb = p.querySelector('a.post_thumbnail');
              const gallery = !img && !vid && thumb && /gallery/i.test(text(thumb.querySelector('span')) || '');
              return {
                id: (p.id || '').replace(/^t3_/, ''),
                type: img ? 'image' : vid ? 'video' : gallery ? 'gallery' : 'other',
                href: img ? img.getAttribute('href') : null,
                title: text(t) || '',
                author: (text(p.querySelector('.post_author')) || '').replace(/^u\//, '') || null,
                permalink: t ? t.getAttribute('href') : null,
                nsfw: !!p.querySelector('.post_title .nsfw'),
                flair: text(p.querySelector('.post_flair')),
                imgs: [img?.querySelector('img')?.getAttribute('src'), img?.querySelector('image')?.getAttribute('href'),
                       thumb?.querySelector('img')?.getAttribute('src')].filter(Boolean),
                video: vid ? (vid.querySelector('source[type="application/vnd.apple.mpegurl"]')?.getAttribute('src')
                  || vid.querySelector('source[type="video/mp4"]')?.getAttribute('src') || vid.getAttribute('src')) : null,
                poster: vid ? vid.getAttribute('poster') : null,
              };
            });
            // Gallery images are listed on each post's own page.
            await Promise.all(posts.filter(p => p.type === 'gallery' && p.permalink && !p.nsfw).slice(0, 15).map(async p => {
              try {
                const d = new DOMParser().parseFromString(await (await fetch(p.permalink)).text(), 'text/html');
                p.gallery = [...d.querySelectorAll('.gallery figure a')].map(a => a.getAttribute('href')).filter(Boolean);
              } catch (e) {}
            }));
            const n = document.querySelector('footer a[accesskey="N"], a[accesskey="N"]');
            report({ posts, next: n ? new URL(n.getAttribute('href'), location.href).href : null });
    """)

    /** GoDeck's artwork items for a post read from the site (empty when it has none). */
    fun items(p: WebPost, sub: String, flair: String): List<ArtItem> {
        if (p.id.isBlank() || p.nsfw || !flairMatches(p.flair, flair)) return emptyList()
        val author = p.author?.let { "u/$it" }
        val link = p.permalink?.let { if (it.startsWith("http")) it else "https://www.reddit.com$it" }
        fun item(suffix: String, url: String, thumb: String, kind: ArtKind) =
            ArtItem("reddit:${p.id}$suffix", url, thumb, kind, p.title, author, link, "r/$sub")
        val previews = p.imgs.filter { ("preview.redd.it" in it || "external-preview.redd.it" in it) && "snoovatar" !in it }
        val href = p.href?.replace("&amp;", "&")
        fun isImage(u: String) = u.lowercase().substringBefore('?').let { s ->
            s.endsWith(".jpg") || s.endsWith(".jpeg") || s.endsWith(".png") || s.endsWith(".webp") || s.endsWith(".gif")
        }
        return when (p.type) {
            "gallery" -> {
                val full = p.gallery.ifEmpty { p.imgs.filter { it.startsWith("https://i.redd.it/") } }.distinct()
                full.map { u ->
                    val media = u.substringBefore('?').substringAfterLast('/').substringBefore('.').substringAfterLast("-v0-")
                    val kind = if (u.lowercase().endsWith(".gif")) ArtKind.Gif else ArtKind.Image
                    item(":$media", u, previews.firstOrNull { media in it } ?: u, kind)
                }
            }
            "video" -> {
                val v = p.video ?: return emptyList()
                listOf(item("", v, p.poster ?: previews.firstOrNull() ?: return emptyList(), ArtKind.Video))
            }
            else -> {
                if (href == null || !isImage(href)) return emptyList()
                val kind = if (href.lowercase().substringBefore('?').endsWith(".gif")) ArtKind.Gif else ArtKind.Image
                listOf(item("", href, previews.firstOrNull() ?: href, kind))
            }
        }
    }
}
