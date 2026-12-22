package ke.co.converters.heycca.integrations.notifications

enum class MessageSource(val packages: Set<String>, val label: String) {
    WHATSAPP(setOf("com.whatsapp", "com.whatsapp.w4b"), "WhatsApp"),
    GMAIL(setOf("com.google.android.gm"), "email"),
}

data class NotificationMessage(val key: String, val source: MessageSource, val sender: String, val text: String, val time: Long)

/** In-memory view of message notifications currently showing. Nothing is written to storage. */
class MessageStore {
    private val messages = LinkedHashMap<String, NotificationMessage>()

    @Synchronized fun put(message: NotificationMessage) {
        messages[message.key] = message
    }

    /** Dismissed, read or deleted notifications are forgotten, so deleted messages can't be recovered. */
    @Synchronized fun remove(key: String) {
        messages.remove(key)
    }

    @Synchronized fun clear() = messages.clear()

    @Synchronized fun latest(source: MessageSource, limit: Int): List<NotificationMessage> =
        messages.values.filter { it.source == source }.sortedByDescending { it.time }.take(limit)

    fun describe(source: MessageSource, limit: Int): String {
        val found = latest(source, limit)
        if (found.isEmpty()) return "You have no ${source.label} notifications right now."
        return found.joinToString(" ") { "From ${it.sender}: ${it.text.take(300).trimEnd('.')}." }
    }
}
