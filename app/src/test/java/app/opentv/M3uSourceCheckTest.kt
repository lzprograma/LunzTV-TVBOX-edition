package app.opentv

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.opentv.data.db.OpenTvDatabase
import app.opentv.data.model.Source
import app.opentv.data.model.SourceKind
import app.opentv.data.remote.StalkerApi
import app.opentv.data.remote.XtreamApi
import app.opentv.data.repo.SourceRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33])
class M3uSourceCheckTest {
    private lateinit var db: OpenTvDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            OpenTvDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun repository(body: String, contentType: String, code: Int = 200): SourceRepository {
        val http = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code == 200) "OK" else "Forbidden")
                    .body(body.toResponseBody(contentType.toMediaType()))
                    .build()
            })
            .build()
        return SourceRepository(db.sources(), XtreamApi(http), StalkerApi(http), http)
    }

    private fun source() = Source(
        name = "Test M3U",
        kind = SourceKind.M3U,
        url = "https://playlist.example/test.m3u",
    )

    @Test
    fun `remote M3U test downloads and counts real channel entries`() = runBlocking {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="test.one" group-title="News",Test Channel
            https://stream.example/test.m3u8
        """.trimIndent()
        val result = repository(m3u, "application/x-mpegURL").test(source())

        assertThat(result.isSuccess).isTrue()
        assertThat(result.getOrThrow()).contains("1 channel")
    }

    @Test
    fun `HTML error page is not accepted as an M3U playlist`() = runBlocking {
        val result = repository("<html><body>Login</body></html>", "text/html").test(source())

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).contains("HTML")
    }

    @Test
    fun `HTTP errors are surfaced during source testing`() = runBlocking {
        val result = repository("forbidden", "text/plain", code = 403).test(source())

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).contains("403")
    }
}
