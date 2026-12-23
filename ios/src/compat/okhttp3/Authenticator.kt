package okhttp3

fun interface Authenticator {
    fun authenticate(route: Route?, response: Response): Request?
}
class Route

object Credentials {
    fun basic(user: String, password: String): String = "Basic " + kotlin.io.encoding.Base64.encode("$user:$password".encodeToByteArray())
}
