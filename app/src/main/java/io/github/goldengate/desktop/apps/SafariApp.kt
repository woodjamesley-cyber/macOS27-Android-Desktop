package io.github.goldengate.desktop.apps

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import io.github.goldengate.desktop.core.AppIds
import io.github.goldengate.desktop.core.DeskWindow
import io.github.goldengate.desktop.core.Shortcut
import io.github.goldengate.desktop.core.menu
import io.github.goldengate.desktop.fs.FsRef
import io.github.goldengate.desktop.glass.Desk
import io.github.goldengate.desktop.shell.WindowScaffold
import io.github.goldengate.desktop.ui.DeskText
import io.github.goldengate.desktop.ui.DeskTextField
import io.github.goldengate.desktop.ui.Glyph
import io.github.goldengate.desktop.ui.GlyphIcon
import io.github.goldengate.desktop.ui.HSeparator
import io.github.goldengate.desktop.ui.LocalDesktop
import io.github.goldengate.desktop.ui.PushButton
import io.github.goldengate.desktop.ui.SidebarHeader
import io.github.goldengate.desktop.ui.SidebarItem
import io.github.goldengate.desktop.ui.ToolbarButton
import io.github.goldengate.desktop.ui.desktopGestures
import io.github.goldengate.desktop.ui.drawGlyph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder

/** Turns what the user typed into a URL: adds https:// or falls back to a web search. */
fun normalizeUrl(input: String): String {
    val t = input.trim()
    if (t.isEmpty()) return ""
    if (t.startsWith("http://") || t.startsWith("https://") || t.startsWith("file://") || t.startsWith("about:") || t.startsWith("data:")) return t
    val looksLikeHost = !t.contains(' ') && (t.contains('.') || t.startsWith("localhost")) && !t.endsWith('.')
    return if (looksLikeHost) "https://$t" else "https://duckduckgo.com/?q=" + URLEncoder.encode(t, "UTF-8")
}

/** A site shown on the start page. */
private data class Site(val name: String, val url: String, val color: Long)

private val favourites = listOf(
    Site("Apple", "https://www.apple.com", 0xFF1D1D1F),
    Site("Wikipedia", "https://en.wikipedia.org", 0xFF636466),
    Site("DuckDuckGo", "https://duckduckgo.com", 0xFFDE5833),
    Site("GitHub", "https://github.com", 0xFF24292E),
    Site("Hacker News", "https://news.ycombinator.com", 0xFFFF6600),
    Site("Android Developers", "https://developer.android.com", 0xFF3DDC84),
    Site("OpenStreetMap", "https://www.openstreetmap.org", 0xFF7EBC6F),
    Site("Project Gutenberg", "https://www.gutenberg.org", 0xFF8B4513),
)

/** Which hand-drawn logo a start-page tile shows (approximations of the real favicons). */
private enum class SiteBadgeKind { Apple, Wikipedia, DuckDuckGo, GitHub, HackerNews, Android, OpenStreetMap, Gutenberg, Monogram }

private fun badgeFor(url: String, name: String): SiteBadgeKind {
    val host = runCatching { Uri.parse(url).host ?: "" }.getOrDefault("").lowercase()
    val n = name.lowercase()
    return when {
        "apple.com" in host || host.endsWith("apple.com") || n == "apple" -> SiteBadgeKind.Apple
        "wikipedia" in host || "wikipedia" in n -> SiteBadgeKind.Wikipedia
        "duckduckgo" in host || "duckduckgo" in n -> SiteBadgeKind.DuckDuckGo
        "github" in host || "github" in n -> SiteBadgeKind.GitHub
        "ycombinator" in host || "hacker news" in n || "news.ycombinator" in host -> SiteBadgeKind.HackerNews
        "android" in host || "android" in n -> SiteBadgeKind.Android
        "openstreetmap" in host || "openstreetmap" in n -> SiteBadgeKind.OpenStreetMap
        "gutenberg" in host || "gutenberg" in n -> SiteBadgeKind.Gutenberg
        else -> SiteBadgeKind.Monogram
    }
}

/** A saved bookmark / reading-list entry / history item. */
private data class Link(val url: String, val title: String) {
    val host: String get() = runCatching { Uri.parse(url).host ?: url }.getOrDefault(url).removePrefix("www.")
}

/** One Safari tab. Compose state, so the toolbar and tab strip follow the page. */
class SafariTab(val id: Int, val isPrivate: Boolean) {
    var title by mutableStateOf(if (isPrivate) "Private Browsing" else "Start Page")
    var url by mutableStateOf("")
    var host by mutableStateOf("")
    var progress by mutableFloatStateOf(1f)
    var canBack by mutableStateOf(false)
    var canForward by mutableStateOf(false)
    var reader by mutableStateOf(false)
    var findCount by mutableIntStateOf(0)
    var findIndex by mutableIntStateOf(0)
    var favicon by mutableStateOf<ImageBitmap?>(null)
    var webView: WebView? = null
    var pending: String? = null
}

/** Reading list, bookmarks and history, persisted next to the desktop's other state. */
private class SafariStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("safari", Context.MODE_PRIVATE)

    fun links(key: String): List<Link> = runCatching {
        val array = JSONArray(prefs.getString(key, "[]"))
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val url = o.optString("url")
            if (url.isBlank()) null else Link(url, o.optString("title").ifBlank { url })
        }
    }.getOrDefault(emptyList())

    fun save(key: String, list: List<Link>) {
        val array = JSONArray()
        list.forEach { array.put(JSONObject().put("url", it.url).put("title", it.title)) }
        prefs.edit().putString(key, array.toString()).apply()
    }
}

/** Reader mode: keeps the article and drops navigation, sidebars and most advertising. */
private const val READER_JS = """
(function(){
  var away = ['nav','aside','header','footer','form','iframe','script','style','noscript','[role=navigation]','[role=banner]','[role=complementary]'];
  away.forEach(function(s){ Array.prototype.forEach.call(document.querySelectorAll(s), function(n){ n.remove(); }); });
  var root = document.querySelector('article') || document.querySelector('main') || document.querySelector('[role=main]') || document.body;
  var html = root.innerHTML;
  document.head.innerHTML = '<meta name="viewport" content="width=device-width,initial-scale=1">';
  document.title = document.title;
  document.body.innerHTML = '<div id="gg-reader">' + html + '</div>';
  var style = document.createElement('style');
  style.textContent = 'html{background:#fafafa} body{margin:0;background:#fafafa;color:#111;' +
    'font:19px/1.68 -apple-system,system-ui,"Inter",sans-serif;-webkit-text-size-adjust:100%}' +
    '#gg-reader{max-width:680px;margin:0 auto;padding:34px 22px 80px}' +
    '#gg-reader h1{font-size:34px;line-height:1.18;letter-spacing:-.5px;margin:0 0 14px}' +
    '#gg-reader h2{font-size:26px;line-height:1.25;margin:34px 0 10px}' +
    '#gg-reader img,#gg-reader video,#gg-reader iframe{max-width:100%;height:auto;border-radius:10px}' +
    '#gg-reader a{color:#0a66c2;text-decoration:none} #gg-reader a:hover{text-decoration:underline}' +
    '#gg-reader pre,#gg-reader code{font:13px/1.5 ui-monospace,monospace;background:#f0f0f2;border-radius:6px}' +
    '#gg-reader pre{padding:12px;overflow:auto} #gg-reader blockquote{border-left:3px solid #d0d0d5;margin:18px 0;padding-left:16px;color:#444}';
  document.head.appendChild(style);
  return 'ok';
})();
"""

@SuppressLint("SetJavaScriptEnabled")
private fun createWebView(
    ctx: Context,
    tab: SafariTab,
    onDownload: (String, String?, String?) -> Unit,
    onVisited: (String, String) -> Unit,
): WebView = WebView(ctx).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.loadWithOverviewMode = true
    settings.useWideViewPort = true
    settings.builtInZoomControls = true
    settings.displayZoomControls = false
    settings.setSupportMultipleWindows(false)
    settings.allowFileAccess = false
    settings.safeBrowsingEnabled = true
    settings.mediaPlaybackRequiresUserGesture = false
    runCatching { CookieManager.getInstance().setAcceptThirdPartyCookies(this, !tab.isPrivate) }
    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val u = request.url
            return when (u.scheme) {
                "http", "https", "file", "about", "data" -> false
                else -> {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    true
                }
            }
        }
        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            tab.url = url ?: ""
            tab.host = runCatching { Uri.parse(tab.url).host ?: "" }.getOrDefault("")
            tab.progress = 0.08f
            tab.reader = false
        }
        override fun onPageFinished(view: WebView, url: String?) {
            tab.url = url ?: tab.url
            tab.progress = 1f
            tab.canBack = view.canGoBack()
            tab.canForward = view.canGoForward()
            tab.title = view.title?.takeIf { it.isNotBlank() } ?: tab.host.ifBlank { tab.url }
            tab.favicon = view.favicon?.asImageBitmap()
            onVisited(tab.url, tab.title)
        }
        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            tab.canBack = view.canGoBack()
            tab.canForward = view.canGoForward()
        }
    }
    webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) { tab.progress = newProgress / 100f }
        override fun onReceivedTitle(view: WebView, title: String?) { if (!title.isNullOrBlank()) tab.title = title }
        override fun onReceivedIcon(view: WebView, icon: Bitmap?) { icon?.let { tab.favicon = it.asImageBitmap() } }
    }
    setFindListener { matchIndex, numberOfMatches, _ ->
        tab.findIndex = matchIndex
        tab.findCount = numberOfMatches
    }
    setDownloadListener { url, _, contentDisposition, mimeType, _ -> onDownload(url, contentDisposition, mimeType) }
}

@Composable
fun SafariApp(win: DeskWindow) {
    val desk = LocalDesktop.current
    val context = desk.app
    val scope = rememberCoroutineScope()
    val c = Desk.colors
    val arg = rememberWindowArgument(win)
    val privateWindow = remember { win.argument == "private" }
    val store = remember { SafariStore(context) }

    val tabs = remember { mutableStateListOf(SafariTab(0, privateWindow)) }
    var active by remember { mutableIntStateOf(0) }
    var nextId by remember { mutableIntStateOf(1) }
    var address by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var showTabs by remember { mutableStateOf(false) }
    var showFind by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var section by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var downloadText by remember { mutableStateOf<String?>(null) }
    var snapshots by remember { mutableStateOf<Map<Int, ImageBitmap>>(emptyMap()) }

    var bookmarks by remember { mutableStateOf(store.links("bookmarks")) }
    var readingList by remember { mutableStateOf(store.links("reading")) }
    var history by remember { mutableStateOf(store.links("history")) }

    val tab = tabs.getOrNull(active) ?: tabs.first()

    fun record(url: String, title: String) {
        if (privateWindow || !url.startsWith("http")) return
        val next = (listOf(Link(url, title)) + history.filterNot { it.url == url }).take(300)
        history = next
        store.save("history", next)
    }

    fun addReading(url: String, title: String) {
        if (!url.startsWith("http")) return
        readingList = listOf(Link(url, title)) + readingList.filterNot { it.url == url }
        store.save("reading", readingList)
        message = "Added “${title.take(60)}” to your Reading List."
    }

    fun toggleBookmark(url: String, title: String) {
        if (!url.startsWith("http")) return
        bookmarks = if (bookmarks.any { it.url == url }) {
            message = "Bookmark removed."
            bookmarks.filterNot { it.url == url }
        } else {
            message = "Added “${title.take(60)}” to Bookmarks."
            listOf(Link(url, title)) + bookmarks
        }
        store.save("bookmarks", bookmarks)
    }

    fun load(t: SafariTab, raw: String) {
        val url = normalizeUrl(raw)
        if (url.isEmpty()) return
        t.url = url
        t.host = runCatching { Uri.parse(url).host ?: "" }.getOrDefault("")
        val wv = t.webView
        if (wv != null) {
            wv.settings.allowFileAccess = url.startsWith("file://")
            wv.loadUrl(url)
        } else t.pending = url
    }

    fun newTab(url: String? = null) {
        val t = SafariTab(nextId++, privateWindow)
        tabs.add(t)
        active = tabs.lastIndex
        showTabs = false
        if (url != null) load(t, url)
    }

    fun closeTab(index: Int) {
        if (tabs.size == 1) {
            tabs.first().webView?.loadUrl("about:blank")
            tabs[0].url = ""
            tabs[0].title = if (privateWindow) "Private Browsing" else "Start Page"
            active = 0
            return
        }
        tabs.removeAt(index).webView?.destroy()
        active = active.coerceAtMost(tabs.lastIndex)
    }

    fun toggleReader(t: SafariTab) {
        val wv = t.webView ?: return
        if (t.reader) {
            t.reader = false
            wv.reload()
        } else {
            t.reader = true
            wv.evaluateJavascript(READER_JS, null)
        }
    }

    fun zoom(delta: Int) {
        val s = tab.webView?.settings ?: return
        s.textZoom = (s.textZoom + delta).coerceIn(60, 220)
    }

    fun download(url: String, contentDisposition: String?, mimeType: String?) {
        if (!url.startsWith("http")) {
            message = "That link can't be downloaded by Safari."
            return
        }
        downloadText = "Downloading…"
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = true
                        connectTimeout = 15_000
                        readTimeout = 25_000
                        setRequestProperty("User-Agent", runCatching { WebSettings.getDefaultUserAgent(context) }.getOrDefault("GoldenGateDesktop"))
                        CookieManager.getInstance().getCookie(url)?.let { setRequestProperty("Cookie", it) }
                    }
                    try {
                        if (connection.responseCode !in 200..299) error("The server answered ${connection.responseCode}.")
                        val declared = connection.contentLengthLong
                        if (declared > 512L * 1024 * 1024) error("That file is larger than 512 MB.")
                        val target = uniqueFile(desk.fs.downloads, downloadName(url, contentDisposition))
                        connection.inputStream.use { input ->
                            target.outputStream().use { output -> input.copyTo(output) }
                        }
                        target
                    } finally {
                        connection.disconnect()
                    }
                }
            }
            outcome.onSuccess { file ->
                desk.refreshFs()
                downloadText = null
                message = "Saved “${file.name}” to Downloads."
                desk.notify(AppIds.BROWSER, "Download complete", "“${file.name}” is in your Downloads folder.")
            }.onFailure {
                downloadText = null
                message = it.message ?: "That download didn't work."
            }
        }
    }

    LaunchedEffect(arg) {
        when {
            arg == null || arg == "private" -> {}
            arg.startsWith("url:") -> load(tab, arg.removePrefix("url:"))
            else -> when (val ref = desk.refFromKey(arg)) {
                is FsRef.Local -> load(tab, "file://" + ref.file.absolutePath)
                is FsRef.Saf -> load(tab, ref.uri.toString())
                null -> load(tab, arg)
            }
        }
    }
    LaunchedEffect(tab.url, active, editing) { if (!editing) address = tab.url }
    LaunchedEffect(tab.title, tab.url) {
        win.title = when {
            tab.url.isEmpty() -> if (privateWindow) "Private Browsing" else "Start Page"
            else -> tab.title
        }
    }
    LaunchedEffect(showTabs, tabs.size) {
        if (!showTabs) return@LaunchedEffect
        val shots = HashMap<Int, ImageBitmap>()
        tabs.forEach { t ->
            val wv = t.webView ?: return@forEach
            if (wv.width <= 0 || wv.height <= 0) return@forEach
            runCatching {
                val scale = 0.5f
                val bmp = Bitmap.createBitmap(
                    (wv.width * scale).toInt().coerceAtLeast(1),
                    (wv.height * scale).toInt().coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888,
                )
                val canvas = Canvas(bmp)
                canvas.scale(scale, scale)
                wv.draw(canvas)
                shots[t.id] = bmp.asImageBitmap()
            }
        }
        snapshots = shots
    }
    LaunchedEffect(findQuery, showFind) {
        val wv = tab.webView ?: return@LaunchedEffect
        if (!showFind) return@LaunchedEffect
        if (findQuery.isBlank()) wv.clearMatches() else wv.findAllAsync(findQuery)
    }
    LaunchedEffect(message) {
        if (message != null) {
            kotlinx.coroutines.delay(4200)
            message = null
        }
    }
    DisposableEffect(Unit) { onDispose { tabs.forEach { it.webView?.destroy() } } }

    fun share() {
        if (!tab.url.startsWith("http")) return
        runCatching {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, tab.url)
                .putExtra(Intent.EXTRA_SUBJECT, tab.title)
            context.startActivity(Intent.createChooser(send, "Share “${tab.title.take(40)}”").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    WindowMenus(win, listOf(
        menu("File") {
            item("New Tab", Shortcut(Key.T)) { newTab() }
            item("New Window", Shortcut(Key.N)) { desk.launch(AppIds.BROWSER, newWindow = true) }
            item("New Private Window", Shortcut(Key.N, shift = true)) { desk.launch(AppIds.BROWSER, "private", newWindow = true) }
            item("Close Tab", Shortcut(Key.W)) { closeTab(active) }
            separator()
            item("Add Bookmark", Shortcut(Key.D), enabled = tab.url.startsWith("http")) { toggleBookmark(tab.url, tab.title) }
            item(if (readingList.any { it.url == tab.url }) "Remove from Reading List" else "Add to Reading List", Shortcut(Key.D, shift = true), enabled = tab.url.startsWith("http")) {
                if (readingList.any { it.url == tab.url }) {
                    readingList = readingList.filterNot { it.url == tab.url }
                    store.save("reading", readingList)
                } else addReading(tab.url, tab.title)
            }
            separator()
            item("Share…", Shortcut(Key.I), enabled = tab.url.startsWith("http")) { share() }
            item("Open in Android Browser", enabled = tab.url.startsWith("http")) {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(tab.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        },
        menu("View") {
            item("Reload Page", Shortcut(Key.R)) { tab.webView?.reload() }
            item(if (tab.reader) "Hide Reader" else "Show Reader", Shortcut(Key.R, shift = true), enabled = tab.url.startsWith("http")) { toggleReader(tab) }
            item("Zoom In", Shortcut(Key.Equals, keyLabel = "+")) { zoom(10) }
            item("Zoom Out", Shortcut(Key.Minus)) { zoom(-10) }
            separator()
            item("Find…", Shortcut(Key.F)) { showFind = true }
            item("Tab Overview", Shortcut(Key.T, shift = true)) { showTabs = true }
            separator()
            item("Show Start Page", Shortcut(Key.H, shift = true)) {
                tab.webView?.loadUrl("about:blank")
                tab.url = ""
                tab.title = if (privateWindow) "Private Browsing" else "Start Page"
            }
        },
        menu("History") {
            item("Back", Shortcut(Key.LeftBracket, keyLabel = "["), enabled = tab.canBack) { tab.webView?.goBack() }
            item("Forward", Shortcut(Key.RightBracket, keyLabel = "]"), enabled = tab.canForward) { tab.webView?.goForward() }
            separator()
            item("Clear History", enabled = history.isNotEmpty()) {
                history = emptyList()
                store.save("history", history)
                message = "History cleared."
            }
        },
        menu("Bookmarks") {
            item("Add Bookmark", enabled = tab.url.startsWith("http")) { toggleBookmark(tab.url, tab.title) }
            item("Add to Reading List", enabled = tab.url.startsWith("http")) { addReading(tab.url, tab.title) }
            separator()
            bookmarks.take(10).forEach { b -> item(b.title.take(40)) { newTab(b.url) } }
        },
    ))

    val compactBar = win.w < 560f
    WindowScaffold(
        title = "Safari",
        showTitle = false,
        flexibleLeading = compactBar,
        sidebar = {
            Column(Modifier.fillMaxSize()) {
                SidebarHeader("Safari")
                SidebarItem("Bookmarks", Glyph.StarFill, Color(0xFF3B82F6), section == 0, { section = 0 }, Modifier.testTag("safari-side-bookmarks"))
                SidebarItem("Reading List", Glyph.Eye, Color(0xFF8B5CF6), section == 1, { section = 1 }, Modifier.testTag("safari-side-reading"))
                SidebarItem("History", Glyph.Clock, Color(0xFFF59E0B), section == 2, { section = 2 }, Modifier.testTag("safari-side-history"))
                HSeparator(Modifier.padding(vertical = 6.dp))
                val links = when (section) {
                    0 -> bookmarks
                    1 -> readingList
                    else -> history
                }
                if (links.isEmpty()) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        DeskText(
                            when (section) {
                                0 -> "No bookmarks yet"
                                1 -> "Your Reading List is empty"
                                else -> "No pages visited yet"
                            },
                            Desk.type.bodyStrong, color = c.secondaryText,
                        )
                        DeskText(
                            when (section) {
                                0 -> "Open a page and press ⌘D to keep it here."
                                1 -> "Press ⌘⇧D to save a page for later."
                                else -> "Pages you open appear here — unless you're in a private window."
                            },
                            Desk.type.small, color = c.tertiaryText, modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(links, key = { it.url + it.title }) { link ->
                            SidebarLink(link) { newTab(link.url) }
                        }
                    }
                }
            }
        },
        toolbarLeading = {
            ToolbarButton(Glyph.ChevronLeft, { tab.webView?.goBack() }, enabled = tab.canBack, description = "Back")
            ToolbarButton(Glyph.ChevronRight, { tab.webView?.goForward() }, enabled = tab.canForward, description = "Forward")
            Spacer(Modifier.width(6.dp))
            Box(Modifier.weight(1f).widthIn(max = 620.dp)) {
                DeskTextField(
                    address, { address = it; editing = true },
                    Modifier.fillMaxWidth().testTag("browser-address"),
                    placeholder = "Search or enter website name",
                    glyph = if (tab.url.startsWith("https")) Glyph.Lock else Glyph.Search,
                    onSubmit = { editing = false; load(tab, address) },
                    rounded = 9.dp,
                )
            }
            Spacer(Modifier.width(6.dp))
        },
        toolbar = {
            ToolbarButton(Glyph.Refresh, { tab.webView?.reload() }, enabled = tab.url.isNotEmpty(), description = "Reload")
            if (!compactBar) {
                ToolbarButton(Glyph.Share, { share() }, enabled = tab.url.startsWith("http"), description = "Share")
                ToolbarButton(
                    if (tab.url.isNotEmpty() && bookmarks.any { it.url == tab.url }) Glyph.StarFill else Glyph.Star,
                    { toggleBookmark(tab.url, tab.title) },
                    enabled = tab.url.startsWith("http"), active = bookmarks.any { it.url == tab.url }, description = "Bookmark",
                )
                ToolbarButton(Glyph.Search, { showFind = !showFind; if (!showFind) tab.webView?.clearMatches() }, active = showFind, description = "Find on Page")
            }
            Row(
                Modifier.clip(RoundedCornerShape(14.dp)).desktopGestures(key = "safari-tabs", onTap = { showTabs = !showTabs })
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ToolbarButton(Glyph.Grid, { showTabs = !showTabs }, active = showTabs, description = "Tab Overview", modifier = Modifier.testTag("browser-tab-overview"))
                if (!compactBar) {
                    DeskText("${tabs.size}", Desk.type.small, color = c.secondaryText)
                    Spacer(Modifier.width(4.dp))
                }
            }
        },
    ) {
        Column(Modifier.fillMaxSize().background(if (privateWindow) (if (c.dark) Color(0xFF1B1B24) else Color(0xFFF2F2F7)) else c.contentBackground)) {
            Box(Modifier.fillMaxWidth().height(2.dp)) {
                if (tab.progress < 1f) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(tab.progress.coerceIn(0.02f, 1f)).background(c.accent))
                }
            }
            if (tabs.size > 1) TabStrip(tabs, active, privateWindow, { active = it; showTabs = false }, { closeTab(it) }, { newTab() })
            if (downloadText != null || message != null) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp)
                        .clip(RoundedCornerShape(8.dp)).background(c.accent.copy(alpha = 0.10f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlyphIcon(if (downloadText != null) Glyph.Download else Glyph.Info, c.accent, 13.dp)
                    Spacer(Modifier.width(7.dp))
                    DeskText(downloadText ?: message ?: "", Desk.type.caption, color = c.text, maxLines = 2, modifier = Modifier.weight(1f))
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                tabs.forEachIndexed { i, t ->
                    key(t.id) {
                        if (t.url.isNotEmpty()) {
                            AndroidView(
                                factory = { ctx ->
                                    val existing = t.webView
                                    if (existing != null) {
                                        (existing.parent as? android.view.ViewGroup)?.removeView(existing)
                                        existing
                                    } else createWebView(
                                        ctx, t,
                                        onDownload = { u, cd, mime -> download(u, cd, mime) },
                                        onVisited = { u, title -> record(u, title) },
                                    ).also { wv ->
                                        t.webView = wv
                                        t.pending?.let { u ->
                                            wv.settings.allowFileAccess = u.startsWith("file://")
                                            wv.loadUrl(u)
                                            t.pending = null
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                                    .alpha(if (i == active) 1f else 0f)
                                    .zIndex(if (i == active) 1f else 0f)
                                    .testTag("browser-webview"),
                            )
                        }
                    }
                }
                if (tab.url.isEmpty() && !showTabs) {
                    StartPage(history, readingList, privateWindow, onOpen = { load(tab, it) }, onOpenLink = { newTab(it.url) })
                }
                if (showTabs) {
                    TabOverview(
                        tabs = tabs,
                        active = active,
                        snapshots = snapshots,
                        onSelect = { active = it; showTabs = false },
                        onClose = { closeTab(it) },
                        onNew = { newTab() },
                        onDone = { showTabs = false },
                    )
                }
                if (showFind) {
                    FindBar(
                        query = findQuery,
                        count = tab.findCount,
                        index = tab.findIndex,
                        onQuery = { findQuery = it },
                        onPrevious = { tab.webView?.findNext(false) },
                        onNext = { tab.webView?.findNext(true) },
                        onClose = { showFind = false; findQuery = ""; tab.webView?.clearMatches() },
                    )
                }
            }
        }
    }
}

@Composable
private fun TabStrip(
    tabs: List<SafariTab>,
    active: Int,
    privateWindow: Boolean,
    onSelect: (Int) -> Unit,
    onClose: (Int) -> Unit,
    onNew: () -> Unit,
) {
    val c = Desk.colors
    Row(
        Modifier.fillMaxWidth().height(32.dp)
            .background(if (privateWindow) c.controlFillPressed else c.controlFill)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).fillMaxHeight().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tabs.forEachIndexed { i, t ->
                Row(
                    Modifier.width(168.dp).fillMaxHeight().padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (i == active) c.contentBackground else Color.Transparent)
                        .desktopGestures(key = "safari-tab-${t.id}", onTap = { onSelect(i) })
                        .padding(start = 8.dp, end = 4.dp)
                        .testTag("browser-tab-$i"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TabIcon(t, 14.dp)
                    Spacer(Modifier.width(6.dp))
                    DeskText(
                        if (t.url.isEmpty()) (if (privateWindow) "Private Browsing" else "Start Page") else t.title,
                        Desk.type.small, maxLines = 1, modifier = Modifier.weight(1f),
                    )
                    Box(Modifier.size(16.dp).desktopGestures(key = "safari-close-${t.id}", onTap = { onClose(i) })) {
                        GlyphIcon(Glyph.Close, c.secondaryText, 8.dp, Modifier.align(Alignment.Center), weight = 2.4f)
                    }
                }
            }
        }
        Spacer(Modifier.width(4.dp))
        Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).desktopGestures(key = "safari-new", onTap = onNew), contentAlignment = Alignment.Center) {
            GlyphIcon(Glyph.Plus, c.secondaryText, 12.dp, weight = 2f)
        }
    }
}

@Composable
private fun TabIcon(tab: SafariTab, size: androidx.compose.ui.unit.Dp) {
    val icon = tab.favicon
    if (icon != null) {
        Image(icon, null, Modifier.size(size).clip(RoundedCornerShape(3.dp)), contentScale = ContentScale.Crop)
    } else {
        GlyphIcon(if (tab.isPrivate) Glyph.Eye else Glyph.Globe, Desk.colors.secondaryText, size, weight = 1.9f)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StartPage(
    history: List<Link>,
    readingList: List<Link>,
    privateWindow: Boolean,
    onOpen: (String) -> Unit,
    onOpenLink: (Link) -> Unit,
) {
    val c = Desk.colors
    // Frequently Visited: the hosts you visit most, newest first.
    val frequent = history.map { Link("https://${it.host}", it.host) }
        .distinctBy { it.url }
        .take(6)
    val top = when {
        privateWindow && c.dark -> Color(0xFF1D1B2A)
        privateWindow -> Color(0xFFF0EFF7)
        c.dark -> Color(0xFF1E222D)
        else -> Color(0xFFEAF0F8)
    }
    val bottom = when {
        privateWindow && c.dark -> Color(0xFF100F16)
        privateWindow -> Color(0xFFFBFAFD)
        c.dark -> Color(0xFF12141A)
        else -> Color(0xFFF8FAFD)
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, bottom))).testTag("browser-start")) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 26.dp, vertical = 24.dp),
        ) {
            if (privateWindow) {
                Row(
                    Modifier.widthIn(max = 880.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (c.dark) Color(0x1FFFFFFF) else Color(0xD9FFFFFF))
                        .border(0.5.dp, c.separator, RoundedCornerShape(14.dp)).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlyphIcon(Glyph.Eye, c.accent, 22.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        DeskText("Private Browsing", Desk.type.bodyStrong.copy(fontSize = 15.sp), color = c.text)
                        DeskText(
                            "Safari won't remember the pages you visit, your searches or your history in this window.",
                            Desk.type.caption, color = c.secondaryText, modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }

            StartSectionTitle("Favourites")
            Spacer(Modifier.height(10.dp))
            FlowRow(
                Modifier.widthIn(max = 880.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                favourites.forEach { site -> SiteTile(site, onOpen) }
            }

            if (frequent.isNotEmpty()) {
                Spacer(Modifier.height(22.dp))
                StartSectionTitle("Frequently Visited")
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    Modifier.widthIn(max = 880.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    frequent.forEach { link -> SiteTile(Site(link.host, link.url, 0xFF5B6472), onOpen) }
                }
            }

            Spacer(Modifier.height(24.dp))
            Row(
                Modifier.widthIn(max = 880.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(if (c.dark) Color(0x1AFFFFFF) else Color(0xE6FFFFFF))
                    .border(0.5.dp, c.separator, RoundedCornerShape(14.dp)).padding(16.dp),
            ) {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(c.accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) { GlyphIcon(Glyph.Lock, c.accent, 20.dp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    DeskText("Privacy Report", Desk.type.bodyStrong)
                    DeskText(
                        if (privateWindow) "Private Browsing is on: this window keeps no history, and cookies from other sites are blocked."
                        else "${history.size} ${if (history.size == 1) "site" else "sites"} in your history · bookmarks and history stay on this device. " +
                            "Pages render with Android System WebView, which has no tracker blocker built in.",
                        Desk.type.caption, color = c.secondaryText, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            if (readingList.isNotEmpty()) {
                Spacer(Modifier.height(24.dp))
                StartSectionTitle("Reading List")
                Spacer(Modifier.height(8.dp))
                Column(Modifier.widthIn(max = 880.dp).fillMaxWidth()) {
                    readingList.take(5).forEach { link ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(10.dp))
                                .background(if (c.dark) Color(0x0DFFFFFF) else Color(0x99FFFFFF))
                                .desktopGestures(key = "read-${link.url}", onTap = { onOpenLink(link) })
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlyphIcon(Glyph.Eye, c.tertiaryText, 15.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                DeskText(link.title, Desk.type.body, maxLines = 1)
                                DeskText(link.host, Desk.type.small, color = c.secondaryText, maxLines = 1)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun StartSectionTitle(text: String) {
    DeskText(
        text,
        Desk.type.headline.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
        color = Desk.colors.text,
    )
}

@Composable
private fun SiteTile(site: Site, onOpen: (String) -> Unit) {
    val c = Desk.colors
    Column(
        Modifier.width(88.dp).clip(RoundedCornerShape(12.dp))
            .desktopGestures(key = "site-${site.url}", onTap = { onOpen(site.url) })
            .padding(top = 4.dp, bottom = 6.dp)
            .testTag("safari-site-${site.name}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SiteBadge(site, 60.dp)
        DeskText(
            site.name, Desk.type.small.copy(fontSize = 11.sp, textAlign = TextAlign.Center), color = c.text,
            maxLines = 2, modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
        )
    }
}

@Composable
private fun SiteBadge(site: Site, size: Dp) {
    val kind = badgeFor(site.url, site.name)
    val shape = RoundedCornerShape(size * 0.225f)
    val bg: Brush = when (kind) {
        SiteBadgeKind.Apple -> Brush.verticalGradient(listOf(Color(0xFF34363B), Color(0xFF070708)))
        SiteBadgeKind.Wikipedia -> Brush.verticalGradient(listOf(Color.White, Color(0xFFEDEDF0)))
        SiteBadgeKind.DuckDuckGo -> Brush.verticalGradient(listOf(Color.White, Color(0xFFEFEFF1)))
        SiteBadgeKind.GitHub -> Brush.verticalGradient(listOf(Color(0xFF30363D), Color(0xFF14181D)))
        SiteBadgeKind.HackerNews -> Brush.verticalGradient(listOf(Color(0xFFFF7A1C), Color(0xFFFF6600)))
        SiteBadgeKind.Android -> Brush.verticalGradient(listOf(Color.White, Color(0xFFEEF3EE)))
        SiteBadgeKind.OpenStreetMap -> Brush.verticalGradient(listOf(Color.White, Color(0xFFEEF3ED)))
        SiteBadgeKind.Gutenberg -> Brush.verticalGradient(listOf(Color(0xFFFDF7E8), Color(0xFFEDE0C4)))
        SiteBadgeKind.Monogram -> Brush.linearGradient(listOf(Color(site.color), Color(site.color).copy(alpha = 0.74f)))
    }
    Box(
        Modifier.size(size).clip(shape).background(bg).border(0.5.dp, Color.White.copy(alpha = 0.18f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) { drawSiteSymbol(kind, site) }
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent, Color.Black.copy(alpha = 0.05f))),
            ),
        )
    }
}

private fun DrawScope.drawSiteSymbol(kind: SiteBadgeKind, site: Site) {
    val s = size.minDimension
    val u = s / 100f
    fun p(x: Float, y: Float) = Offset(x * u, y * u)
    fun letter(t: String, frac: Float, color: Color, serif: Boolean = false, bold: Boolean = true, x: Float = 50f, y: Float = 51f) {
        val family = if (serif) android.graphics.Typeface.SERIF else android.graphics.Typeface.SANS_SERIF
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = android.graphics.Paint.Align.CENTER
            textSize = s * frac
            this.color = color.toArgb()
            isFakeBoldText = bold
            typeface = android.graphics.Typeface.create(family, if (bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
        val fm = paint.fontMetrics
        drawContext.canvas.nativeCanvas.drawText(t, x * u, y * u - (fm.ascent + fm.descent) / 2f, paint)
    }
    when (kind) {
        SiteBadgeKind.Apple -> scale(0.72f, 0.72f, p(50f, 52f)) { drawGlyph(Glyph.Apple, Color.White) }
        SiteBadgeKind.Wikipedia -> letter("W", 0.60f, Color(0xFF111111), serif = true)
        SiteBadgeKind.DuckDuckGo -> {
            drawCircle(Color(0xFFDE5833), 33f * u, p(50f, 50f))
            drawOval(Color.White, topLeft = p(29f, 45f), size = Size(40f * u, 22f * u))
            drawCircle(Color.White, 12.5f * u, p(62f, 39f))
            val beak = androidx.compose.ui.graphics.Path().apply {
                moveTo(72f * u, 39f * u); lineTo(86f * u, 43f * u); lineTo(72f * u, 47f * u); close()
            }
            drawPath(beak, Color(0xFFFFC93C))
            drawCircle(Color(0xFF3A2A20), 2.2f * u, p(65f, 36.5f))
        }
        SiteBadgeKind.GitHub -> {
            val earL = androidx.compose.ui.graphics.Path().apply { moveTo(38f * u, 34f * u); lineTo(33f * u, 12f * u); lineTo(50f * u, 26f * u); close() }
            val earR = androidx.compose.ui.graphics.Path().apply { moveTo(62f * u, 34f * u); lineTo(67f * u, 12f * u); lineTo(50f * u, 26f * u); close() }
            drawPath(earL, Color.White); drawPath(earR, Color.White)
            drawOval(Color.White, topLeft = p(24f, 50f), size = Size(52f * u, 44f * u))
            drawCircle(Color.White, 19f * u, p(50f, 47f))
            drawCircle(Color(0xFF1B2027), 1.9f * u, p(43f, 45f))
            drawCircle(Color(0xFF1B2027), 1.9f * u, p(57f, 45f))
        }
        SiteBadgeKind.HackerNews -> letter("Y", 0.58f, Color.White)
        SiteBadgeKind.Android -> {
            val green = Color(0xFF3DDC84)
            drawArc(green, 180f, 180f, true, topLeft = p(28f, 22f), size = Size(44f * u, 44f * u))
            drawLine(green, p(37f, 24f), p(31f, 13f), 3.4f * u, androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(green, p(63f, 24f), p(69f, 13f), 3.4f * u, androidx.compose.ui.graphics.StrokeCap.Round)
            drawCircle(Color.White, 3.4f * u, p(41f, 35f))
            drawCircle(Color.White, 3.4f * u, p(59f, 35f))
            drawRoundRect(green, topLeft = p(31f, 50f), size = Size(38f * u, 32f * u), cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f * u))
        }
        SiteBadgeKind.OpenStreetMap -> {
            val green = Color(0xFF7EBC6F)
            drawLine(green, p(60f, 60f), p(78f, 78f), 11f * u, androidx.compose.ui.graphics.StrokeCap.Round)
            drawCircle(green, 26f * u, p(44f, 44f))
            drawCircle(Color.White, 19f * u, p(44f, 44f))
            drawLine(green, p(33f, 36f), p(55f, 52f), 4f * u, androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(green, p(38f, 56f), p(52f, 34f), 4f * u, androidx.compose.ui.graphics.StrokeCap.Round)
            drawCircle(green, 26f * u, p(44f, 44f), style = Stroke(7f * u))
        }
        SiteBadgeKind.Gutenberg -> letter("G", 0.58f, Color(0xFF6B4A2B), serif = true)
        SiteBadgeKind.Monogram -> letter(site.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?", 0.46f, Color.White)
    }
}

@Composable
private fun TabOverview(
    tabs: List<SafariTab>,
    active: Int,
    snapshots: Map<Int, ImageBitmap>,
    onSelect: (Int) -> Unit,
    onClose: (Int) -> Unit,
    onNew: () -> Unit,
    onDone: () -> Unit,
) {
    val c = Desk.colors
    Column(Modifier.fillMaxSize().background(c.contentBackground).padding(18.dp).testTag("safari-tab-overview-view")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DeskText(
                "${tabs.size} ${if (tabs.size == 1) "Tab" else "Tabs"}",
                Desk.type.headline.copy(fontSize = 20.sp), color = c.text, modifier = Modifier.weight(1f),
            )
            PushButton("New Tab", onNew, glyph = Glyph.Plus)
            Spacer(Modifier.width(8.dp))
            PushButton("Done", onDone, primary = true)
        }
        Spacer(Modifier.height(14.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(190.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            items(tabs, key = { it.id }) { t ->
                val index = tabs.indexOf(t)
                val shot = snapshots[t.id]
                Column(
                    Modifier.clip(RoundedCornerShape(12.dp))
                        .background(if (c.dark) Color(0x14FFFFFF) else Color(0xB3FFFFFF))
                        .border(if (index == active) 2.dp else 0.5.dp, if (index == active) c.accent else c.separator, RoundedCornerShape(12.dp))
                        .desktopGestures(key = "overview-${t.id}", onTap = { onSelect(index) })
                        .testTag("safari-overview-tab-$index"),
                ) {
                    Box(
                        Modifier.fillMaxWidth().height(128.dp)
                            .background(Brush.verticalGradient(listOf(c.controlFill, c.controlFillPressed))),
                    ) {
                        if (shot != null) {
                            Image(shot, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        } else {
                            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                GlyphIcon(if (t.isPrivate) Glyph.Eye else Glyph.Globe, c.tertiaryText, 30.dp)
                                Spacer(Modifier.height(6.dp))
                                DeskText(t.host.ifBlank { "Start Page" }, Desk.type.small, color = c.tertiaryText, maxLines = 1)
                            }
                        }
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp)
                                .clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                                .desktopGestures(key = "overview-close-${t.id}", onTap = { onClose(index) }),
                            contentAlignment = Alignment.Center,
                        ) { GlyphIcon(Glyph.Close, Color.White, 10.dp, weight = 2.4f) }
                    }
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                        DeskText(
                            if (t.url.isEmpty()) "Start Page" else t.title, Desk.type.bodyStrong, maxLines = 1,
                        )
                        DeskText(t.host.ifBlank { if (t.isPrivate) "Private Browsing" else "Safari" }, Desk.type.small, color = c.secondaryText, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.FindBar(
    query: String,
    count: Int,
    index: Int,
    onQuery: (String) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
) {
    val c = Desk.colors
    Row(
        Modifier.align(Alignment.TopEnd).padding(12.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (c.dark) Color(0xF01F1F22) else Color(0xF5FFFFFF))
            .border(0.5.dp, c.separator, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag("safari-find"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DeskTextField(query, onQuery, Modifier.width(190.dp), placeholder = "Find on Page", glyph = Glyph.Search, rounded = 7.dp)
        Spacer(Modifier.width(8.dp))
        DeskText(if (query.isEmpty()) "" else if (count == 0) "None" else "${index.coerceAtLeast(1)} of $count", Desk.type.small, color = c.secondaryText)
        Spacer(Modifier.width(6.dp))
        ToolbarButton(Glyph.ChevronUp, onPrevious, enabled = count > 0, description = "Previous Match")
        ToolbarButton(Glyph.ChevronDown, onNext, enabled = count > 0, description = "Next Match")
        ToolbarButton(Glyph.Close, onClose, description = "Close Find Bar")
    }
}

@Composable
private fun SidebarLink(link: Link, onOpen: () -> Unit) {
    val c = Desk.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(7.dp))
            .desktopGestures(key = "side-${link.url}", onTap = onOpen)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlyphIcon(Glyph.Globe, c.tertiaryText, 14.dp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            DeskText(link.title, Desk.type.body, maxLines = 1)
            DeskText(link.host, Desk.type.small, color = c.tertiaryText, maxLines = 1)
        }
    }
}

/** A file name that doesn't overwrite anything already in Downloads. */
private fun uniqueFile(dir: File, name: String): File {
    dir.mkdirs()
    var target = File(dir, name)
    if (!target.exists()) return target
    val base = name.substringBeforeLast('.', name)
    val ext = name.substringAfterLast('.', "")
    var i = 1
    while (target.exists()) {
        target = File(dir, "$base ($i)" + if (ext.isEmpty()) "" else ".$ext")
        i++
    }
    return target
}

/** The name a server suggests for a download, or the last path segment of its URL. */
private fun downloadName(url: String, contentDisposition: String?): String {
    contentDisposition?.let { header ->
        Regex("filename\\*?=(?:UTF-8'')?\"?([^\";]+)\"?").find(header)?.groupValues?.getOrNull(1)?.let { raw ->
            val decoded = runCatching { URLDecoder.decode(raw.trim(), "UTF-8") }.getOrDefault(raw.trim())
            val safe = decoded.substringAfterLast('/').trim()
            if (safe.isNotEmpty()) return safe.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(120)
        }
    }
    val path = runCatching { Uri.parse(url).lastPathSegment }.getOrNull()?.trim()
    val fallback = path?.takeIf { it.isNotBlank() } ?: "Download"
    return fallback.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(120)
}
