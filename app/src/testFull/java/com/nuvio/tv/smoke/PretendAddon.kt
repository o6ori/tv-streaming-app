package com.nuvio.tv.smoke

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject

/** An addon on this machine with a few openly licensed films and drawn posters, so screens can be seen filled. */
internal class PretendAddon(
    private val rows: List<Pair<String, String>> = listOf("popular" to "Popular", "new" to "New"),
    private val findsSources: Boolean = true,
    /** Films and shows by genre and year, as the add-on every new installation starts with has them. */
    private val starter: Boolean = false,
    /** What asking for a film answers, by its file name; nothing there by default. */
    private val video: (String) -> MockResponse = { MockResponse().setResponseCode(404) }
) : AutoCloseable {
    private data class Title(val id: String, val name: String, val year: String, val about: String, val hue: Float)

    private val titles = listOf(
        Title("tt1254207", "Big Buck Bunny", "2008", "A gentle giant of a rabbit finds three bullies in his meadow and plans a careful comeback.", 95f),
        Title("tt1727587", "Sintel", "2010", "A lone traveller crosses mountains and deserts looking for the small dragon she once saved.", 20f),
        Title("tt2285752", "Tears of Steel", "2012", "A crew gathers in an old church in Amsterdam to undo the mistake that turned machines against them.", 205f),
        Title("tt0807840", "Elephants Dream", "2006", "Two men walk through a vast machine that only one of them believes in.", 265f),
        Title("tt4957236", "Cosmos Laundromat", "2015", "On a bare island, a sheep who has had enough meets a salesman with a very odd offer.", 170f),
        Title("tt8000001", "Spring", "2019", "A shepherd girl and her dog wake the ancient spirits that bring the seasons round.", 130f),
        Title("tt8000002", "Agent 327", "2017", "A secret agent walks into a barber shop that is not a barber shop.", 0f),
        Title("tt8000003", "Charge", "2022", "In an energy-starved future, an old man breaks into a battery factory.", 40f)
    )
    private val server = MockWebServer()
    /** What the app has asked for so far. */
    val asked: MutableList<String> = java.util.concurrent.CopyOnWriteArrayList()

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request.path.orEmpty()
                return answer(request.path.orEmpty())
            }
        }
        server.start()
    }

    val url: String get() = server.url("/").toString().trimEnd('/')

    override fun close() = server.shutdown()

    private fun answer(path: String): MockResponse = when {
        path == "/manifest.json" -> json(manifest())
        path.startsWith("/catalog/") -> json(JSONObject().put("metas", JSONArray(
            (if ("new" in path || "genre" in path) titles.reversed() else titles).map { if ("bare" in path) bare(it) else meta(it) }
                .onEach { if ("/series/" in path) it.put("type", "series") })))
        path.startsWith("/meta/") -> titles.firstOrNull { it.id in path }?.let { json(JSONObject().put("meta", meta(it))) }
            ?: MockResponse().setResponseCode(404)
        path.startsWith("/stream/") -> json(JSONObject().put("streams", JSONArray(listOf(
            stream("720p", "Film.720p.WEB.x264.AAC.mp4", 1_900_000_000),
            stream("4K HDR", "Film.2160p.WEB-DL.HDR.HEVC.Atmos.mkv", 14_200_000_000),
            stream("1080p", "Film.1080p.BluRay.x264.DTS.mkv", 8_100_000_000)))))
        path.startsWith("/video/") -> video(path.removePrefix("/video/"))
        path.startsWith("/art/") -> picture(path)
        path.startsWith("/3/discover/") -> json(discovered(path))
        else -> MockResponse().setResponseCode(404)
    }

    /** What a streaming service has, as TMDB says it. No new shows, so that row has nothing to show. */
    private fun discovered(path: String): JSONObject {
        val show = "/tv" in path
        val found = if (show && "first_air_date.desc" in path) emptyList() else if ("popularity" in path) titles else titles.reversed()
        return JSONObject().put("page", 1).put("total_pages", 1).put("results", JSONArray(found.mapIndexed { index, title ->
            JSONObject().put("id", index + if (show) 500 else 100).put(if (show) "name" else "title", title.name).put("overview", title.about)
                .put(if (show) "first_air_date" else "release_date", "${title.year}-05-01").put("vote_average", 7.4)
                .put("poster_path", "/p.jpg").put("backdrop_path", "/b.jpg")
        }))
    }

    private fun manifest(): JSONObject = if (starter) starterManifest() else JSONObject()
        .put("id", "app.test.films").put("version", "1.0.0").put("name", "Open films").put("description", "Test films")
        .put("resources", JSONArray(listOf("catalog", "meta") + if (findsSources) listOf("stream") else emptyList()))
        .put("types", JSONArray(listOf("movie"))).put("idPrefixes", JSONArray(listOf("tt")))
        .put("catalogs", JSONArray(rows.map { (id, name) ->
            JSONObject().put("type", "movie").put("id", id).put("name", name)
                .put("extra", JSONArray(listOf(JSONObject().put("name", "search"))))
                .put("extraSupported", JSONArray(listOf("search")))
        }))

    private fun starterManifest(): JSONObject {
        fun genre(required: Boolean, options: List<String>) = JSONObject().put("name", "genre").put("isRequired", required).put("options", JSONArray(options))
        val year = java.time.LocalDate.now().year
        return JSONObject()
            .put("id", "com.linvo.cinemeta").put("version", "1.0.0").put("name", "Starter").put("description", "Test titles")
            .put("resources", JSONArray(listOf("catalog", "meta"))).put("types", JSONArray(listOf("movie", "series"))).put("idPrefixes", JSONArray(listOf("tt")))
            .put("catalogs", JSONArray(listOf("top" to "Popular", "year" to "New", "imdbRating" to "Featured").flatMap { (id, name) ->
                listOf("movie", "series").map { type ->
                    JSONObject().put("type", type).put("id", id).put("name", name).put("extra", JSONArray(listOf(
                        if (id == "year") genre(true, listOf("$year", "${year - 1}")) else genre(false, listOf("Action", "Comedy", "Crime", "Drama", "Horror"))
                    )))
                }
            }))
    }

    private fun meta(title: Title) = JSONObject()
        .put("id", title.id).put("type", "movie").put("name", title.name).put("releaseInfo", title.year)
        .put("description", title.about).put("imdbRating", "7.4").put("runtime", "15 min")
        .put("genres", JSONArray(listOf("Animation", "Adventure")))
        .put("poster", "$url/art/poster/${title.id}.png").put("background", "$url/art/wide/${title.id}.png")

    /** What some lists say of a title: its name and its pictures. */
    private fun bare(title: Title) = JSONObject()
        .put("id", title.id).put("type", "movie").put("name", title.name)
        .put("poster", "$url/art/poster/${title.id}.png").put("background", "$url/art/wide/${title.id}.png")

    private fun stream(name: String, file: String, size: Long) = JSONObject()
        .put("name", name).put("title", file).put("url", "$url/video/$file")
        .put("behaviorHints", JSONObject().put("filename", file).put("videoSize", size))

    private fun json(body: JSONObject) = MockResponse().setHeader("Content-Type", "application/json").setBody(body.toString())

    private fun picture(path: String): MockResponse {
        val title = titles.first { it.id in path }
        val wide = "wide" in path
        val (w, h) = if (wide) 1920 to 1080 else 400 to 600
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun tone(shift: Float, s: Float, v: Float) = Color.HSVToColor(floatArrayOf((title.hue + shift) % 360f, s, v))
        paint.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), tone(0f, .55f, .75f), tone(50f, .8f, .22f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null
        paint.color = tone(25f, .35f, .95f)
        paint.alpha = 90
        canvas.drawCircle(w * .72f, h * .3f, h * .17f, paint)
        paint.color = tone(60f, .8f, .15f)
        paint.alpha = 160
        canvas.drawOval(-w * .3f, h * .68f, w * .8f, h * 1.6f, paint)
        canvas.drawOval(w * .3f, h * .76f, w * 1.4f, h * 1.7f, paint)
        if (!wide) {
            paint.color = Color.WHITE
            paint.typeface = Typeface.DEFAULT_BOLD
            paint.textSize = 46f
            title.name.split(' ').forEachIndexed { i, word -> canvas.drawText(word, 28f, 440f + i * 50f, paint) }
        }
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        return MockResponse().setHeader("Content-Type", "image/png").setBody(Buffer().write(bytes))
    }
}
