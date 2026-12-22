package ke.co.converters.heycca.integrations.gmail

import ke.co.converters.heycca.integrations.notifications.MessageSource
import ke.co.converters.heycca.integrations.notifications.MessageStore

/**
 * Where email answers come from. Today that is the Gmail notifications showing on the phone. A
 * Gmail API version (Google OAuth, read-only scope) can implement this without other changes.
 */
interface MailGateway {
    suspend fun describeLatest(): String
}

class NotificationMailGateway(private val messages: MessageStore) : MailGateway {
    override suspend fun describeLatest() = messages.describe(MessageSource.GMAIL, limit = 3)
}
