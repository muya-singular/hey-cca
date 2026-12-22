package ke.co.converters.heycca.device

data class LaunchableApp(val label: String, val packageName: String)

/** Matches a spoken app name against the apps that are really installed. */
object AppMatcher {
    /** Packages whose launcher label varies by language or brand; tried only if installed. */
    private val aliases = mapOf(
        "whatsapp" to listOf("com.whatsapp"),
        "whatsappbusiness" to listOf("com.whatsapp.w4b"),
        "facebook" to listOf("com.facebook.katana", "com.facebook.lite"),
        "messenger" to listOf("com.facebook.orca", "com.facebook.mlite"),
        "instagram" to listOf("com.instagram.android"),
        "youtube" to listOf("com.google.android.youtube"),
        "gmail" to listOf("com.google.android.gm"),
        "email" to listOf("com.google.android.gm"),
        "maps" to listOf("com.google.android.apps.maps"),
        "googlemaps" to listOf("com.google.android.apps.maps"),
        "chrome" to listOf("com.android.chrome"),
        "googlechrome" to listOf("com.android.chrome"),
    )

    fun key(name: String): String = name.lowercase().filter { it.isLetterOrDigit() }

    fun find(spoken: String, installed: List<LaunchableApp>): LaunchableApp? {
        val wanted = key(spoken)
        if (wanted.isEmpty()) return null
        aliases[wanted]?.forEach { pkg -> installed.firstOrNull { it.packageName == pkg }?.let { return it } }
        installed.firstOrNull { key(it.label) == wanted }?.let { return it }
        if (wanted.length < 3) return null
        installed.filter { key(it.label).startsWith(wanted) }.minByOrNull { it.label.length }?.let { return it }
        installed.filter { key(it.label).contains(wanted) }.minByOrNull { it.label.length }?.let { return it }
        // One mistake is allowed in longer names, e.g. "what's up" for WhatsApp stays unmatched.
        return if (wanted.length < 5) null else installed.firstOrNull { distanceAtMostOne(key(it.label), wanted) }
    }

    internal fun distanceAtMostOne(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        return when {
            a.length == b.length -> i == a.length || a.substring(i + 1) == b.substring(i + 1)
            a.length > b.length -> a.substring(i + 1) == b.substring(i)
            else -> a.substring(i) == b.substring(i + 1)
        }
    }
}
