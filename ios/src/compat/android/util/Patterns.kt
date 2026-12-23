package android.util

object Patterns { val EMAIL_ADDRESS: java.util.regex.Pattern = java.util.regex.Pattern.compile("[a-zA-Z0-9+._%\\-]{1,256}@[a-zA-Z0-9][a-zA-Z0-9\\-]{0,64}(\\.[a-zA-Z0-9][a-zA-Z0-9\\-]{0,25})+")
    val WEB_URL: java.util.regex.Pattern = java.util.regex.Pattern.compile("(?i)(https?://)?[a-z0-9\\-]+(\\.[a-z0-9\\-]+)*\\.[a-z]{2,}(:\\d+)?(/\\S*)?") }
