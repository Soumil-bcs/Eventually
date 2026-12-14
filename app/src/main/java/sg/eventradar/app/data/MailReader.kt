package sg.eventradar.app.data

import com.sun.mail.imap.IMAPFolder
import kotlinx.serialization.Serializable
import sg.eventradar.core.EmailMessage
import java.util.Properties
import javax.mail.Folder
import javax.mail.Message
import javax.mail.Multipart
import javax.mail.Part
import javax.mail.Session
import javax.mail.UIDFolder
import javax.mail.internet.MimeMessage

/** Login for the separate inbox that only receives forwarded event emails. Stored encrypted. */
@Serializable
data class MailAccount(val email: String, val appPassword: String, val host: String = "imap.gmail.com", val folder: String = "INBOX")

/** Reads new messages from the radar inbox over IMAP (read-only: nothing is changed or deleted there). */
object MailReader {
    data class Batch(val messages: List<EmailMessage>, val lastUid: Long)

    private fun session() = Session.getInstance(Properties().apply {
        put("mail.store.protocol", "imaps")
        put("mail.imaps.port", "993")
        put("mail.imaps.ssl.enable", "true")
        put("mail.imaps.connectiontimeout", "15000")
        put("mail.imaps.timeout", "25000")
    })

    /** Returns null if the login works, otherwise a short error. */
    fun test(acc: MailAccount): String? = runCatching {
        session().getStore("imaps").use { store ->
            store.connect(acc.host, acc.email, acc.appPassword)
            if (!store.getFolder(acc.folder).exists()) return "Signed in, but there's no label or folder called '${acc.folder}'"
        }
        null
    }.getOrElse { it.message ?: it.javaClass.simpleName }

    fun fetch(acc: MailAccount, sinceUid: Long, max: Int = 40): Batch {
        session().getStore("imaps").use { store ->
            store.connect(acc.host, acc.email, acc.appPassword)
            val inbox = store.getFolder(acc.folder) as IMAPFolder
            inbox.open(Folder.READ_ONLY)
            try {
                val msgs: Array<Message> = if (sinceUid <= 0) {
                    val n = inbox.messageCount
                    if (n == 0) emptyArray() else inbox.getMessages(maxOf(1, n - max + 1), n)
                } else inbox.getMessagesByUID(sinceUid + 1, UIDFolder.LASTUID)
                var last = sinceUid
                val out = msgs.takeLast(max).mapNotNull { m ->
                    val uid = inbox.getUID(m)
                    if (uid <= sinceUid) return@mapNotNull null
                    last = maxOf(last, uid)
                    val parts = Parts()
                    runCatching { collect(m, parts) }
                    EmailMessage(
                        id = "imap:$uid",
                        from = m.from?.firstOrNull()?.toString() ?: "",
                        subject = m.subject ?: "",
                        text = parts.text.toString(),
                        html = parts.html.toString().ifBlank { null },
                        receivedMs = (m.receivedDate ?: m.sentDate)?.time ?: System.currentTimeMillis(),
                    )
                }
                return Batch(out, last)
            } finally {
                inbox.close(false)
            }
        }
    }

    private class Parts { val text = StringBuilder(); val html = StringBuilder() }

    /** Walks the MIME tree, including emails forwarded as attachments. */
    private fun collect(p: Part, out: Parts) {
        when {
            p.isMimeType("text/plain") && !Part.ATTACHMENT.equals(p.disposition, true) -> out.text.append(p.content as? String ?: "").append('\n')
            p.isMimeType("text/html") && !Part.ATTACHMENT.equals(p.disposition, true) -> out.html.append(p.content as? String ?: "").append('\n')
            p.isMimeType("multipart/*") -> {
                val mp = p.content as Multipart
                for (i in 0 until mp.count) collect(mp.getBodyPart(i), out)
            }
            p.isMimeType("message/rfc822") -> (p.content as? MimeMessage)?.let { collect(it, out) }
        }
    }
}
